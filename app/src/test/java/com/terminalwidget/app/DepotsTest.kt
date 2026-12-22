package com.terminalwidget.app

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.*
import com.terminalwidget.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class DepotsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val account = "fixture/main"
    private val home = listOf(Position("SAP.DE", 4.0, 150.0, "EUR"))
    private val second = listOf(Position("MSFT", 2.0, 300.0, "USD"))
    private lateinit var store: Store

    @Before fun clean() {
        store = Store(context)
        store.prefs.edit().clear().commit()
        store.positions = home
    }

    /** The PC's side, starting with the main depot and the depots in [others]. */
    private inner class Server(vararg others: Pair<String, String>) : RevisionStore {
        var number = 7L
        var reads = 0
        var payload = empty()
        init { others.forEach { (id, name) -> payload = WidgetDocument.withDepot(payload, head(), id, name) } }
        override fun head() = Revision(number, cloudHash(payload))
        override fun read(revision: Revision) = payload.also { reads++ }
        override fun append(expected: Long, document: String): Long {
            if (expected != number) throw SyncFailure("409")
            payload = document
            return ++number
        }
        fun depots() = WidgetDocument.depots(payload, head())
        fun positions(id: String) = StateCodec.decodePositions(WidgetDocument.read(payload, head(), id).data.getValue("positions").toString())
        fun edit(id: String, positions: List<Position>) {
            val doc = WidgetDocument.read(payload, head(), id)
            payload = doc.patch(JsonObject(doc.data + ("positions" to Json.parseToJsonElement(StateCodec.encodePositions(positions)))))
            number++
        }
        fun remove(id: String) {
            val root = Json.parseToJsonElement(payload).jsonObject
            val settings = root.getValue("settings").jsonObject
            payload = JsonObject(root + mapOf(
                "settings" to JsonObject(settings + ("Depots" to JsonArray(settings.getValue("Depots").jsonArray.filter { it.jsonObject["Id"] != JsonPrimitive(id) }))),
                "files" to JsonObject(root.getValue("files").jsonObject.filterKeys { !it.startsWith("depots/$id/") }),
            )).toString()
            number++
        }
    }

    /** The desktop fixture of the core tests, reduced to the main depot. */
    private fun empty(): String {
        val root = Json.parseToJsonElement(java.io.File("../core/src/test/resources/widget43.json").readText()).jsonObject
        val settings = root.getValue("settings").jsonObject
        return JsonObject(root + mapOf(
            "settings" to JsonObject(settings + ("Depots" to JsonArray(emptyList()))),
            "files" to JsonObject(root.getValue("files").jsonObject.filterKeys { !it.startsWith("depots/") }),
        )).toString()
    }

    private fun sync(server: Server, preview: Boolean = false, approval: Approval? = null, auto: Boolean = true) =
        DepotSync(context, server, account, "main").let { it to it.run(preview, approval, auto) }

    /** Links the phone and takes the cloud's main ledger over. */
    private fun link(server: Server) {
        store.prefs.edit().putString("cloud.account", account).putBoolean("cloud.connected", true).commit()
        val plan = sync(server, preview = true).second!!
        assertTrue(plan.first)
        assertNull(sync(server, approval = Approval(plan.fingerprint, plan.keepCloud())).second)
    }

    @Test fun depotsKeepTheirDataApart() {
        store.depots = listOf(DepotRef("d1", "Zweit"))
        val other = store.of("d1")
        assertTrue(other.positions.isEmpty())
        other.positions = second
        other.cash = CashAccount(true, "USD")
        assertEquals(home, Store(context).positions)
        assertEquals(second, Store(context, "d1").positions)
        assertFalse(store.cash.enabled)
        store.activeDepot = "d1"
        val undo = store.removeDepot("d1")
        assertEquals(Store.HOME, store.activeDepot)
        assertTrue(Store(context, "d1").positions.isEmpty())
        undo()
        assertEquals(second, Store(context, "d1").positions)
        assertEquals("Zweit", store.depots.single().name)
    }

    @Test fun backupCarriesEveryDepotAndRejectsDamage() {
        store.depots = listOf(DepotRef("d1", "Zweit", "zweit"))
        store.of("d1").positions = second
        val backup = Backup.encode(store.of("d1")) // whichever depot is shown
        store.of("d1").positions = emptyList()
        store.positions = emptyList()
        val o = Json.parseToJsonElement(backup).jsonObject
        val row = o.getValue("Depots").jsonArray.single().jsonObject
        val damaged = JsonObject(o + ("Depots" to JsonArray(listOf(JsonObject(row + ("Transactions" to Json.parseToJsonElement("[{}]")))))))
        assertNull(Backup.restore(store, damaged.toString()))
        assertTrue(store.positions.isEmpty())
        assertNotNull(Backup.restore(store.of("d1"), backup))
        assertEquals(home, store.positions)
        assertEquals(second, store.of("d1").positions)
        assertEquals("zweit", store.depots.single().cloudId)
        // a backup from before 1.6 only replaces the main depot
        assertNotNull(Backup.restore(store, JsonObject(o - "Depots").toString()))
        assertEquals(second, store.of("d1").positions)
    }

    @Test fun savingsPlansBookIntoTheirOwnDepot() = runBlocking {
        store.depots = listOf(DepotRef("d1", "Zweit"))
        store.of("d1").savingsPlans = listOf(SavingsPlan("monthly", "SAP.DE", 101.0, fee = 1.0, start = "2026-01-01"))
        val quote = DailyHistory(listOf("2026-01-01"), listOf(50.0), "EUR")
        assertEquals(0, SavingsData.runAt(context, LocalDate.of(2026, 1, 2)) { quote })
        assertEquals(1, SavingsData.runAt(context, LocalDate.of(2026, 1, 2), "d1") { quote })
        assertEquals(home, store.positions)
        assertEquals(1, store.of("d1").transactions.size)
    }

    @Test fun depotAlertsStayWithTheMainDepot() {
        store.depots = listOf(DepotRef("d1", "Zweit"))
        store.of("d1").positions = second
        store.quotes = listOf("SAP.DE" to "EUR", "MSFT" to "USD").associate { (s, c) -> s to Quote(s, s, c, 200.0, 200.0, "X", 0L, listOf(200.0), 0.0, 0.0, 50.0, 0.0) }
        store.fx = FxRates(mapOf("USD" to 1.0))
        val vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>())
        val alert = Alert("p", Alerts.PORTFOLIO_TICKER, "Depot >=", 500.0, "EUR")
        assertEquals(800.0, vm.state.value.evaluate(alert).value, 1e-9)
        vm.switchDepot("d1")
        assertEquals(second, vm.state.value.positions)
        assertEquals(800.0, vm.state.value.evaluate(alert).value, 1e-9)
        assertEquals("d1", store.activeDepot)
        vm.savePosition(Position("AMD", 1.0, 100.0, "USD"), null)
        assertEquals(2, store.of("d1").positions.size)
        assertEquals(home, store.positions)
        vm.switchDepot("missing")
        assertEquals("d1", vm.state.value.activeDepot)
    }

    @Test fun desktopDepotsArriveAndEditsGoBack() {
        val server = Server("zweit" to "Zweitbroker")
        server.edit("zweit", second)
        link(server)
        val ref = store.depots.single()
        assertEquals("Zweitbroker" to "zweit", ref.name to ref.cloudId)
        val depot = store.of(ref.id)
        assertEquals(second, depot.positions)
        assertTrue(store.depotSynced(ref.id))
        val main = server.positions("main")
        val more = second + Position("AMD", 1.0, 100.0, "USD")
        depot.positions = more
        assertEquals(listOf("Zweitbroker"), store.pendingDepots())
        assertNull(sync(server).second)
        assertEquals(more.toSet(), server.positions("zweit")!!.toSet())
        assertEquals(main, server.positions("main"))
        assertTrue(store.pendingDepots().isEmpty())
        // the upload moved the revision on: the other checkpoints catch up without writing
        val written = server.number
        assertNull(sync(server).second)
        assertEquals(written, server.number)
        // nothing changed since: no document is downloaded either
        val before = server.number to server.reads
        assertNull(sync(server).second)
        assertEquals(before, server.number to server.reads)
    }

    @Test fun conflictInOneDepotNamesItAndSparesTheRest() {
        val server = Server("zweit" to "Zweitbroker")
        link(server)
        val ref = store.depots.single()
        store.of(ref.id).positions = second
        server.edit("zweit", home)
        val plan = sync(server).second!!
        assertEquals(ref.id, plan.depot)
        assertEquals(listOf(Dataset.ACCOUNT), plan.changes.map { it.dataset })
        assertEquals(second, store.of(ref.id).positions)
        assertNull(sync(server, approval = Approval(plan.fingerprint, mapOf(Dataset.ACCOUNT to Direction.UPLOAD), plan.depot)).second)
        assertEquals(second, server.positions("zweit"))
    }

    @Test fun newPhoneDepotIsCreatedOnThePcOnlyAfterThePreview() {
        val server = Server()
        link(server)
        store.depots = listOf(DepotRef("d1", "Übung", "uebung"))
        store.of("d1").positions = second
        val plan = sync(server, preview = true).second!!
        assertEquals(1, plan.notes.size)
        assertEquals(1, server.depots().size)
        assertNull(sync(server, approval = Approval(plan.fingerprint, emptyMap()), auto = false).second)
        assertEquals("uebung" to "Übung", server.depots().last())
        assertEquals(second, server.positions("uebung"))
        assertTrue(store.depotSynced("d1"))
    }

    @Test fun depotRemovedOnThePcStaysOnThePhone() {
        val server = Server("zweit" to "Zweitbroker")
        server.edit("zweit", second)
        link(server)
        server.remove("zweit")
        val (run, plan) = sync(server)
        assertNull(plan)
        assertEquals(1, run.problems.size)
        val ref = store.depots.single()
        assertNull(ref.cloudId)
        assertEquals(second, store.of(ref.id).positions)
        assertNull(sync(server).second)
        assertEquals(1, server.depots().size)
    }

    @Test fun pauseButtonArmsTheAlertAgain() {
        val hit = Alert("a1", "SAP.DE", ">=", 100.0, triggered = true, triggeredAt = 1)
        store.alerts = listOf(hit)
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Notifier.alert(context, AlertHit(hit, "Alarm: SAP.DE", "SAP.DE: Kurs"))
        val manager = context.getSystemService(NotificationManager::class.java)
        val note = shadowOf(manager).allNotifications.single()
        assertEquals(listOf("Chart", "1 Std. Pause", "Bis morgen"), note.actions.map { it.title.toString() })
        assertEquals("chart:SAP.DE", shadowOf(note.actions[0].actionIntent).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
        assertEquals("alerts", shadowOf(note.contentIntent).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
        val now = System.currentTimeMillis()
        AlertActionReceiver().onReceive(context, shadowOf(note.actions[1].actionIntent).savedIntent)
        val armed = store.alerts.single()
        assertFalse(armed.triggered)
        assertTrue(armed.snoozeUntil in now + 3_500_000..now + 3_700_000)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
        // the alert was deleted meanwhile
        store.alerts = emptyList()
        AlertActionReceiver().onReceive(context, AlertActionReceiver.intent(context, "a1", "1h", 1))
        assertTrue(store.alerts.isEmpty())
    }

    @Test fun notificationsKeepTheirOwnTargets() {
        val report = Notifier.open(context, "depot:")
        val ibkr = Notifier.open(context, IbkrSync.TAB)
        assertEquals("depot:", shadowOf(report).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
        assertEquals(IbkrSync.TAB, shadowOf(ibkr).savedIntent.getStringExtra(MainActivity.EXTRA_TAB))
    }

    @Test fun shortcutsPointToExistingTargets() {
        val parser = context.resources.getXml(R.xml.shortcuts)
        val targets = mutableListOf<String>()
        while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != org.xmlpull.v1.XmlPullParser.START_TAG) continue
            val ns = "http://schemas.android.com/apk/res/android"
            if (parser.name == "extra") {
                assertEquals(MainActivity.EXTRA_TAB, parser.getAttributeValue(ns, "name"))
                targets += parser.getAttributeValue(ns, "value")
            }
            if (parser.name == "intent") assertNotNull(context.packageManager.resolveActivity(
                Intent().setClassName(context.packageName, parser.getAttributeValue(ns, "targetClass")), 0))
        }
        assertEquals(listOf("watchlist", "depot", "alerts", "booking"), targets)
    }
}
