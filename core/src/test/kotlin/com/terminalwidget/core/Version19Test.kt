package com.terminalwidget.core

import java.time.LocalDate
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class Version19Test {
    private fun history(from: String, to: String, currency: String = "EUR", price: (Int) -> Double): DailyHistory {
        val days = generateSequence(LocalDate.parse(from)) { it.plusDays(1) }.takeWhile { it <= LocalDate.parse(to) }.filter { it.dayOfWeek.value <= 5 }.map { it.toString() }.toList()
        return DailyHistory(days, days.indices.map(price), currency)
    }

    // ---- crisis ----
    private val corona = Crisis.SCENARIOS.first { it.id == "corona" }

    @Test fun crisisUsesRealPricesThenBetaThenNothing() {
        val index = history("2019-01-01", "2024-12-31") { 100 * (1 + 0.01 * ((it * 7919) % 5 - 2)) * if (it > 313) 0.8 else 1.0 }
        val double = DailyHistory(index.dates, index.closes.map { it * 2 }, "EUR")
        val young = double.let { h -> val n = h.dates.indexOfFirst { it >= "2022-01-03" }; DailyHistory(h.dates.drop(n), h.closes.drop(n), "EUR") }
        val r = Crisis.replay(mapOf("OLD" to double, "NEW" to young), mapOf("OLD" to 600.0, "NEW" to 300.0), index, listOf(corona)).single()
        assertEquals(setOf("OLD" to Crisis.Kind.REAL, "NEW" to Crisis.Kind.ESTIMATED), r.rows.map { it.symbol to it.kind }.toSet())
        assertEquals(66.7, r.real, 0.1); assertEquals(33.3, r.estimated, 0.1)
        // both move like the index: the depot does, too
        assertEquals(r.indexPct, r.depotPct, 1e-6)
        assertEquals(900 * r.depotPct / 100, r.money, 1e-6)
        val none = Crisis.replay(mapOf("NEW" to young), mapOf("NEW" to 300.0), null, listOf(corona)).single()
        assertFalse(none.ok); assertEquals(100.0, none.missing, 1e-9)
        assertTrue(Crisis.insights(listOf(none)).isEmpty())
        assertTrue(Crisis.insights(listOf(r)).isNotEmpty())
    }

    @Test fun crisisWindowNeedsPricesAtTheStart() {
        val late = history("2020-03-05", "2021-01-01") { 100.0 }
        assertNull(Crisis.window(late, corona.from, corona.to))
        val fall = history("2020-02-10", "2020-04-01") { if (it < 20) 100.0 else if (it < 25) 50.0 else 70.0 }
        val w = Crisis.window(fall, corona.from, corona.to)!!
        assertEquals(-0.3, w.ret, 1e-9); assertEquals(-0.5, w.low, 1e-9)
    }

    // ---- depot check ----
    @Test fun depotCheckScoresSpreadAndNamesTheStep() {
        assertNull(DepotCheck.check(emptyList(), null, emptyMap(), "EUR"))
        val one = DepotCheck.check(listOf(DepotCheck.Holding("A", 100.0, "USD")), null, emptyMap(), "EUR")!!
        assertEquals(0.0 to 25.0, one.points(DepotCheck.Area.SPREAD))
        assertEquals(0.0, one.points(DepotCheck.Area.CURRENCY).first, 1e-9)
        val up = history("2023-01-02", "2024-12-31") { 100.0 + it }
        val eight = (1..8).map { DepotCheck.Holding("S$it", 10.0, "EUR") }
        val stats = Risk.Stats(true, var95 = 1.0, maxDd = -10.0, avgCorr = 0.2, covered = 100.0)
        val good = DepotCheck.check(eight, stats, eight.associate { it.symbol to up }, "EUR")!!
        assertEquals(100, good.score); assertTrue(good.actions.isEmpty())
        val down = history("2023-01-02", "2024-12-31") { 1000.0 - it }
        val bad = DepotCheck.check(eight, stats, eight.associate { it.symbol to down }, "EUR")!!
        assertTrue(bad.actions.first().action.contains("S1"))
        assertTrue(bad.score < good.score)
    }

    // ---- savings plan time travel ----
    @Test fun timeTravelOnFlatAndFallingPrices() {
        val flat = history("2023-01-02", "2023-12-29") { 50.0 }
        val r = TimeTravel.run(flat, 100.0, feePct = 1.0)!!
        assertEquals(12, r.months); assertEquals(1200.0, r.invested, 1e-9); assertEquals(1188.0, r.endValue, 1e-6); assertEquals(12.0, r.fees, 1e-6)
        assertEquals(100.0, r.underwater, 1e-9)
        assertEquals(r.points.last().value, r.endValue, 1e-9)
        // prices that fall and come back: saving monthly buys cheaper than all at once
        val dip = history("2022-01-03", "2023-12-29") { 100 - 50 * kotlin.math.sin(Math.PI * it / 519) }
        val d = TimeTravel.run(dip, 100.0)!!
        assertTrue(d.endValue > d.lumpEnd); assertTrue(d.worstPct < 0); assertTrue(d.xirr > d.lumpXirr)
        assertEquals(1000.0, TimeTravel.run(flat, 0.0, lump = 1000.0)!!.endValue, 1e-6)
        assertNotNull(TimeTravel.problem(flat, 0.0, 0.0, 0.0)); assertNull(TimeTravel.run(flat, Double.NaN))
        assertNotNull(TimeTravel.problem(DailyHistory(flat.dates.take(10), flat.closes.take(10), "EUR"), 1.0, 0.0, 0.0))
    }

    // ---- future ----
    @Test fun futurePlanWithoutFluctuationIsCompoundInterest() {
        val pool = DoubleArray(50) { 0.01 }
        val r = FuturePlan.run(pool, FuturePlan.Input(1000.0, 100.0, 2, goal = 4000.0), runs = 50)!!
        val q = 1.01.pow(24)
        assertEquals(1000 * q + 100 * (q - 1) / 0.01, r.p50.last(), 1e-6)
        assertEquals(r.p10.last(), r.p90.last(), 1e-6); assertEquals(3400.0, r.paid.last(), 1e-9)
        assertEquals(0.0, r.goalChance!!, 0.0); assertEquals(100.0, r.lasts, 0.0)
        val need = FuturePlan.neededMonthly(pool, FuturePlan.Input(1000.0, 0.0, 2, goal = 4000.0))!!
        assertEquals((4000 - 1000 * q) / ((q - 1) / 0.01), need, 1.5)
        assertEquals(0.0, FuturePlan.neededMonthly(pool, FuturePlan.Input(5000.0, 0.0, 2, goal = 4000.0))!!, 0.0)
        val out = FuturePlan.run(pool, FuturePlan.Input(1000.0, 0.0, 3, withdrawFrom = 1, withdraw = 200.0), runs = 50)!!
        assertEquals(0.0, out.lasts, 0.0); assertEquals(0.0, out.p90.last(), 0.0)
        assertNull(FuturePlan.run(pool, FuturePlan.Input(1.0, 1.0, 0))); assertNull(FuturePlan.run(DoubleArray(3), FuturePlan.Input(1.0, 1.0, 5)))
    }

    @Test fun futurePlanPoolAndInflation() {
        val b = FuturePlan.blocks(DoubleArray(200) { 0.001 })
        assertEquals(180, b.size); assertEquals(1.001.pow(21) - 1, b[0], 1e-12)
        assertEquals(0, FuturePlan.blocks(DoubleArray(100)).size)
        assertEquals(1 / 1.12, (1 + FuturePlan.adjust(doubleArrayOf(0.0), 0.0, 12.0)[0]).pow(12), 1e-9)
        val a = FuturePlan.assumed(6.0, 15.0)
        assertEquals(0.005, a.average(), 0.002)
        val r = FuturePlan.run(a, FuturePlan.Input(1000.0, 50.0, 20))!!
        assertTrue(r.p10.last() < r.p50.last() && r.p50.last() < r.p90.last())
    }

    // ---- replay ----
    @Test fun replayShowsTheDepotOfThatDay() {
        val a = history("2024-01-01", "2024-03-29") { 10.0 }.copy(splits = listOf("2024-02-15" to 2.0))
        val b = history("2024-01-01", "2024-03-29") { 20.0 + it * 0.1 }
        val tx = listOf(Transaction("1", "2024-01-02", "A", Transaction.BUY, 5.0, 20.0), Transaction("2", "2024-02-01", "B", Transaction.BUY, 10.0, 22.3),
            Transaction("3", "2024-03-01", "A", Transaction.SELL, 10.0, 10.0))
        val film = DepotReplay.film(tx, mapOf("A" to a, "B" to b), FxHistory(emptyMap(), FxRates(emptyMap())), "EUR", "2024-03-29")!!
        val first = film.frame(0)
        assertEquals("2024-01-02", first.date); assertEquals(listOf("1"), first.booked.map { it.id })
        // five shares then, ten after the split, always 100 worth
        assertEquals(5.0, first.holdings.single().shares, 1e-9); assertEquals(100.0, first.holdings.single().value, 1e-9)
        for (i in 0 until film.size) film.frame(i).let { f -> assertEquals(f.date, f.value, f.holdings.sumOf { it.value }, 1e-6) }
        val last = film.frame(film.size - 1)
        assertEquals(listOf("B"), last.holdings.map { it.symbol }); assertTrue(last.total > 0)
        assertEquals(3, film.events.size); assertEquals("2024-02-01", film.series.dates[film.events[1]])
        // a purchase is no gain
        assertEquals(0.0, film.frame(film.events[1]).change!!, 1e-6)
    }

    @Test fun perfKeepsAWeek() {
        var t = ""
        for (d in 1..9) repeat(2) { t = Perf.addRun(t, "2024-01-0$d", 500) }
        assertEquals(7, Perf.decode(t).size); assertEquals(Perf.Day("2024-01-09", 2, 1000), Perf.decode(t).last())
        var s = ""; repeat(30) { s = Perf.addStart(s, it) }
        assertEquals(Perf.KEEP, Perf.starts(s).size); assertEquals(20, Perf.median(Perf.starts(s)))
        assertEquals(3, Perf.rows(listOf(700), 120, Perf.decode(t)).size); assertTrue(Perf.decode("x;1,2").isEmpty())
    }
}
