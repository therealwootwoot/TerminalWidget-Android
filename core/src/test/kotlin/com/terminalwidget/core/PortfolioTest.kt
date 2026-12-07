package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PortfolioTest {
    private val fx = FxRates(mapOf("USD" to 1.10, "CHF" to 0.95))

    @Test fun fxConvert() {
        assertEquals(100.0, fx.convert(110.0, "USD", "EUR")!!, 1e-9)
        assertEquals(95.0, fx.convert(100.0, "EUR", "CHF")!!, 1e-9)
        assertEquals(110.0 / 0.95, fx.convert(100.0, "CHF", "USD")!!, 1e-9)
        assertNull(fx.convert(1.0, "JPY", "EUR"))
        assertEquals(5.0, fx.convert(5.0, "JPY", "JPY"))
    }

    @Test fun valuesAcrossCurrencies() {
        val pos = Position("NVDA", 10.0, 90.0, "EUR")
        val q = Quote("NVDA", "NVIDIA", "USD", price = 110.0, prevClose = 99.0)
        val v = Portfolio.value(pos, q, fx, "EUR")
        assertEquals(1000.0, v.marketValue!!, 1e-9)
        assertEquals(900.0, v.cost!!, 1e-9)
        assertEquals(100.0, v.pnl!!, 1e-9)
        assertEquals(100.0 / 9.0, v.pnlPct!!, 1e-9)
        assertEquals(100.0, v.dayPnl!!, 1e-9)
    }

    @Test fun summarySkipsMissing() {
        val positions = listOf(
            Position("NVDA", 10.0, 100.0, "USD"),
            Position("ABBN.SW", 5.0, 40.0, "CHF"),
            Position("7203.T", 100.0, 2500.0, "JPY"),
        )
        val quotes = mapOf(
            "NVDA" to Quote("NVDA", "", "USD", 110.0, 110.0),
            "ABBN.SW" to Quote("ABBN.SW", "", "CHF", 47.5, 45.0),
            "7203.T" to Quote("7203.T", "", "JPY", 2600.0, 2600.0),
        )
        val s = Portfolio.summarize(positions, quotes, fx, "EUR")
        assertEquals(1, s.incomplete)
        assertEquals(1000.0 + 250.0, s.marketValue, 1e-9)
        assertEquals(1000.0 / 1.1 + 200.0 / 0.95, s.cost, 1e-9)
        assertEquals(12.5 / 0.95, s.dayPnl, 1e-9)
        assertEquals("NVDA", s.positions.first().position.ticker)
    }

    @Test fun neededCurrencies() {
        val set = Portfolio.neededCurrencies(
            listOf(Position("A", 1.0, 1.0, "EUR"), Position("B", 1.0, 1.0, "GBP")),
            mapOf("A" to Quote("A", "", "USD", 1.0, null)), "CHF",
        )
        assertEquals(setOf("CHF", "GBP", "USD"), set)
    }

    @Test fun upsertKeepsOrder() {
        val l = listOf(Position("A", 1.0, 1.0), Position("B", 1.0, 1.0))
        assertEquals(listOf("A", "B"), Portfolio.upsert(l, Position("A", 2.0, 1.0)).map { it.ticker })
        assertEquals(2.0, Portfolio.upsert(l, Position("A", 2.0, 1.0))[0].shares)
        assertEquals(listOf("A", "B", "C"), Portfolio.upsert(l, Position("C", 1.0, 1.0)).map { it.ticker })
    }
}
