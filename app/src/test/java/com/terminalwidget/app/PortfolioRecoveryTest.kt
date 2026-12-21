package com.terminalwidget.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.AutoBackup
import com.terminalwidget.app.data.Backup
import com.terminalwidget.app.data.SplitData
import com.terminalwidget.app.data.SavingsData
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.Position
import com.terminalwidget.core.SavingsPlan
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class PortfolioRecoveryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val plan = SavingsPlan("monthly", "SAP.DE", 101.0, fee = 1.0, start = "2026-01-01")
    private val today = LocalDate.of(2026, 1, 2)
    private val quote = DailyHistory(listOf(plan.start), listOf(50.0), "EUR")

    @Test fun retryAfterRestoreDoesNotDoubleBook() = runBlocking {
        val store = Store(context)
        store.savingsPlans = listOf(plan)
        assertEquals(1, SavingsData.runAt(context, today) { quote })
        val original = store.transactions.single()
        assertEquals(2.0, original.shares, 0.0)
        val backup = Backup.encode(store)
        store.savePortfolioSnapshot(emptyList(), emptyList(), emptyList())
        assertNotNull(Backup.restore(store, backup))
        assertEquals(plan.start, store.savingsPlans.single().lastBooked)
        store.savingsPlans = listOf(plan) // stale cursor from another device
        assertEquals(0, SavingsData.runAt(context, today) { quote })
        val reopened = Store(context)
        assertEquals(listOf(original), reopened.transactions)
        assertEquals(listOf(Position(plan.ticker, 2.0, 50.5, "EUR")), reopened.positions)
        assertEquals(plan.start, reopened.savingsPlans.single().lastBooked)
    }

    @Test fun deferUnsafePricesAndPreserveConcurrentEdit() = runBlocking {
        val store = Store(context)
        store.savingsPlans = listOf(plan)
        val foreign = listOf(Position(plan.ticker, 3.0, 12.0, "USD"))
        store.positions = foreign
        assertEquals(0, SavingsData.runAt(context, today) { quote })
        assertEquals(foreign, store.positions)
        store.positions = emptyList()
        assertEquals(0, SavingsData.runAt(context, today) { quote.copy(currency = "USD") })
        assertEquals(0, SavingsData.runAt(context, today) { null })
        assertEquals(0, SavingsData.runAt(context, today) { store.positions = foreign; quote })
        assertEquals(foreign, store.positions)
        assertTrue(store.transactions.isEmpty())
        assertEquals(listOf(plan), store.savingsPlans)
    }

    @Test fun waitingReasonIsStoredAndOnlyFailedDownloadsRetry() = runBlocking {
        val store = Store(context)
        store.savingsPlans = listOf(plan)
        assertEquals(0, SavingsData.runAt(context, today) { null })
        assertTrue(plan.id in store.plansWaiting)
        assertNotEquals(today.toString(), store.plansChecked)
        assertEquals(0, SavingsData.runAt(context, today) { quote.copy(currency = "USD") })
        assertTrue(store.plansWaiting.getValue(plan.id).contains("USD"))
        assertEquals(today.toString(), store.plansChecked)
        assertEquals(1, SavingsData.runAt(context, today) { quote })
        assertTrue(Store(context).plansWaiting.isEmpty())
    }

    @Test fun restorePreferencesAndRejectDamagedListsBeforeWriting() {
        val store = Store(context)
        store.chartOptions = store.chartOptions.copy(showMacd = true, showTrades = false)
        store.rebalanceTargets = mapOf("SAP.DE" to 25.0)
        store.watchlist = listOf("SAP.DE")
        val backup = Json.parseToJsonElement(Backup.encode(store)).jsonObject
        store.chartOptions = store.chartOptions.copy(showMacd = false, showTrades = true)
        store.rebalanceTargets = emptyMap()
        store.watchlist = listOf("MSFT")
        val current = listOf(Position("MSFT", 1.0, 100.0, "USD"))
        store.positions = current
        for (raw in listOf("[null]", """[{"Id":"main","Name":"x","Symbols":[{}]}]""")) {
            val damaged = JsonObject(backup + ("Watchlists" to Json.parseToJsonElement(raw)))
            assertNull(Backup.restore(store, damaged.toString()))
            assertEquals(current, store.positions)
            assertEquals(listOf("MSFT"), store.watchlist)
        }
        assertNotNull(Backup.restore(store, backup.toString()))
        assertEquals(listOf("SAP.DE"), store.watchlist)
        assertTrue(store.chartOptions.showMacd)
        assertFalse(store.chartOptions.showTrades)
        assertEquals(mapOf("SAP.DE" to 25.0), store.rebalanceTargets)
    }

    @Test fun invalidBackupCannotPartiallyReplaceHoldings() {
        val store = Store(context)
        val before = listOf(Position("SAP.DE", 4.0, 15.0, "EUR"))
        store.positions = before
        val backup = Json.parseToJsonElement(Backup.encode(store)).jsonObject
        val rc21 = JsonObject(backup - setOf("SavingsPlans", "Notes", "OwnTargets"))
        store.positions = emptyList()
        assertNotNull(Backup.restore(store, rc21.toString()))
        assertEquals(before, store.positions)
        for ((key, raw) in mapOf("Portfolio" to """{"BAD":{}}""", "Transactions" to "[{}]", "SavingsPlans" to "[null]")) {
            val damaged = JsonObject(backup + (key to Json.parseToJsonElement(raw)))
            assertNull(Backup.restore(store, damaged.toString()))
            assertEquals(before, Store(context).positions)
        }
    }

    @Test fun unreadableBackupPasswordNeverFallsBackToPlainText() {
        val store = Store(context)
        assertTrue(AutoBackup.payload(store).contains("TerminalWidgetBackup"))
        store.prefs.edit().putString("backup_pass", "bm90IHJlYWRhYmxlIGJ5IHRoaXMga2V5c3RvcmU=").commit()
        assertTrue(store.backupEncrypted)
        assertThrows(AutoBackup.PasswordUnreadable::class.java) { AutoBackup.payload(store) }
        // Robolectric has no Android Keystore: a refused password must leave the setting alone
        assertFalse(store.saveBackupPass("neu"))
        assertTrue(store.backupEncrypted)
        assertTrue(store.saveBackupPass(""))
        assertFalse(store.backupEncrypted)
    }

    @Test fun emaSettingSurvivesRestore() {
        val store = Store(context)
        store.chartOptions = store.chartOptions.copy(showEma = true)
        val backup = Backup.encode(store)
        store.chartOptions = store.chartOptions.copy(showEma = false)
        assertNotNull(Backup.restore(store, backup))
        assertTrue(store.chartOptions.showEma)
    }

    @Test fun splitDownloadSeparatesFailuresFromNoSplit() = runBlocking {
        fun body(events: String) = """{"chart":{"result":[{"meta":{"currency":"USD","gmtoffset":0},"timestamp":[1717977600],
            "events":{$events},"indicators":{"quote":[{"close":[120.0]}]}}]}}"""
        val r = SplitData.load(emptyList(), setOf("nvda", "MSFT", "BAD")) { url ->
            when {
                "NVDA" in url -> body(""""splits":{"1":{"date":1717977600,"numerator":10,"denominator":1}}""")
                "MSFT" in url -> body("")
                else -> throw java.io.IOException()
            }
        }
        assertEquals(mapOf("NVDA" to listOf("2024-06-10" to 10.0), "MSFT" to emptyList()), r.splits)
        assertEquals(setOf("BAD"), r.failed)
    }
}
