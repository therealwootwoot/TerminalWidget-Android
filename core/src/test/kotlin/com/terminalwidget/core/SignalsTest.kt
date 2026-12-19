package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SignalsTest {
    private fun q(price: Double = 100.0, rsi: Double? = null, hi: Double? = null, lo: Double? = null, sma: Double? = null) =
        Quote("X", "X", "USD", price, price, high52 = hi, low52 = lo, rsi = rsi, sma = sma)

    private fun titles(i: Signals.Input) = Signals.hints(i).map { it.title }

    @Test fun rsiExtremes() {
        assertEquals(listOf("Überverkauft"), titles(Signals.Input(q(rsi = 25.0))))
        assertEquals(listOf("Überkauft"), titles(Signals.Input(q(rsi = 80.0))))
        assertEquals(emptyList(), titles(Signals.Input(q(rsi = 50.0))))
    }

    @Test fun ownDataRules() {
        val t = titles(Signals.Input(q(), targetPct = -1.0, gainPct = 60.0, weightPct = 30.0, earningsDays = 3))
        assertTrue("Eigenes Ziel erreicht" in t && "Großer Buchgewinn" in t && "Hoher Depotanteil" in t && "Zahlen in 3 Tagen" in t)
        assertTrue("Großer Buchverlust" in titles(Signals.Input(q(), gainPct = -25.0)))
    }

    @Test fun rangeHints() {
        val t = titles(Signals.Input(q(price = 99.0, hi = 100.0, lo = 97.0, sma = 90.0)))
        assertTrue("Nahe 52-Wochen-Hoch" in t && "Nahe 52-Wochen-Tief" in t && "Weit über dem Schnitt" in t)
    }

    @Test fun disclaimerNamesNoAdvice() = assertTrue(Signals.DISCLAIMER.contains("keine Anlageberatung"))
}
