package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class RiskTest {
    private fun hist(start: LocalDate, n: Int, f: (Int) -> Double): DailyHistory {
        val d = ArrayList<String>(); val c = ArrayList<Double>()
        var day = start; var i = 0
        while (d.size < n) { if (day.dayOfWeek.value <= 5) { d += day.toString(); c += f(i); i++ }; day = day.plusDays(1) }
        return DailyHistory(d, c, "EUR")
    }

    @Test fun matrixAndStats() {
        val s = LocalDate.of(2025, 1, 1)
        val a = hist(s, 120) { 100.0 * (1 + 0.01 * kotlin.math.sin(it / 3.0)) }
        val b = hist(s, 120) { 50.0 * (1 + 0.02 * kotlin.math.sin(it / 3.0)) }
        val m = Risk.returnMatrix(mapOf("A" to a, "B" to b))
        assertTrue(m.ok); assertEquals(119, m.dates.size)
        val st = Risk.stats(m, mapOf("A" to 500.0, "B" to 500.0, "X" to 100.0), bench = "A")
        assertTrue(st.ok); assertTrue(st.vol > 0); assertTrue(st.avgCorr > 0.99)
        assertEquals(1000.0 / 1100 * 100, st.covered, 1e-6)
        assertEquals(100.0, st.rows.sumOf { it.riskShare }, 1e-6)
        assertFalse(Risk.returnMatrix(mapOf("A" to hist(s, 20) { 1.0 + it })).ok)
        val stress = Risk.stress(st, listOf(Triple("A", 500.0, "EUR"), Triple("B", 500.0, "USD")), "EUR")
        assertTrue(stress.any { it.name.startsWith("Fremd") })
    }

    @Test fun varQuantile() {
        val r = DoubleArray(101) { (it - 50) / 1000.0 }
        assertEquals(4.5, Risk.historicVar(r, 95.0), 1e-9)
    }

    @Test fun monthTableAndDrawdowns() {
        val dates = ArrayList<String>(); var d = LocalDate.of(2024, 1, 2)
        while (dates.size < 300) { if (d.dayOfWeek.value <= 5) dates += d.toString(); d = d.plusDays(1) }
        val r = DoubleArray(dates.size) { i -> if (i in 50..69) -0.01 else 0.002 }
        val t = Risk.monthlyTable(dates, r)
        assertTrue(t.ok); assertEquals(listOf(2024, 2025), t.years.map { it.year })
        assertFalse(t.years[0].partial); assertTrue(t.years[1].partial)
        val eps = Risk.drawdownEpisodes(dates, r)
        assertEquals(1, eps.size); assertTrue(eps[0].depth < -15); assertFalse(eps[0].open)
        val now = Risk.currentDrawdown(dates, r)
        assertEquals(0.0, now.first, 1e-9)
        assertTrue(Risk.summary(t, eps, now).any { it.startsWith("Tiefster") })
    }
}
