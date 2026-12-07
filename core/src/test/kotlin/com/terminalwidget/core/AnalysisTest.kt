package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AnalysisTest {
    private val days = listOf("2025-01-02", "2025-01-03", "2025-01-06", "2025-01-07", "2025-02-03", "2025-02-04")
    private val nvda = DailyHistory(days, listOf(100.0, 110.0, 120.0, 60.0, 65.0, 130.0), "USD", splits = listOf("2025-01-07" to 2.0))
    private val fx = FxHistory(mapOf("USD" to DailyHistory(listOf("2025-01-01"), listOf(1.25), "USD")), FxRates(mapOf("USD" to 1.25)))

    @Test fun valueSeriesWithSplitAndSell() {
        val tx = listOf(
            Transaction("1", "2025-01-02", "NVDA", "Kauf", 10.0, 100.0, 0.0, "USD"),
            Transaction("2", "2025-01-06", "NVDA", "Verkauf", 5.0, 120.0, 0.0, "USD"),
            Transaction("3", "2025-02-03", "NVDA", "Dividende", 0.0, 5.0, 1.25, "USD"),
        )
        val vs = assertNotNull(Analysis.valueSeries(tx, mapOf("NVDA" to nvda), "EUR", fx, endDate = "2025-02-04"))
        assertEquals(days, vs.dates)
        // 10 shares before the split = 20 in today's units at the adjusted close
        assertEquals(20 * 100.0 / 1.25, vs.value[0], 1e-9)
        assertEquals(10 * 120.0 / 1.25, vs.value[2], 1e-9) // 5 sold -> 10 today's units
        assertEquals((1000.0 - 600.0) / 1.25, vs.invested[2], 1e-9)
        assertEquals(3.0, vs.dividends[5], 1e-9)
        val twr = Analysis.twrIndex(vs.value, vs.invested, vs.dividends)
        assertEquals(100.0, twr[0])
        assertEquals(110.0, twr[1], 1e-9)
        val dd = assertNotNull(Analysis.drawdown(vs.dates, vs.value, vs.invested, vs.dividends))
        assertEquals((0.45 / 1.1 - 1) * 100, dd.max, 1e-9) // 1.1 -> 0.9 -> 0.45 (flow-free index)
        val months = Analysis.monthlyReturns(vs.dates, vs.value, vs.invested, vs.dividends)
        assertEquals(listOf("2025-01", "2025-02"), months.map { it.key })
    }

    @Test fun xirrKnownValues() {
        // 1000 in, 1100 out exactly one year later = 10 %
        assertEquals(0.1, Analysis.xirr(listOf("2024-01-01", "2024-12-31"), listOf(-1000.0, 1100.0)), 1e-3)
        assertTrue(Analysis.xirr(listOf("2024-01-01"), listOf(-1.0)).isNaN())
        assertTrue(Analysis.xirr(listOf("2024-01-01", "2025-01-01"), listOf(1.0, 2.0)).isNaN())
    }

    @Test fun allocationAndRange() {
        val a = Analysis.allocation(listOf("A" to 30.0, "B" to 70.0, "A" to 0.0, "" to 0.0))
        assertEquals(listOf("B", "A"), a.map { it.key })
        assertEquals(70.0, a[0].pct, 1e-9)
        val d = listOf("2025-01-01", "2025-06-01", "2025-12-01", "2026-01-05")
        assertEquals(2, Analysis.rangeStart(d, "YTD", LocalDate.of(2026, 1, 10))) // capped so two points remain
        assertEquals(0, Analysis.rangeStart(d, "MAX"))
    }

    @Test fun projection() {
        val h = DailyHistory(days, days.map { 10.0 }, "USD", dividends = listOf("2025-03-01" to 0.5, "2025-06-01" to 0.5, "2023-01-01" to 9.0))
        val p = Analysis.dividendProjection(listOf(Position("X", 100.0, 1.0)), mapOf("X" to h), FxRates(mapOf("USD" to 1.25)), "EUR", LocalDate.of(2025, 12, 1))
        assertEquals(80.0, p.single().second, 1e-9)
    }

    @Test fun parseDaily() {
        val body = """{"chart":{"result":[{"meta":{"currency":"GBp","gmtoffset":0},
            "timestamp":[1735819200,1735905600],"indicators":{"quote":[{"close":[1000,null]}]},
            "events":{"splits":{"1":{"date":1735819200,"numerator":2,"denominator":1}},"dividends":{"2":{"date":1735819200,"amount":10}}}}]}}"""
        val h = assertNotNull(History.parseDaily(body))
        assertEquals("GBP", h.currency)
        assertEquals(listOf(10.0), h.closes)
        assertEquals(2.0, h.splits.single().second)
        assertEquals(0.1, h.dividends.single().second, 1e-12)
    }
}
