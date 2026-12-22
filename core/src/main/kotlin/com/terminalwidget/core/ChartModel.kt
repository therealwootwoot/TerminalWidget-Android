package com.terminalwidget.core

enum class ChartType(val label: String) {
    LINE(tr("Linie")), CANDLE(tr("Kerzen")), HA("Heikin-Ashi");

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
    /** logarithmic price axis (desktop v4.8) */
    val logScale: Boolean = false,
    /** ex-dividend markers and the next earnings date in the chart */
    val showEvents: Boolean = true,
    /** MACD 12/26/9 pane below the price (desktop v4.9) */
    val showMacd: Boolean = false,
    /** horizontal lines, trend lines, zones and Fibonacci from drawings.json */
    val showDrawings: Boolean = true,
    /** own buys and sells as triangles (desktop "Eigene Käufe / Verkäufe anzeigen") */
    val showTrades: Boolean = true,
    val showEma: Boolean = false,
)

/** A comparison ticker's closes aligned to the chart bars (NaN = no value yet). */
data class CompareLine(val symbol: String, val closes: DoubleArray)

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
    val compare: List<CompareLine> = emptyList(),
    /** ex-dividend events (epoch seconds, amount) of the whole series */
    val dividends: List<Pair<Long, Double>> = emptyList(),
    val macd: DoubleArray = DoubleArray(0),
    val macdSignal: DoubleArray = DoubleArray(0),
    val macdHist: DoubleArray = DoubleArray(0),
    val ema20: DoubleArray = DoubleArray(0),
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
            ema20 = ema20.cut(),
            macd = macd.cut(), macdSignal = macdSignal.cut(), macdHist = macdHist.cut(),
            compare = compare.map { it.copy(closes = it.closes.cut()) },
        )
    }

    /**
     * Comparison lines rebased to the first shown bar where both have data, in price space
     * ("Kursentwicklung in % ab Chartbeginn"): symbol, values, percent change.
     */
    fun rebasedCompare(): List<Triple<String, DoubleArray, DoubleArray>> = compare.mapNotNull { c ->
        val n = minOf(bars.size, c.closes.size)
        val b = (0 until n).firstOrNull { !c.closes[it].isNaN() && c.closes[it] > 0 && bars[it].close > 0 } ?: return@mapNotNull null
        val bc = c.closes[b]
        val bp = bars[b].close
        val vals = DoubleArray(bars.size) { Double.NaN }
        val pct = DoubleArray(bars.size) { Double.NaN }
        for (i in b until n) {
            val v = c.closes[i]
            if (v.isNaN() || v <= 0) continue
            vals[i] = bp * v / bc
            pct[i] = (v / bc - 1) * 100
        }
        Triple(c.symbol, vals, pct)
    }

    /** Bar index of each dividend event among the shown bars (nearest bar, at most 1.5 bar spacings away). */
    fun dividendBars(): List<Pair<Int, Double>> {
        if (bars.size < 2 || dividends.isEmpty()) return emptyList()
        val gap = maxOf(3600L, ((bars.last().time - bars.first().time) / (bars.size - 1).toDouble() * 1.5).toLong())
        return dividends.mapNotNull { (t, a) ->
            var best = -1
            var bd = Long.MAX_VALUE
            for (i in bars.indices) { val d = kotlin.math.abs(bars[i].time - t); if (d < bd) { bd = d; best = i } }
            if (best < 0 || bd > gap) null else best to a
        }
    }
}

object Charts {
    /** v5.0: up to 3 comparison tickers; adding one that is already in the list removes it (Set-CompareList). */
    fun toggleCompare(current: List<String>, symbol: String, max: Int = 3): List<String> {
        val s = Yahoo.cleanSymbol(symbol)
        if (s.isEmpty()) return emptyList()
        if (s in current) return current - s
        if (current.size >= max) return current
        return current + s
    }

    /** 0..1 position of [v] between [lo] and [hi], linear or logarithmic (Get-PriceFrac). */
    fun frac(v: Double, lo: Double, hi: Double, log: Boolean): Double {
        if (hi == lo) return 0.5
        if (!log || lo <= 0 || hi <= 0) return (v - lo) / (hi - lo)
        if (v <= 0) return -0.05
        return (kotlin.math.ln(v) - kotlin.math.ln(lo)) / (kotlin.math.ln(hi) - kotlin.math.ln(lo))
    }

    /** Inverse of [frac] (Get-PriceFromFrac). */
    fun fromFrac(f: Double, lo: Double, hi: Double, log: Boolean): Double =
        if (!log || lo <= 0 || hi <= 0) lo + f * (hi - lo) else kotlin.math.exp(kotlin.math.ln(lo) + f * (kotlin.math.ln(hi) - kotlin.math.ln(lo)))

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
    /**
     * Aligns another series' closes to [bars] (Build-CompareSeries): last known close at or
     * before each bar; daily and weekly charts are matched by calendar day.
     */
    fun alignCompare(bars: List<Bar>, other: ChartSeries, byDay: Boolean, offsetMain: Int): DoubleArray {
        val out = DoubleArray(bars.size) { Double.NaN }
        val ob = other.bars.filterNot { it.ext }
        if (ob.isEmpty()) return out
        if (byDay) {
            val map = HashMap<Long, Double>()
            ob.forEach { map[Math.floorDiv(it.time + other.gmtOffset, 86_400L)] = it.close }
            val days = map.keys.sorted()
            var last = Double.NaN
            var j = 0
            for (i in bars.indices) {
                val d = Math.floorDiv(bars[i].time + offsetMain, 86_400L)
                while (j < days.size && days[j] <= d) { last = map.getValue(days[j]); j++ }
                out[i] = last
            }
        } else {
            var j = 0
            var last = Double.NaN
            for (i in bars.indices) {
                while (j < ob.size && ob[j].time <= bars[i].time) { last = ob[j].close; j++ }
                out[i] = last
            }
        }
        return out
    }

    fun build(s: ChartSeries, tf: Timeframe, o: ChartOptions, compare: List<ChartSeries> = emptyList()): ChartModel {
        val all = if (o.showExtended) s.bars else s.bars.filterNot { it.ext }
        val src = s.copy(bars = all)
        val start = windowStart(src, tf)
        val closes = all.map { it.close }
        val day = { b: Bar -> s.tp?.day(b.time) ?: Math.floorDiv(b.time + s.gmtOffset, 86_400L) }
        val smaF = Indicators.sma(closes, o.smaFast)
        val smaS = Indicators.sma(closes, o.smaSlow)
        val rsi = Indicators.rsi(closes, o.rsiPeriod)
        val (bbU, bbL) = bollinger(closes)
        val md = Indicators.macd(closes)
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
            compare = compare.map { c -> CompareLine(c.symbol, alignCompare(shown, c, !tf.intraday, s.gmtOffset)) },
            dividends = if (o.showEvents) s.dividends else emptyList(),
            ema20 = Indicators.ema(shown.map { it.close }, 20),
            macd = md.macd.win(), macdSignal = md.signal.win(), macdHist = md.hist.win(),
        )
    }
}
