package com.terminalwidget.core

import kotlinx.serialization.json.*
import java.time.ZoneOffset
import kotlin.test.*

class DepotSyncTest {
    private val fixture = javaClass.getResource("/widget43.json")!!.readText()

    private inner class Server(var payload: String = fixture) : RevisionStore {
        var number = 7L
        var reads = 0
        override fun head() = Revision(number, cloudHash(payload))
        override fun read(revision: Revision) = payload.also { reads++ }
        override fun append(expected: Long, document: String): Long {
            if (expected != number) throw SyncFailure("409")
            payload = document
            return ++number
        }
    }
    private class Local(var data: JsonObject) : LocalReplica {
        var saved: Checkpoint? = null
        override fun snapshot() = data
        override fun prepare(expected: JsonObject) = check(expected == data)
        override fun install(expected: JsonObject, next: JsonObject, checkpoint: Checkpoint) {
            check(expected == data)
            data = next
            saved = checkpoint
        }
    }

    private val server = Server()
    private fun data(depot: String) = WidgetDocument.read(server.payload, server.head(), depot).data
    private fun base(data: JsonObject) = Checkpoint(server.head(), DEPOT_DATASETS.associateWith { it.hash(data) })
    private fun positions(shares: Double, ticker: String = "DEMO") =
        "positions" to Json.parseToJsonElement(StateCodec.encodePositions(listOf(Position(ticker, shares, 2.0, "USD"))))
    private fun cycle(local: Local, depot: String = "demo") = CloudCycle(server, local, depot, DEPOT_DATASETS)

    @Test fun secondDepotUploadsOnlyItsOwnFiles() {
        val start = DEPOT_DATASETS.only(data("demo"))
        val main = data("main")
        val local = Local(JsonObject(start + positions(5.0)))
        assertNull(cycle(local).run(base(start)))
        assertEquals(8, server.number)
        assertEquals(local.data, DEPOT_DATASETS.only(data("demo")))
        assertEquals(main, data("main"))
        assertEquals(DEPOT_DATASETS, local.saved!!.hashes.keys)
        assertNull(local.saved!!.alerts)
        assertNull(cycle(local).run(local.saved))
        assertEquals(8, server.number)
    }

    @Test fun editsOnBothSidesNeedReviewAndKeepOtherDepots() {
        val start = DEPOT_DATASETS.only(data("demo"))
        val saved = base(start)
        server.payload = WidgetDocument.read(server.payload, server.head(), "demo").let { it.patch(JsonObject(it.data + positions(9.0))) }
        server.number++
        val local = Local(JsonObject(start + positions(5.0)))
        val plan = cycle(local).run(saved)!!
        assertEquals(listOf(Dataset.ACCOUNT to Direction.REVIEW), plan.changes.map { it.dataset to it.direction })
        assertNull(cycle(local).run(saved, approval = Approval(plan.fingerprint, plan.keepCloud())))
        assertEquals(positions(9.0).second, local.data["positions"])
        assertEquals(8, server.number)
    }

    @Test fun newDepotKeepsDesktopOrderAndEverythingElse() {
        val before = Json.parseToJsonElement(fixture).jsonObject
        val text = WidgetDocument.withDepot(fixture, server.head(), "zweit", "Zweitbroker")
        val rev = Revision(8, cloudHash(text))
        assertEquals(listOf("main" to "Hauptdepot", "demo" to "Beispiel", "zweit" to "Zweitbroker"), WidgetDocument.depots(text, rev))
        val files = Json.parseToJsonElement(text).jsonObject.getValue("files").jsonObject
        val old = before.getValue("files").jsonObject
        assertEquals(old.keys.toList().let { it.take(10) + files.keys.filter { k -> "zweit" in k } + it.drop(10) }, files.keys.toList())
        assertEquals(5, files.keys.count { "zweit" in it })
        for ((k, v) in old) assertEquals(v, files[k])
        assertEquals(emptyMap(), WidgetDocument.read(text, rev, "zweit").data.getValue("positions").jsonObject.toMap())
        assertFails { WidgetDocument.withDepot(fixture, server.head(), "demo", "Doppelt") }
        assertFails { WidgetDocument.withDepot(fixture, server.head(), "con", "Reserviert") }
    }

    @Test fun depotIdsLikeOnTheDesktop() {
        assertEquals("oel-gas-ag", WidgetDocument.depotId("  Öl & Gas (AG)", emptyList()))
        assertEquals("zweit-3", WidgetDocument.depotId("Zweit", listOf("zweit", "zweit-2")))
        assertEquals("depot", WidgetDocument.depotId("???", emptyList()))
        assertEquals("depot-main", WidgetDocument.depotId("Main", emptyList()))
    }

    @Test fun writesTheEscapesOfTheDocumentsPowerShell() {
        val edited = data("main").let { JsonObject(it + positions(5.0)) }
        assertTrue(">=" in WidgetDocument.read(fixture, server.head()).patch(edited))
        val windows = fixture.replace("'", "\\u0027").replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
        val rev = Revision(7, cloudHash(windows))
        val out = WidgetDocument.read(windows, rev).patch(edited)
        assertTrue(out.none { it in "'<>&" })
        assertTrue("\\u003e=" in out)
        assertEquals(edited, WidgetDocument.read(out, Revision(8, cloudHash(out))).data)
        val named = WidgetDocument.withDepot(windows, rev, "b", "B & C")
        assertTrue("B \\u0026 C" in named)
        assertEquals("B & C", WidgetDocument.depots(named, Revision(8, cloudHash(named))).last().second)
    }

    @Test fun severalDepotsShareOneDownload() {
        val cached = CachedRevisions(server)
        val head = cached.head()!!
        cached.read(head); cached.read(head)
        assertEquals(1, server.reads)
        val text = WidgetDocument.withDepot(fixture, head, "b", "B")
        cached.append(7, text)
        assertEquals(text, cached.read(cached.head()!!))
        assertEquals(1, server.reads)
    }

    @Test fun remindArmsAgainAndRespectsExpiry() {
        val now = 1_797_840_000_000 // 2026-12-21T08:00Z
        val hit = Alert("a", "XYZ", "Trailing %", 8.0, peak = 100.0, triggered = true, triggeredAt = now)
        val later = Alerts.remind(hit, "1h", now, ZoneOffset.UTC)!!
        assertFalse(later.triggered)
        assertEquals(now + 3_600_000, later.snoozeUntil)
        val ctx = AlertContext(price = 90.0)
        assertTrue(Alerts.check(listOf(later), now + 1_000) { ctx }.second.isEmpty())
        assertEquals(1, Alerts.check(listOf(later), now + 3_600_001) { ctx }.second.size)
        val today = hit.copy(expiresAt = Alerts.today(now, ZoneOffset.UTC))
        assertNotNull(Alerts.remind(today, "1h", now, ZoneOffset.UTC))
        assertNull(Alerts.remind(today, "Tomorrow", now, ZoneOffset.UTC))
        assertNull(Alerts.remind(hit, "", now, ZoneOffset.UTC))
    }
}
