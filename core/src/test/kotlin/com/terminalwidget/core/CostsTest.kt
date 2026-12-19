package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals

class CostsTest {
    private val id: (Double, String, String) -> Double = { v, _, _ -> v }
    private val tx = listOf(
        Transaction("1", "2026-01-05", "AAA", Transaction.BUY, 10.0, 100.0, 5.0, "EUR", broker = "X"),
        Transaction("2", "2026-02-05", "BBB", Transaction.BUY, 1.0, 100.0, 3.0, "EUR"),
        Transaction("3", "2026-03-05", "AAA", Transaction.SELL, 5.0, 120.0, 1.0, "EUR", broker = "X"),
        Transaction("4", "2025-03-05", "AAA", Transaction.BUY, 5.0, 100.0, 9.0, "EUR"),
        Transaction("5", "2026-04-05", "AAA", Transaction.DIVIDEND, 0.0, 10.0, 1.0, "EUR"),
    )

    @Test fun sumsOnlyTradesOfTheYear() {
        val r = Costs.report(tx, 2026, id)
        assertEquals(3, r.trades)
        assertEquals(9.0, r.fees, 1e-9)
        assertEquals(1000.0 + 100.0 + 600.0, r.turnover, 1e-9)
        assertEquals(3.0, r.avgFee, 1e-9)
        assertEquals(9.0 / 1700.0 * 100, r.feePct, 1e-9)
    }

    @Test fun groupsAndFlagsExpensiveTrades() {
        val r = Costs.report(tx, 2026, id)
        assertEquals("AAA", r.byTicker.first().first)
        assertEquals(listOf("X", "ohne Broker"), r.byBroker.map { it.first })
        assertEquals(listOf("BBB"), r.expensive.map { it.first })
    }

    @Test fun emptyYear() {
        val r = Costs.report(tx, 2030, id)
        assertEquals(0, r.trades); assertEquals(0.0, r.feePct, 0.0)
    }
}
