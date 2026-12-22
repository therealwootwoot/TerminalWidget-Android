package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DailyReportTest {
    private val quotes = mapOf(
        "NVDA" to Quote("NVDA", "NVIDIA", "EUR", 110.0, 100.0),
        "SAP.DE" to Quote("SAP.DE", "SAP", "EUR", 99.0, 100.0),
        "AMD" to Quote("AMD", "AMD", "EUR", 50.0, 49.0),
    )

    @Test fun eveningWithDepot() {
        val sum = Portfolio.summarize(listOf(Position("NVDA", 10.0, 80.0, "EUR"), Position("SAP.DE", 10.0, 100.0, "EUR")), quotes, FxRates(), "EUR")
        val t = DailyReport.build(sum, quotes.values.toList(), true, 2.5, false)!!
        assertTrue(t.title.startsWith("Depot heute +"))
        assertTrue("NVDA +10,0 %" in t.body)
        assertTrue("Diese Woche +2,50 %" in t.body)
        assertTrue("Watchlist: AMD" in t.body)
    }

    @Test fun hiddenAmounts() {
        val sum = Portfolio.summarize(listOf(Position("NVDA", 10.0, 80.0, "EUR")), quotes, FxRates(), "EUR")
        val t = DailyReport.build(sum, emptyList(), false, null, true)!!
        assertFalse("€" in t.title + t.body)
    }

    @Test fun nothingToSay() {
        assertNull(DailyReport.build(Portfolio.summarize(emptyList(), quotes, FxRates(), "EUR"), emptyList(), true, null, false))
    }

    @Test fun reportTimesSkipTheWeekendAndDropLateRuns() {
        val at = java.time.LocalTime.of(8, 30)
        fun t(s: String) = java.time.LocalDateTime.parse(s)
        // Thursday before / after 8:30, Friday after 8:30 -> Monday
        kotlin.test.assertEquals(t("2026-12-17T08:30"), DailyReport.nextRun(t("2026-12-17T07:00"), at))
        kotlin.test.assertEquals(t("2026-12-18T08:30"), DailyReport.nextRun(t("2026-12-17T08:30"), at))
        kotlin.test.assertEquals(t("2026-12-21T08:30"), DailyReport.nextRun(t("2026-12-18T09:00"), at))
        kotlin.test.assertEquals(t("2026-12-21T08:30"), DailyReport.nextRun(t("2026-12-19T12:00"), at))
        kotlin.test.assertFalse(DailyReport.tooLate(t("2026-12-17T08:31"), at))
        kotlin.test.assertFalse(DailyReport.tooLate(t("2026-12-17T11:30"), at))
        kotlin.test.assertTrue(DailyReport.tooLate(t("2026-12-17T11:31"), at))
        // the evening report shortly after midnight still counts
        kotlin.test.assertFalse(DailyReport.tooLate(t("2026-12-18T00:10"), java.time.LocalTime.of(22, 15)))
    }
}
