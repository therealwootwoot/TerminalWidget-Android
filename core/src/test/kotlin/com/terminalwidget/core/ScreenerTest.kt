package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenerTest {
    private fun q(s: String, price: Double, prev: Double = price, rsi: Double? = null, hi: Double? = null, lo: Double? = null, rv: Double? = null) =
        Quote(s, s, "USD", price, prev, high52 = hi, low52 = lo, rsi = rsi, relVol = rv)

    private val quotes = mapOf(
        "A" to q("A", 100.0, rsi = 25.0, hi = 150.0, lo = 98.0),
        "B" to q("B", 148.0, 140.0, rsi = 75.0, hi = 150.0, lo = 80.0, rv = 2.5),
        "C" to q("C", 90.0, 100.0, rsi = 50.0),
    )
    private val order = listOf("A", "B", "C", "D")

    @Test fun filters() {
        assertEquals(listOf("A"), Screener.filter("oversold", order, quotes))
        assertEquals(listOf("B"), Screener.filter("overbought", order, quotes))
        assertEquals(listOf("B"), Screener.filter("high52", order, quotes))
        assertEquals(listOf("A"), Screener.filter("low52", order, quotes))
        assertEquals(listOf("B"), Screener.filter("up3", order, quotes))
        assertEquals(listOf("C"), Screener.filter("down3", order, quotes))
        assertEquals(listOf("B"), Screener.filter("vol", order, quotes))
    }

    @Test fun emptyKeyKeepsAll() = assertEquals(order, Screener.filter("", order, quotes))
}
