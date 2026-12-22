package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrendWordsTest {
    private fun reading(ema: Double, momentum: Double, rsi: Double?, vararg signs: Int) =
        TechnicalReading(0, ema, momentum, rsi, 1.0, null, signs.withIndex().associate { "s${it.index}" to it.value })

    @Test fun saysWhereItGoes() {
        assertEquals("Zuletzt klar aufwärts", TrendWords.headline(reading(100.0, 3.0, 60.0, 1, 1, 1)))
        assertEquals("Zuletzt eher aufwärts", TrendWords.headline(reading(100.0, 3.0, 40.0, 1, 1, -1)))
        assertEquals("Zuletzt ohne klare Richtung", TrendWords.headline(reading(100.0, 3.0, 50.0, 1, -1, 0)))
        assertEquals("Zuletzt eher abwärts", TrendWords.headline(reading(100.0, -3.0, 50.0, -1, -1, 0)))
        assertEquals("Zuletzt klar abwärts", TrendWords.headline(reading(100.0, -3.0, null, -1, -1)))
    }

    @Test fun explainsItWithTheNumbers() {
        val text = TrendWords.reason(reading(100.0, -3.21, 41.6, -1, -1, -1), 95.0)
        assertTrue("unter seinem Durchschnitt" in text && "3,2 % gefallen" in text && "RSI 42" in text, text)
    }

    @Test fun gaugeStaysInItsRange() {
        assertEquals(1.0, TrendWords.position(reading(1.0, 1.0, null, 1, 1)))
        assertEquals(-1.0, TrendWords.position(reading(1.0, 1.0, 20.0, -1, -1, -1)))
        assertEquals(0.0, TrendWords.position(reading(1.0, 1.0, null)))
    }
}
