package com.terminalwidget.app

import com.terminalwidget.app.ui.depotSeries
import com.terminalwidget.app.ui.greeting
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class HomeLogicTest {
    @Test fun greetingByHour() {
        assertEquals("Guten Morgen", greeting(LocalDateTime.of(2026, 1, 1, 7, 0)))
        assertEquals("Guten Tag", greeting(LocalDateTime.of(2026, 1, 1, 13, 0)))
        assertEquals("Guten Abend", greeting(LocalDateTime.of(2026, 1, 1, 20, 0)))
        assertEquals("Gute Nacht", greeting(LocalDateTime.of(2026, 1, 1, 2, 0)))
    }

    @Test fun depotSeriesEndsAtMarketValue() {
        val q = Quote("AAA", "A", "EUR", 110.0, 100.0, spark = listOf(100.0, 105.0, 110.0))
        val b = Quote("BBB", "B", "EUR", 50.0, 50.0, spark = listOf(40.0, 50.0))
        val sum = Portfolio.summarize(listOf(Position("AAA", 2.0, 90.0, "EUR"), Position("BBB", 1.0, 40.0, "EUR")), mapOf("AAA" to q, "BBB" to b), FxRates(), "EUR")
        val s = depotSeries(sum, 10)
        assertEquals(10, s.size)
        assertEquals(sum.marketValue, s.last(), 1e-9)
        assertEquals(2 * 100.0 + 40.0, s.first(), 1e-9)
        assertTrue(s.zipWithNext().all { (a, c) -> c >= a })
    }

    @Test fun depotSeriesEmptyWithoutSparks() {
        val q = Quote("AAA", "A", "EUR", 110.0, 100.0)
        val sum = Portfolio.summarize(listOf(Position("AAA", 2.0, 90.0, "EUR")), mapOf("AAA" to q), FxRates(), "EUR")
        assertTrue(depotSeries(sum).isEmpty())
    }
}
