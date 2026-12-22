package com.terminalwidget.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.*
import com.terminalwidget.core.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class CloudReplicaTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val account = "fixture/main"
    private fun linked(): Store = Store(context).also {
        it.prefs.edit().clear().putString("cloud.account", account).commit()
    }
    private fun checkpoint(data: JsonObject) =
        Checkpoint(Revision(2, "a".repeat(64)), Dataset.entries.associateWith { it.hash(data) })

    @Test fun coalescedQueueReopensAndAcknowledgesOnlyCurrentState() {
        val store = linked()
        store.watchlist = listOf("XYZ")
        store.watchlist = listOf("ABC")
        store.savePortfolioSnapshot(emptyList(), listOf(Position("ABC", 2.0, 4.0, "USD")), emptyList())
        val replica = CloudReplica(context, account)
        val captured = replica.snapshot()
        assertTrue(Store(context).prefs.getBoolean("cloud.pending.WATCH", false))
        assertTrue(Store(context).prefs.getBoolean("cloud.pending.ACCOUNT", false))
        store.watchlist = listOf("ABC", "DEF")
        assertThrows(SyncFailure::class.java) { replica.install(captured, captured, checkpoint(captured)) }
        assertNull(replica.checkpoint())
        val actual = replica.snapshot()
        replica.install(actual, actual, checkpoint(actual))
        assertEquals(checkpoint(actual), CloudReplica(context, account).checkpoint())
        val withAlerts = checkpoint(actual).copy(alerts = actual.getValue("alerts").jsonArray)
        replica.install(actual, actual, withAlerts)
        assertEquals(withAlerts, CloudReplica(context, account).checkpoint())
        assertFalse(store.prefs.contains("cloud.pending.WATCH"))
        assertFalse(store.prefs.contains("cloud.pending.ACCOUNT"))
        assertThrows(IllegalStateException::class.java) { CloudReplica(context, "other/main").checkpoint() }
    }

    @Test fun verifiedBackupAndLocalOnlyAlertsSurviveReplacement() {
        val store = linked()
        store.watchlist = listOf("ABC")
        val own = Alert("local", "ABC", "Eigenes Ziel <=", 0.0)
        store.alerts = listOf(own)
        store.watchlists = store.watchlists + WatchlistRef("group", "Technik")
        store.setWatchlistOf("group", listOf("ABC"))
        store.widgetWatchlist = "group"
        val replica = CloudReplica(context, account)
        val before = replica.snapshot()
        assertEquals(0, before.getValue("alerts").jsonArray.size)
        val incoming = Alert("remote", "ABC", ">=", 21.0)
        val next = JsonObject(before + mapOf(
            "alerts" to Json.parseToJsonElement(StateCodec.encodeAlerts(listOf(incoming))),
            "Watchlist" to Json.parseToJsonElement("""["ABC","XYZ"]"""),
        ))
        replica.prepare(before)
        replica.install(before, next, checkpoint(next))
        assertEquals(next, replica.snapshot())
        assertEquals("group", store.widgetWatchlist)
        assertEquals(listOf(incoming, own), store.alerts)
        val backup = File(context.noBackupFilesDir, "before-cloud.json").readText()
        assertFalse(backup.contains("cloud.account"))
        assertNotNull(Backup.restore(store, backup))
        assertEquals(listOf(own), store.alerts)
        assertEquals(listOf("ABC"), store.watchlist)
        assertTrue(store.prefs.getBoolean("cloud.pending.ALERTS", false))
    }
}
