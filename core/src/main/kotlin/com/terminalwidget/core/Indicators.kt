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

    /** MACD line (EMA fast - EMA slow), signal (EMA of the MACD line) and histogram (Compute-Macd). */
    data class Macd(val macd: DoubleArray, val signal: DoubleArray, val hist: DoubleArray)

    fun macd(prices: List<Double>, fast: Int = 12, slow: Int = 26, signal: Int = 9): Macd {
        val n = prices.size
        val ef = ema(prices, fast)
        val es = ema(prices, slow)
        val line = DoubleArray(n) { ef[it] - es[it] }
        val sig = DoubleArray(n) { Double.NaN }
        val hist = DoubleArray(n) { Double.NaN }
        val first = line.indexOfFirst { !it.isNaN() }
        if (first >= 0 && n - first >= signal) {
            val se = ema(line.copyOfRange(first, n).toList(), signal)
            for (i in se.indices) {
                sig[first + i] = se[i]
                if (!se[i].isNaN()) hist[first + i] = line[first + i] - se[i]
            }
        }
        return Macd(line, sig, hist)
    }

    fun lastValid(a: DoubleArray): Double? = a.lastOrNull { !it.isNaN() }

    /** Where the fast average sits against the slow one and when they crossed last (Get-SmaCrossInfo). */
    data class Cross(val spread: Double, val goldenDays: Int?, val deathDays: Int?, val above: Boolean)

    /** Daily closes -> SMA[fast] vs SMA[slow]; days since the last cross within [lookback] bars (0 = on the last bar). */
    fun smaCross(closes: List<Double>, fast: Int = 50, slow: Int = 200, lookback: Int = 20): Cross? {
        val n = closes.size
        if (fast < 2 || slow <= fast || n < slow + 1) return null
        val cs = DoubleArray(n + 1)
        for (i in 0 until n) cs[i + 1] = cs[i] + closes[i]
        fun diff(i: Int) = (cs[i + 1] - cs[i + 1 - fast]) / fast - (cs[i + 1] - cs[i + 1 - slow]) / slow
        val slowLast = (cs[n] - cs[n - slow]) / slow
        if (slowLast <= 0) return null
        val fastLast = (cs[n] - cs[n - fast]) / fast
        var golden: Int? = null
        var death: Int? = null
        for (d in 0..lookback) {
            val i = n - 1 - d
            if (i < slow) break
            val now = diff(i)
            val prev = diff(i - 1)
            if (golden == null && prev <= 0 && now > 0) golden = d
            if (death == null && prev >= 0 && now < 0) death = d
        }
        return Cross((fastLast / slowLast - 1) * 100, golden, death, fastLast > slowLast)
    }
}
