package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Savings-plan auto bookings ([SavingsPlans.run]): catch-up, idempotency and the safe deferrals. */
class SavingsRunTest {
    private val fx = FxRates(mapOf("USD" to 1.10))
    private val plan = SavingsPlan("p1", "VWCE.DE", 101.0, fee = 1.0, day = 5, start = "2026-09-01")

    /** Daily closes from 2026-08-20 on, weekdays only, a constant price per month. */
    private fun history(currency: String = "EUR"): DailyHistory {
        val dates = ArrayList<String>(); val closes = ArrayList<Double>()
        var d = LocalDate.parse("2026-08-20")
        while (d.isBefore(LocalDate.parse("2026-12-31"))) {
            if (d.dayOfWeek.value <= 5) { dates += d.toString(); closes += 100.0 + (d.monthValue - 9) * 10 }
            d = d.plusDays(1)
        }
        return DailyHistory(dates, closes, currency)
    }

    private fun run(
        plans: List<SavingsPlan> = listOf(plan), tx: List<Transaction> = emptyList(), pos: List<Position> = emptyList(),
        today: String = "2026-12-10", h: DailyHistory? = history(),
    ) = SavingsPlans.run(plans, tx, pos, fx, LocalDate.parse(today), plans.associate { it.id to h })

    @Test fun catchesUpMissedMonthsAtTheirCloses() {
        val r = run()
        assertEquals(4, r.booked)
        assertEquals(listOf("2026-09-05", "2026-10-05", "2026-11-05", "2026-12-05"), r.transactions.map { it.date })
        // 2026-09-05 is a Saturday: the Friday close (100) is used
        assertEquals(1.0, r.transactions[0].shares, 1e-9)
        assertEquals(100.0, r.transactions[0].price, 1e-9)
        assertEquals(130.0, r.transactions[3].price, 1e-9)
        val p = r.positions.single()
        assertEquals(100.0 / 100 + 100.0 / 110 + 100.0 / 120 + 100.0 / 130, p.shares, 1e-9)
        assertEquals("2026-12-05", r.plans.single().lastBooked)
        assertTrue(r.waiting.isEmpty())
        assertFalse(r.retry)
    }

    @Test fun secondRoundAndStaleCursorDoNotBookAgain() {
        val first = run()
        val again = run(first.plans, first.transactions, first.positions)
        assertEquals(0, again.booked)
        assertEquals(first.transactions, again.transactions)
        // a cursor restored from an older backup only moves forward, no extra shares
        val stale = run(listOf(plan), first.transactions, first.positions)
        assertEquals(0, stale.booked)
        assertEquals(first.positions, stale.positions)
        assertEquals("2026-12-05", stale.plans.single().lastBooked)
    }

    @Test fun currentDayWaitsForTheFinalClose() {
        val r = run(today = "2026-12-05")
        assertEquals(3, r.booked)
        assertEquals("2026-11-05", r.plans.single().lastBooked)
        assertTrue(r.waiting.isEmpty())
        assertFalse(r.retry)
    }

    @Test fun missingHistoryAsksForARetry() {
        val r = run(h = null)
        assertEquals(0, r.booked)
        assertTrue(r.retry)
        assertTrue("p1" in r.waiting)
        assertEquals(listOf(plan), r.plans)
    }

    @Test fun otherQuoteCurrencyOrForeignHoldingIsDeferredWithReason() {
        val usd = run(h = history("USD"))
        assertEquals(0, usd.booked)
        assertTrue(usd.waiting.getValue("p1").contains("USD"))
        assertFalse(usd.retry)
        val held = listOf(Position("VWCE.DE", 2.0, 90.0, "USD"))
        val foreign = run(pos = held)
        assertEquals(0, foreign.booked)
        assertEquals(held, foreign.positions)
        assertTrue(foreign.waiting.getValue("p1").contains("USD"))
        val short = run(pos = listOf(Position("VWCE.DE", -1.0, 90.0, "EUR")))
        assertEquals(0, short.booked)
        assertTrue(short.waiting.getValue("p1").contains("Leerverkauf"))
    }

    @Test fun noCloseBeforeTheDueDateStopsThatPlanOnly() {
        val late = DailyHistory(listOf("2026-10-01"), listOf(100.0), "EUR")
        val other = plan.copy(id = "p2", ticker = "SAP.DE")
        val r = SavingsPlans.run(listOf(plan, other), emptyList(), emptyList(), fx, LocalDate.parse("2026-10-10"),
            mapOf("p1" to late, "p2" to history()))
        assertTrue(r.waiting.getValue("p1").startsWith("Kein Schlusskurs"))
        assertEquals(listOf("SAP.DE", "SAP.DE"), r.transactions.map { it.ticker })
        assertEquals("", r.plans.first { it.id == "p1" }.lastBooked)
    }

    @Test fun feeAboveAmountAndInactivePlansBookNothing() {
        val r = run(listOf(plan.copy(fee = 200.0)))
        assertEquals(0, r.booked)
        assertTrue(r.waiting.getValue("p1").contains("Gebühr"))
        assertEquals(0, run(listOf(plan.copy(active = false))).booked)
        assertTrue(SavingsPlans.due(listOf(plan.copy(amount = 0.0)), LocalDate.parse("2026-12-10")).isEmpty())
    }

    @Test fun pausedMonthsAreNotCaughtUp() {
        val r = run(listOf(plan.copy(pause = "Okt")))
        assertEquals(listOf("2026-09-05", "2026-11-05", "2026-12-05"), r.transactions.map { it.date })
    }

    @Test fun keepsTheBrokerOfEarlierBuys() {
        val old = Transaction("t0", "2026-08-20", "VWCE.DE", Transaction.BUY, 1.0, 95.0, 0.0, "EUR", broker = "Flatex")
        val r = run(tx = listOf(old), pos = listOf(Position("VWCE.DE", 1.0, 95.0, "EUR")))
        assertTrue(r.transactions.drop(1).all { it.broker == "Flatex" })
    }

    @Test fun waitingReasonsRoundTrip() {
        val m = mapOf("p1" to "Kurs in USD, Sparplan in EUR", "p2" to "Kein Schlusskurs für 05.12.2026")
        assertEquals(m, SavingsPlans.decodeWaiting(SavingsPlans.encodeWaiting(m)))
        assertEquals(emptyMap(), SavingsPlans.decodeWaiting("kaputt"))
        assertEquals(emptyMap(), SavingsPlans.decodeWaiting(null))
    }
}
