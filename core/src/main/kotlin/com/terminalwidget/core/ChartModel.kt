package com.terminalwidget.core

enum class ChartType(val label: String) {
    LINE("Linie"), CANDLE("Kerzen"), HA("Heikin-Ashi");

    /** K key on the desktop: Linie -> Kerzen -> Heikin-Ashi -> Linie (Get-NextChartType). */
    fun next(): ChartType = when (this) { LINE -> CANDLE; CANDLE -> HA; HA -> LINE }
}

/** What the chart shows, as in the desktop chart options. */
data class ChartOptions(
    val type: ChartType = ChartType.LINE,
    val showVolume: Boolean = true,
    val showRsi: Boolean = true,
    val showSma: Boolean = true,
    val showVwap: Boolean = true,
    val showBollinger: Boolean = false,
    val showExtended: Boolean = true,
    val showPrevClose: Boolean = true,
    val smaFast: Int = 20,
    val smaSlow: Int = 50,
    val rsiPeriod: Int = 14,
    val rsiOverbought: Double = 70.0,
    val rsiOversold: Double = 30.0,
)

/** Everything the chart draws, aligned to [bars] (NaN = no value). */
data class ChartModel(
    val bars: List<Bar>,
    val candles: List<Bar>,
    val smaFast: DoubleArray,
    val smaSlow: DoubleArray,
    val vwap: DoubleArray,
    val bbUpper: DoubleArray,
    val bbLower: DoubleArray,
    val rsi: DoubleArray,
    /** previous session close (1T/5T), null otherwise */
    val prevClose: Double?,
    /** price the line colour compares against: previous close for 1T, else the first bar */
    val basePrice: Double,
) {
    val isPositive: Boolean get() = bars.isNotEmpty() && bars.last().close >= basePrice

    /** Bars [from, to) with their indicator values, for zooming into the chart. */
    fun slice(from: Int, to: Int): ChartModel {
        val a = from.coerceIn(0, bars.size)
        val b = to.coerceIn(a, bars.size)
        if (a == 0 && b == bars.size) return this
        fun DoubleArray.cut() = if (size >= b) copyOfRange(a, b) else DoubleArray(b - a) { Double.NaN }
        return copy(
            bars = bars.subList(a, b), candles = if (candles.size >= b) candles.subList(a, b) else candles,
            smaFast = smaFast.cut(), smaSlow = smaSlow.cut(), vwap = vwap.cut(), bbUpper = bbUpper.cut(), bbLower = bbLower.cut(), rsi = rsi.cut(),
        )
    }
}

object Charts {
    /**
     * First index of the shown window inside the warm-up series: the last N exchange
     * days for 1T/5T, otherwise the last [Timeframe.days] calendar days.
     */
    fun windowStart(s: ChartSeries, tf: Timeframe): Int {
        val bars = s.bars
        if (bars.size < 2) return 0
        if (tf.tradingDays > 0) {
            val day = { b: Bar -> s.tp?.day(b.time) ?: Math.floorDiv(b.time + s.gmtOffset, 86_400L) }
            val days = bars.map(day).distinct()
            val firstDay = days[maxOf(0, days.size - tf.tradingDays)]
            return bars.indexOfFirst { day(it) >= firstDay }.coerceAtMost(bars.size - 2).coerceAtLeast(0)
        }
        val cut = bars.last().time - tf.days * 86_400L
        return bars.indexOfFirst { it.time >= cut }.coerceIn(0, bars.size - 2)
    }

    fun heikinAshi(bars: List<Bar>): List<Bar> {
        val out = ArrayList<Bar>(bars.size)
        var po = Double.NaN
        var pc = Double.NaN
        for (b in bars) {
            val o = if (b.open > 0) b.open else b.close
            val hc = (o + b.high + b.low + b.close) / 4
            val ho = if (po.isNaN()) (o + b.close) / 2 else (po + pc) / 2
            out.add(b.copy(open = ho, close = hc, high = maxOf(b.high, ho, hc), low = minOf(b.low, ho, hc)))
            po = ho; pc = hc
        }
        return out
    }

    /** VWAP per session; extended-hours bars don't count (Compute-Vwap). */
    fun vwap(bars: List<Bar>, day: (Bar) -> Long): DoubleArray {
        val out = DoubleArray(bars.size) { Double.NaN }
        var pv = 0.0
        var vol = 0.0
        var cur = Long.MIN_VALUE
        bars.forEachIndexed { i, b ->
            val d = day(b)
            if (d != cur) { cur = d; pv = 0.0; vol = 0.0 }
            if (b.volume > 0 && !b.ext) {
                pv += (b.high + b.low + b.close) / 3 * b.volume
                vol += b.volume
            }
            if (vol > 0) out[i] = pv / vol
        }
        return out
    }

    /** Bollinger bands (period, k standard deviations). */
    fun bollinger(closes: List<Double>, period: Int = 20, k: Double = 2.0): Pair<DoubleArray, DoubleArray> {
        val n = closes.size
        val up = DoubleArray(n) { Double.NaN }
        val lo = DoubleArray(n) { Double.NaN }
        for (i in period - 1 until n) {
            val w = closes.subList(i - period + 1, i + 1)
            val m = w.average()
            val sd = kotlin.math.sqrt(w.sumOf { (it - m) * (it - m) } / period)
            up[i] = m + k * sd; lo[i] = m - k * sd
        }
        return up to lo
    }

    /**
     * Builds the shown window with indicators computed over the full warm-up series,
     * so SMA / RSI / Bollinger are filled from the first shown bar on.
     */
    fun build(s: ChartSeries, tf: Timeframe, o: ChartOptions): ChartModel {
        val all = if (o.showExtended) s.bars else s.bars.filterNot { it.ext }
        val src = s.copy(bars = all)
        val start = windowStart(src, tf)
        val closes = all.map { it.close }
        val day = { b: Bar -> s.tp?.day(b.time) ?: Math.floorDiv(b.time + s.gmtOffset, 86_400L) }
        val smaF = Indicators.sma(closes, o.smaFast)
        val smaS = Indicators.sma(closes, o.smaSlow)
        val rsi = Indicators.rsi(closes, o.rsiPeriod)
        val (bbU, bbL) = bollinger(closes)
        val vw = vwap(all, day)
        val shown = all.drop(start)
        fun DoubleArray.win() = copyOfRange(start, size)
        val prev = if (tf.tradingDays > 0) {
            // the session close before the first shown day
            val firstDay = shown.firstOrNull()?.let(day)
            all.subList(0, start).lastOrNull { !it.ext && firstDay != null && day(it) < firstDay }?.close
                ?: if (tf == Timeframe.D1) Yahoo.sessionPrevClose(src) ?: s.prevClose else null
        } else null
        val base = if (tf == Timeframe.D1 && prev != null && prev > 0) prev else shown.firstOrNull()?.close ?: 0.0
        return ChartModel(
            bars = shown,
            candles = if (o.type == ChartType.HA) heikinAshi(all).drop(start) else shown,
            smaFast = smaF.win(), smaSlow = smaS.win(), vwap = vw.win(),
            bbUpper = bbU.win(), bbLower = bbL.win(), rsi = rsi.win(),
            prevClose = prev?.takeIf { o.showPrevClose },
            basePrice = base,
        )
    }
}
