package com.terminalwidget.core

/** Same formulas as Compute-Sma / Compute-Rsi / Compute-Ema in core\04-Analysis.ps1 (NaN where undefined). */
object Indicators {
    fun sma(prices: List<Double>, period: Int): DoubleArray {
        val n = prices.size
        val out = DoubleArray(n) { Double.NaN }
        if (n < period || period < 1) return out
        var sum = 0.0
        for (i in 0 until n) {
            sum += prices[i]
            if (i >= period) sum -= prices[i - period]
            if (i >= period - 1) out[i] = sum / period
        }
        return out
    }

    /** Wilder RSI. */
    fun rsi(prices: List<Double>, period: Int = 14): DoubleArray {
        val n = prices.size
        val out = DoubleArray(n) { Double.NaN }
        if (n < period + 1 || period < 2) return out
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val d = prices[i] - prices[i - 1]
            if (d >= 0) gain += d else loss -= d
        }
        var avgG = gain / period
        var avgL = loss / period
        fun value() = if (avgL == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgG / avgL)
        out[period] = value()
        for (i in period + 1 until n) {
            val d = prices[i] - prices[i - 1]
            avgG = (avgG * (period - 1) + (if (d > 0) d else 0.0)) / period
            avgL = (avgL * (period - 1) + (if (d < 0) -d else 0.0)) / period
            out[i] = value()
        }
        return out
    }

    fun ema(prices: List<Double>, period: Int): DoubleArray {
        val n = prices.size
        val out = DoubleArray(n) { Double.NaN }
        if (period < 1 || n < period) return out
        out[period - 1] = prices.take(period).sum() / period
        val k = 2.0 / (period + 1)
        for (i in period until n) out[i] = prices[i] * k + out[i - 1] * (1 - k)
        return out
    }

    fun lastValid(a: DoubleArray): Double? = a.lastOrNull { !it.isNaN() }
}
