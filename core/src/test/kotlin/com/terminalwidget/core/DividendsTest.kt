package com.terminalwidget.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DividendsTest {
    private val today = LocalDate.parse("2026-12-09")
    private val fx = FxRates(mapOf("USD" to 1.1))

    private fun hist(cur: String, vararg divs: Pair<String, Double>) =
        DailyHistory(listOf("2026-12-08"), listOf(100.0), cur, dividends = divs.toList())

    @Test fun quarterlyPayerProjectsFourPayments() {
        val h = hist("USD", "2025-11-01" to 0.5, "2026-02-10" to 0.5, "2026-05-10" to 0.5, "2026-08-10" to 0.5, "2026-11-10" to 0.6)
        val c = Dividends.build(
            listOf(Position("KO", 100.0, 50.0, "USD"), Position("TSLA", 10.0, 200.0, "USD")),
            mapOf("KO" to h, "TSLA" to hist("USD")),
            mapOf("KO" to Quote("KO", "Coca-Cola", "USD", 70.0, 69.0)),
            fx, "EUR", emptyList(), today,
        )
        // 2025-11-01 is older than 12 months and ignored
        assertEquals(4, c.upcoming.size)
        assertEquals(LocalDate.parse("2027-02-10"), c.upcoming.first().exDate)
        val k = c.holdings.single()
        assertEquals(2.1, k.perShare, 1e-9)
        assertEquals(2.1 / 70.0 * 100, k.yieldPct!!, 1e-9)
        assertEquals(2.1 / 50.0 * 100, k.yocPct!!, 1e-9)
        assertEquals(210.0 / 1.1, c.annual, 1e-6)
        assertEquals(listOf("TSLA"), c.withoutDividend)
        assertEquals(YearMonth.of(2026, 12), c.months.first().first)
        assertEquals(12, c.months.size)
        assertEquals(c.annual, c.months.sumOf { it.second }, 1e-6)
        assertEquals(60.0 / 1.1, c.months.first { it.first == YearMonth.of(2027, 11) }.second, 1e-6)
        assertNotNull(c.yieldPct)
    }

    @Test fun receivedFromBookings() {
        val tx = listOf(
            Transaction("1", "2026-03-01", "KO", Transaction.DIVIDEND, 0.0, 10.0, 1.5, "EUR"),
            Transaction("2", "2025-06-01", "KO", Transaction.DIVIDEND, 0.0, 10.0, 0.0, "EUR"),
            Transaction("3", "2025-12-20", "KO", Transaction.DIVIDEND, 0.0, 4.0, 0.0, "EUR"),
        )
        val c = Dividends.build(emptyList(), emptyMap(), emptyMap(), fx, "EUR", tx, today)
        assertEquals(8.5 + 4.0, c.received12m, 1e-9)
        assertEquals(8.5, c.receivedThisYear, 1e-9)
        assertTrue(c.upcoming.isEmpty())
    }

    @Test fun exSoonWithinThreeDays() {
        val c = Dividends.build(
            listOf(Position("KO", 1.0, 50.0, "USD")),
            mapOf("KO" to hist("USD", "2025-12-11" to 0.5, "2026-03-11" to 0.5)),
            emptyMap(), fx, "EUR", emptyList(), today,
        )
        assertEquals(listOf(LocalDate.parse("2026-12-11")), Dividends.exSoon(c, today).map { it.exDate })
    }
}
