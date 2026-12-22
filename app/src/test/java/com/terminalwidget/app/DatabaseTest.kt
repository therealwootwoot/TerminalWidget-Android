package com.terminalwidget.app

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.*
import com.terminalwidget.core.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class DatabaseTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val old get() = context.getSharedPreferences(Database.OLD, 0)
    private val file get() = context.getDatabasePath(Database.NAME)
    private val positions = listOf(Position("SAP.DE", 4.0, 150.0, "EUR"))
    private val trades = List(3) { Transaction("t$it", "2026-01-0${it + 1}", "SAP.DE", "Kauf", 1.0, 100.0 + it) }

    @Before fun fresh() = Database.reopen(context)
    @After fun close() = Database.reopen(context)

    /** What 1.6 leaves behind on the phone. */
    private fun seed16() = assertTrue(old.edit()
        .putString("positions", StateCodec.encodePositions(positions))
        .putString("transactions", StateCodec.encodeTransactions(trades))
        .putString("transactions@d1", StateCodec.encodeTransactions(trades.take(1)))
        .putString("depots", """[{"Id":"d1","Name":"Zweit, \"neu\""}]""")
        .putString("watchlist", StateCodec.encodeWatchlist(listOf("SAP.DE", "MSFT")))
        .putString("wl_lists", "main|Watchlist\nx|Technik")
        .putString("cloud.account", "fixture/main").putBoolean("cloud.pending.ACCOUNT", true).putLong("cloud.revision", 9_000_000_000)
        .putInt("ibkr_new", 7).putBoolean("report_morning", false).putString("quiet_hours", "").commit())

    private fun <T> sql(block: (SQLiteDatabase) -> T): T =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use(block)
    private fun rows(key: String) = sql { db ->
        db.rawQuery("SELECT body FROM part WHERE key = ? ORDER BY pos", arrayOf(key)).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    @Test fun theDataOf16MovesOnce() {
        seed16()
        val before = old.all
        val store = Store(context)
        assertNotNull(store.database)
        assertEquals(before, store.prefs.all.filterKeys { !it.startsWith("db.") })
        assertEquals(positions, store.positions)
        assertEquals(trades, store.transactions)
        assertEquals(trades.take(1), store.of("d1").transactions)
        assertEquals("Zweit, \"neu\"", store.depots.single().name)
        assertFalse(store.reportMorning)
        assertEquals(StorageHealth.OK, store.database!!.health())
        assertNull(store.database!!.takeRecovery())
        // the preferences stay as they were, and later changes to them have no effect
        assertEquals(before, old.all.filterKeys { !it.startsWith("db.") })
        store.transactions = trades.drop(1)
        old.edit().putString("positions", "{}").commit()
        Database.reopen(context)
        assertEquals(positions, Store(context).positions)
        assertEquals(trades.drop(1), Store(context).transactions)
    }

    @Test fun aNewPhoneStartsEmpty() {
        val store = Store(context)
        assertFalse(store.onboarded)
        assertEquals(Store.DEFAULT_WATCHLIST, store.watchlist)
        assertNull(store.database!!.takeRecovery())
    }

    @Test fun oneBookingIsOneRow() {
        val store = Store(context)
        store.transactions = trades
        assertTrue(store.database!!.flush())
        assertEquals(3, rows("transactions").size)
        // a mark in a row that does not change stays, so only the edited row was written
        sql { it.execSQL("UPDATE part SET body = 'mark' WHERE key = 'transactions' AND pos = 0") }
        store.transactions = trades.take(2) + trades[2].copy(price = 5.0)
        assertTrue(store.database!!.flush())
        val rows = rows("transactions")
        assertEquals("mark", rows[0])
        assertEquals("[${rows[2]}]", StateCodec.encodeTransactions(listOf(trades[2].copy(price = 5.0))))
        store.transactions = trades.take(1)
        store.prefs.edit().remove("transactions").commit()
        assertTrue(rows("transactions").isEmpty())
    }

    @Test fun largeAndEmptyValuesSurviveARestart() {
        val many = List(20_000) { Transaction("t$it", "2026-01-02", "SAP.DE", "Kauf", 1.0, 100.0 + it) }
        val text = "ä🚀".repeat(300_000)
        val store = Store(context)
        store.transactions = many
        store.alerts = emptyList()
        store.prefs.edit().putString("large", text).putString("empty", "").putFloat("f", 0.1f).commit()
        Database.reopen(context)
        val again = Store(context)
        assertEquals(many, again.transactions)
        assertEquals(text, again.prefs.getString("large", null))
        assertEquals("", again.prefs.getString("empty", null))
        assertEquals("[]", again.prefs.getString("alerts", null))
        assertEquals(0.1f, again.prefs.getFloat("f", 0f))
    }

    @Test fun aDamagedFileComesBackFromTheCopy() {
        seed16()
        Store(context)
        Database.reopen(context) // the copy is written by now
        file.writeText("kaputt".repeat(5000))
        val vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>())
        assertEquals(positions, vm.state.value.positions)
        assertEquals(trades, vm.state.value.transactions)
        assertTrue(vm.state.value.message!!.contains("wiederhergestellt"))
        assertTrue(File(file.path + ".defekt").readText().startsWith("kaputt"))
        val store = Store(context)
        assertEquals(StorageHealth.RECOVERED, store.database!!.health())
        assertNull(store.database!!.takeRecovery())
        assertTrue(store.prefs.getBoolean("cloud.pending.ACCOUNT", false))
    }

    @Test fun aLostRowCountsAsDamage() {
        seed16()
        Store(context)
        Database.reopen(context)
        sql { it.execSQL("DELETE FROM part WHERE key = 'transactions' AND pos = 1") }
        assertEquals(trades, Store(context).transactions)
        assertNotNull(Store(context).database!!.takeRecovery())
    }

    @Test fun withoutTheMoveTheOldStorageGoesOn() {
        seed16()
        val block = File(file, "x").apply { mkdirs() } // no database can be opened here
        val store = Store(context)
        assertNull(store.database)
        assertEquals(trades, store.transactions)
        store.transactions = trades.take(2)
        Database.reopen(context)
        block.delete(); file.delete()
        assertNotNull(Store(context).database)
        assertEquals(trades.take(2), Store(context).transactions)
        assertEquals(positions, Store(context).positions)
    }

    @Test fun aRefusedWriteIsTriedAgain() {
        val store = Store(context)
        store.positions = positions
        assertTrue(store.database!!.flush())
        sql { it.execSQL("ALTER TABLE part RENAME TO gone") }
        assertFalse(store.savePortfolioSnapshot(trades, positions, emptyList()))
        assertEquals(StorageHealth.UNSAVED, store.database!!.health())
        assertEquals(trades, store.transactions)
        sql { it.execSQL("ALTER TABLE gone RENAME TO part") }
        assertTrue(store.database!!.flush())
        assertEquals(StorageHealth.OK, store.database!!.health())
        Database.reopen(context)
        assertEquals(trades, Store(context).transactions)
    }
}
