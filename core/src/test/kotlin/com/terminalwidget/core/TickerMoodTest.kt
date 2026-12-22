package com.terminalwidget.core

import kotlin.test.*

class TickerMoodTest {
    @Test fun sevenBandsAndInvalidQuotes() {
        val changes = listOf(5.0, 4.99, 1.0, 0.15, 0.149, 0.0, -0.149, -0.15, -0.999, -1.0, -4.99, -5.0)
        assertEquals(TickerMood.entries.toList(), changes.map(TickerMood::of).distinct())
        assertEquals(listOf(1, 2, 1, 3, 2, 2, 1), changes.groupingBy(TickerMood::of).eachCount().values.toList())
        for (invalid in listOf(null, Double.NaN, Double.POSITIVE_INFINITY)) assertNull(TickerMood.of(invalid))
    }

    @Test fun lineMigratesAndNumbersOnlyStaysQuiet() {
        assertEquals(PulsFigure.ROCKET, PulsFigure.restore("LINE"))
        assertEquals(PulsFigure.COMET, PulsFigure.restore(null))
        for (figure in PulsFigure.entries) for (play in Playfulness.entries) {
            assertEquals(figure, PulsFigure.restore(figure.name))
            for (change in listOf(-0.1, -0.5, -2.0, -5.0)) {
                assertNull(figure.saying(change, play, BadDayTone.NUMBERS))
                assertNotNull(figure.saying(change, play, BadDayTone.CHEER))
            }
        }
        assertEquals(3, PulsFigure.entries.map { it.saying(5.0, Playfulness.CRAZY, BadDayTone.HUMOR) }.distinct().size)
    }

    @Test fun noMultiDayChangeForDailyMood() {
        val s = ChartSeries("TEST", "", "", "", 105.0, 40.0, 86400, 0, listOf(Bar(0, 100.0), Bar(86400, 105.0)))
        assertNull(chartDayPct(null, s, Timeframe.Y5))
        assertEquals(5.0, chartDayPct(null, s, Timeframe.M3))
        assertEquals(5.0, chartDayPct(Quote("TEST", "", "", 105.0, 100.0), s, Timeframe.Y5))
    }
}
