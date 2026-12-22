package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlannerTest {
    @Test fun addOnLowersTheAverage() {
        val r = assertNotNull(Planner.addOn(10.0, 100.0, 80.0, 800.0))
        assertEquals(10.0, r.shares, 1e-9)
        assertEquals(20.0, r.newShares, 1e-9)
        assertEquals(90.0, r.newAvg, 1e-9)
        assertEquals(-10.0, r.avgChange, 1e-9)
        assertNull(Planner.addOn(10.0, 100.0, 0.0, 800.0))
        assertNull(Planner.addOn(10.0, 100.0, 80.0, -5.0))
        // a new position: average = price
        assertEquals(80.0, assertNotNull(Planner.addOn(0.0, 0.0, 80.0, 400.0)).newAvg, 1e-9)
    }

    @Test fun targetAverageNeedsAPriceBelowIt() {
        val r = assertNotNull(Planner.toTargetAvg(10.0, 100.0, 80.0, 90.0))
        assertEquals(10.0, r.shares, 1e-9)
        assertEquals(800.0, r.amount, 1e-9)
        // buying at 80 cannot lift the average to 110
        assertNull(Planner.toTargetAvg(10.0, 100.0, 80.0, 110.0))
        assertNull(Planner.toTargetAvg(10.0, 100.0, 80.0, 80.0))
        assertNull(Planner.toTargetAvg(0.0, 100.0, 80.0, 90.0))
    }

    private val h = listOf(Planner.Holding("A", 600.0, 10.0), Planner.Holding("B", 300.0, 5.0), Planner.Holding("C", 100.0, 1.0))

    @Test fun rebalanceToTargets() {
        val p = Planner.rebalance(h, mapOf("A" to 50.0, "B" to 30.0, "C" to 20.0))
        assertEquals(1000.0, p.base, 1e-9)
        assertEquals(-100.0, p.lines[0].trade, 1e-9)
        assertEquals(-10.0, p.lines[0].shares, 1e-9)
        assertEquals(0.0, p.lines[1].trade, 1e-9)
        assertEquals(100.0, p.lines[2].trade, 1e-9)
        assertEquals(10.0, p.lines[0].drift, 1e-9)
        assertEquals(0.0, p.invest, 1e-9)
        assertEquals(100.0, p.targetSum, 1e-9)
    }

    @Test fun newMoneyBuyOnly() {
        val t = mapOf("A" to 50.0, "B" to 30.0, "C" to 20.0)
        val p = Planner.rebalance(h, t, money = 100.0, buyOnly = true)
        // base 1100: A needs 550 (has 600) -> no sale; B 330 (+30); C 220 (+120); 150 needed, 100 available
        assertEquals(0.0, p.lines[0].trade, 1e-9)
        assertEquals(20.0, p.lines[1].trade, 1e-9)
        assertEquals(80.0, p.lines[2].trade, 1e-9)
        assertEquals(100.0, p.invest, 1e-9)
        assertEquals(0.0, p.left, 1e-9)
        // targets add up to less than 100 %: part of the new money stays over
        val rich = Planner.rebalance(h, mapOf("A" to 40.0, "B" to 30.0, "C" to 10.0), money = 1000.0, buyOnly = true)
        assertEquals(400.0, rich.left, 1e-9)
        assertEquals(600.0, rich.invest, 1e-9)
    }

    @Test fun holdingsWithoutTargetAndEmptyInputAreIgnored() {
        val p = Planner.rebalance(h, mapOf("A" to 100.0))
        assertEquals(1, p.lines.size)
        assertEquals(600.0, p.base, 1e-9)
        assertEquals(0.0, p.lines[0].trade, 1e-9)
        assertTrue(Planner.rebalance(emptyList(), mapOf("A" to 1.0)).lines.isEmpty())
        assertTrue(Planner.rebalance(h, emptyMap()).lines.isEmpty())
    }

    @Test fun csvUsesGermanNumbers() {
        val csv = Planner.planCsv(Planner.rebalance(h, mapOf("A" to 50.0, "B" to 30.0, "C" to 20.0)), "EUR")
        assertTrue(csv.startsWith("\uFEFFWert;Aktuell EUR"))
        assertTrue(csv.contains("A;600,00;60,0;50,0;10,0;-100,00;-10,0000"))
    }

    @Test fun targetsRoundTripAndDropBadValues() {
        val m = mapOf("SAP.DE" to 25.0, "VWCE.DE" to 75.0)
        assertEquals(m, Planner.decodeTargets(Planner.encodeTargets(m)))
        assertEquals(mapOf("A" to 10.0), Planner.decodeTargets("""{"a":10,"b":0,"c":-3,"d":"x","e":150}"""))
        assertTrue(Planner.decodeTargets("kaputt").isEmpty())
        assertTrue(Planner.decodeTargets(null).isEmpty())
    }
}
