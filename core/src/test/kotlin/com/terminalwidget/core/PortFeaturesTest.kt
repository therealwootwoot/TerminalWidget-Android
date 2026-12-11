package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** Desktop 28/29 features ported to Android: gap / cross alerts, targets, notes, events, chart compare and log scale. */
class PortFeaturesTest {
    @Test fun goldenCrossFoundWithinLookback() {
        // 230 falling closes, then a sharp rise: SMA50 crosses above SMA200 near the end
        val closes = (0 until 230).map { 200.0 - it * 0.5 } + (1..40).map { 85.0 + it * 6.0 }
        val c = assertNotNull(Indicators.smaCross(closes))
        assertNotNull(c.goldenDays)
        assertTrue(c.spread > 0)
        assertTrue(c.above)
        assertNull(Indicators.smaCross(closes.take(150)))
    }

    @Test fun crossAndGapAlertsEvaluate() {
        val ctx = AlertContext(gapPct = 3.4, crossSpread = 1.2, crossGoldenDays = 2, crossDeathDays = null)
        assertEquals(AlertKind.GAP, AlertKind.of("Gap% >="))
        assertEquals(AlertKind.CROSS, AlertKind.of("Golden Cross"))
        assertTrue(Alerts.evaluate("Gap% >=", 3.0, "EUR", 0.0, ctx).met)
        assertFalse(Alerts.evaluate("Gap% <=", -3.0, "EUR", 0.0, ctx).met)
        assertTrue(Alerts.evaluate("Golden Cross", 5.0, "EUR", 0.0, ctx).met)
        assertFalse(Alerts.evaluate("Golden Cross", 1.0, "EUR", 0.0, ctx).met)
        val death = Alerts.evaluate("Death Cross", 5.0, "EUR", 0.0, ctx)
        assertTrue(death.ok && !death.met)
        assertTrue(death.text.contains("keine Kreuzung"))
        assertFalse(Alerts.evaluate("Gap% >=", 1.0, "EUR", 0.0, AlertContext()).ok)
    }

    @Test fun quoteGapFromOpenAndPrevClose() {
        val q = Quote("X", "X", "USD", 105.0, prevClose = 100.0, open = 103.0)
        assertEquals(3.0, q.gapPct!!, 1e-9)
    }

    @Test fun desktopTargetsAndNotesRoundTrip() {
        val cfg = """{ "Watchlist": ["NVDA"], "OwnTargets": { "nvda": { "Price": 150.5, "Currency": "USD" }, "SAP.DE": { "Price": 0, "Currency": "EUR" } } }"""
        val t = assertNotNull(TickerMeta.decodeTargets(cfg))
        assertEquals(OwnTarget(150.5, "USD"), t["NVDA"])
        assertEquals(1, t.size)
        assertEquals(t, TickerMeta.decodeTargets(TickerMeta.encodeTargets(t)))
        // a config.json without targets is not a target map
        assertNull(TickerMeta.decodeTargets("""{ "Watchlist": ["A"] }"""))
        val notes = assertNotNull(TickerMeta.decodeNotes("""{ "MSFT": { "Text": "Cloud-These", "Updated": "2026-12-01 10:00" }, "X": { "Text": "  " } }"""))
        assertEquals("Cloud-These", notes["MSFT"]?.text)
        assertEquals(1, notes.size)
        val fx = FxRates(mapOf("USD" to 1.1))
        assertEquals(10.0, TickerMeta.targetDistPct(OwnTarget(110.0, "USD"), Quote("NVDA", "", "USD", 100.0, 99.0), fx)!!, 1e-9)
        assertEquals("abc…", TickerMeta.snippet("abc defgh", 5))
    }

    @Test fun quoteSummaryParsesNextEarningsAndExDate() {
        val body = """{"quoteSummary":{"result":[{"calendarEvents":{"earnings":{"earningsDate":[{"raw":1801094400,"fmt":"2027-01-28"},{"raw":1801526400}]},
            "exDividendDate":{"raw":1765411200},"dividendDate":{"raw":1766016000}},"summaryDetail":{"dividendRate":{"raw":3.32}}}],"error":null}}"""
        val e = assertNotNull(Events.parseSummary(body, "2026-12-09", 5))
        assertEquals("2027-01-28", e.earningsDate)
        assertEquals("2027-02-02", e.earningsEnd)
        assertEquals("2025-12-11", e.exDividendDate)
        assertEquals(3.32, e.dividendRate!!, 1e-9)
        val back = assertNotNull(Events.decode(Events.encode(mapOf("MSFT" to e))))["MSFT"]
        assertEquals(e, back)
        assertTrue(Events.isCrumb("aB3.xYz/9"))
        assertFalse(Events.isCrumb("<html>"))
    }

    @Test fun calendarSortsAndAddsEstimatedExDates() {
        val today = LocalDate.parse("2026-12-09")
        val ev = mapOf(
            "MSFT" to TickerEvents(earningsDate = "2026-12-10", exDividendDate = "2026-12-20"),
            "NVDA" to TickerEvents(earningsDate = "2027-03-30"),
        )
        val cal = Events.calendar(ev, listOf("MSFT", "NVDA", "KO"), today, 60, listOf("KO" to LocalDate.parse("2026-12-14"), "MSFT" to LocalDate.parse("2026-12-19")))
        assertEquals(listOf("MSFT", "KO", "MSFT"), cal.map { it.ticker })
        assertTrue(cal[1].estimated)
        assertEquals("morgen", cal[0].whenText)
        val line = assertNotNull(Events.reportLine(cal.take(1), setOf("MSFT")))
        assertEquals("Termine: MSFT Zahlen morgen", line)
        assertEquals("in 3 T", Events.earningsBadge("2026-12-12", today))
    }

    @Test fun compareLinesAreAlignedAndRebased() {
        val main = (0 until 5).map { Bar(1_000_000L + it * 86_400L, 100.0 + it) }
        val other = ChartSeries("B", "B", "USD", "", 0.0, null, 0, 0, listOf(Bar(1_000_000L + 86_400L, 50.0), Bar(1_000_000L + 3 * 86_400L, 55.0)))
        val al = Charts.alignCompare(main, other, true, 0)
        assertTrue(al[0].isNaN())
        assertEquals(listOf(50.0, 50.0, 55.0, 55.0), al.drop(1))
        val m = ChartModel(main, main, DoubleArray(5), DoubleArray(5), DoubleArray(5), DoubleArray(5), DoubleArray(5), DoubleArray(5), null, 100.0,
            compare = listOf(CompareLine("B", al)))
        val (sym, vals, pct) = m.rebasedCompare().single()
        assertEquals("B", sym)
        assertEquals(101.0, vals[1], 1e-9)
        assertEquals(10.0, pct[4], 1e-9)
        assertEquals(listOf("A", "B"), Charts.toggleCompare(listOf("A"), "b"))
        assertEquals(listOf("B"), Charts.toggleCompare(listOf("A", "B"), "A"))
        assertEquals(listOf("A", "B", "C"), Charts.toggleCompare(listOf("A", "B", "C"), "D"))
    }

    @Test fun logScaleFracRoundTrips() {
        assertEquals(0.5, Charts.frac(100.0, 10.0, 1000.0, true), 1e-9)
        assertEquals(100.0, Charts.fromFrac(0.5, 10.0, 1000.0, true), 1e-6)
        assertEquals(0.5, Charts.frac(505.0, 10.0, 1000.0, false), 1e-9)
    }
}

class PlansKestTest {
    private val plan = SavingsPlan("p", "EUNL.DE", 100.0, "EUR", 1.0, day = 5, start = "2025-11-05", increase = 10.0, pause = "Jul, 8")

    @Test fun savingsOccurrenceIdentityAndInvalidValues() {
        val date = LocalDate.parse("2026-11-05")
        val id = SavingsPlans.bookingId(plan.id, date)
        assertEquals(id, SavingsPlans.bookingId(plan.id, date))
        assertTrue(id != SavingsPlans.bookingId(plan.id, date.plusMonths(1)))
        assertTrue(id != SavingsPlans.bookingId("other", date))
        assertNull(SavingsPlans.booking(plan, date, Double.NaN, id))
        assertNull(SavingsPlans.booking(plan, date, Double.POSITIVE_INFINITY, id))
        assertNull(SavingsPlans.booking(plan.copy(fee = -1.0), date, 100.0, id))
        assertEquals(id, assertNotNull(SavingsPlans.booking(plan, date, 100.0, id)).id)
    }

    @Test fun dueDatesSkipPauseAndBooked() {
        assertEquals(listOf(7, 8), SavingsPlans.pauseMonths("Jul, 8"))
        assertEquals(listOf(7, 12), SavingsPlans.pauseMonths("juli,dez"))
        assertEquals("Jul, Aug", SavingsPlans.formatPause(listOf(8, 7)))
        val due = SavingsPlans.dueDates(plan.copy(lastBooked = "2026-05-05"), LocalDate.parse("2026-09-10"))
        assertEquals(listOf("2026-06-05", "2026-09-05"), due.map { it.toString() })
        assertEquals(100.0, SavingsPlans.amountOn(plan, LocalDate.parse("2026-11-04")), 1e-9)
        assertEquals(110.0, SavingsPlans.amountOn(plan, LocalDate.parse("2026-11-05")), 1e-9)
        val t = assertNotNull(SavingsPlans.booking(plan, LocalDate.parse("2026-11-05"), 109.0, "x"))
        assertEquals(1.0, t.shares, 1e-9)
        assertEquals(LocalDate.parse("2026-12-05"), SavingsPlans.nextDate(plan, LocalDate.parse("2026-11-06")))
        val back = assertNotNull(SavingsPlans.decode(SavingsPlans.encode(listOf(plan))))
        assertEquals(listOf(plan), back)
        assertEquals("2026-01-02" to 10.0, SavingsPlans.closeOnOrBefore(listOf("2026-01-02", "2026-01-05"), listOf(10.0, 11.0), "2026-01-04"))
    }

    @Test fun kestOffsetsLossesAndCreditsWithholding() {
        val tx = listOf(
            Transaction("1", "2025-03-01", "A", Transaction.BUY, 10.0, 100.0, 0.0, "EUR"),
            Transaction("2", "2026-02-01", "A", Transaction.SELL, 10.0, 150.0, 5.0, "EUR"),
            Transaction("3", "2026-01-10", "B", Transaction.BUY, 10.0, 50.0, 0.0, "EUR"),
            Transaction("4", "2026-06-10", "B", Transaction.SELL, 10.0, 40.0, 0.0, "EUR"),
            Transaction("5", "2026-07-01", "C", Transaction.DIVIDEND, 0.0, 100.0, 30.0, "EUR"),
        )
        val r = Kest.realized(tx, 2026, "EUR") { v, _, _ -> v }
        val e = Kest.estimate(r)
        assertEquals(500.0, e.gains, 1e-9)       // 1500 - 1000, the 5 fee added back
        assertEquals(-100.0, e.losses, 1e-9)
        assertEquals(500.0, e.taxableBase, 1e-9) // 400 + 100 dividend
        assertEquals(137.5, e.taxGross, 1e-9)
        assertEquals(15.0, e.creditApplied, 1e-9)
        assertEquals(15.0, e.excess, 1e-9)
        assertEquals(122.5, e.taxDue, 1e-9)
        assertEquals(listOf(2025, 2026), Kest.years(tx, 2026))
        val h = Kest.yearEndHints(e, listOf(Triple("D", 800.0, 1000.0), Triple("E", 1200.0, 1000.0)))
        assertEquals("Losses", h.mode)
        assertEquals(55.0, h.saving, 1e-9)
    }
}
