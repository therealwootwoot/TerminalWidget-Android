package com.terminalwidget.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CashTest {
    private val tx = listOf(
        Transaction("t1", "2026-01-05", "MSFT", Transaction.BUY, 2.0, 100.0, 1.0, "EUR"),
        Transaction("t2", "2026-02-05", "MSFT", Transaction.SELL, 1.0, 120.0, 1.0, "EUR"),
        Transaction("t3", "2026-03-05", "MSFT", Transaction.DIVIDEND, 0.0, 5.0, 0.75, "USD"),
    )

    @Test fun movementsAndBalance() {
        val e = listOf(CashEntry("c1", "2026-01-05", CashAccount.DEPOSIT, 1000.0, "EUR"))
        val mv = CashAccount.movements(tx, e)
        assertEquals(4, mv.size)
        assertEquals("c1", mv[0].id) // ledger before trades on the same day
        assertEquals(-201.0, mv[1].amount, 1e-9)
        assertEquals(119.0, mv[2].amount, 1e-9)
        assertEquals(4.25, mv[3].amount, 1e-9)
        val (b, missing) = CashAccount.balance(mv, "EUR") { null }
        assertEquals(918.0, b, 1e-9); assertEquals(listOf("USD"), missing)
        assertEquals(918.0 + 4.25 * 0.5, CashAccount.balance(mv, "EUR") { 0.5 }.first, 1e-9)
        assertEquals(1, CashAccount.movements(tx, emptyList(), setOf("t1", "t2")).size)
    }

    @Test fun switchOnKeepsOldBookingsOut() {
        var c = CashAccount(currency = "EUR", fromTrades = true)
        assertNull(c.info(tx, FxRates()))
        c = c.switchOn(tx, 500.0, "2026-04-01") { "s" }
        val later = tx + Transaction("t4", "2026-04-02", "SAP", Transaction.BUY, 1.0, 100.0, 0.0, "EUR")
        val info = c.info(later, FxRates())!!
        assertEquals(400.0, info.balance, 1e-9)
        assertTrue(c.hasSimilar("2026-04-01", CashAccount.START, 500.001))
    }

    @Test fun desktopJson() {
        val text = """{"Enabled":true,"Currency":"usd","BaselineIds":["a","b"],"Entries":[{"Id":"x","Date":"2026-01-02","Kind":"Zinsen","Amount":1.5,"Currency":"USD","Note":"n"}],"FromTrades":false}"""
        val c = StateCodec.decodeCash(text)!!
        assertEquals("USD", c.currency); assertEquals(listOf("a", "b"), c.baselineIds); assertEquals(1.5, c.entries[0].amount, 0.0)
        assertEquals(c, StateCodec.decodeCash(StateCodec.encodeCash(c)))
        assertNull(StateCodec.decodeCash("""{"Watchlist":[]}"""))
    }

    @Test fun ibkrCashPlan() {
        val r = FlexReport(true, cash = listOf(
            FlexCash(listOf("C1"), "2026-02-01", CashAccount.DEPOSIT, 5000.0, "EUR", "", false),
            FlexCash(listOf("C2"), "2026-07-05", CashAccount.INTEREST, 1.1, "EUR", "", true),
        ))
        assertEquals(listOf(CashPlanState.OFF, CashPlanState.KNOWN), Ibkr.cashPlan(r, emptyList(), false).map { it.state })
        assertEquals(CashPlanState.NEW, Ibkr.cashPlan(r, emptyList(), true)[0].state)
        val manual = CashEntry("m", "2026-02-01", CashAccount.DEPOSIT, 5000.0, "EUR")
        assertEquals(CashPlanState.DUP, Ibkr.cashPlan(r, listOf(manual), true)[0].state)
        val imported = Ibkr.toCashEntry(r.cash[0], "n")
        assertTrue("C1" in Ibkr.knownIds(emptyList(), listOf(imported)))
    }
}
