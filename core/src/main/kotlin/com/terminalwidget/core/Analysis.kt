package com.terminalwidget.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Daily closes of one symbol (dates "yyyy-MM-dd", exchange-local), split events, dividends. */
data class DailyHistory(
    val dates: List<String>,
    val closes: List<Double>,
    val currency: String,
    val splits: List<Pair<String, Double>> = emptyList(),
    val dividends: List<Pair<String, Double>> = emptyList(),
) {
    /** last value on or before [date], else the first one (Get-HistoryValueOnDate) */
    fun valueOn(date: String): Double = History.valueOn(dates, closes, date)
}

/** FX history: units of a currency per 1 EUR, by date. */
data class FxHistory(val rates: Map<String, DailyHistory>, val fallback: FxRates) {
    /** EUR -> currency rate valid on a date; today's rate when there is no history. */
    fun rate(currency: String, date: String): Pair<Double, Boolean> {
        val c = currency.uppercase()
        if (c == "EUR") return 1.0 to false
        val h = rates[c]
        if (h != null && h.dates.isNotEmpty()) return h.valueOn(date) to false
        return (fallback.rate(c) ?: 1.0) to true
    }

    fun convert(amount: Double, from: String, to: String, date: String): Double =
        amount / rate(from, date).first * rate(to, date).first
}

data class ValueSeries(
    val dates: List<String>,
    val value: DoubleArray,
    val invested: DoubleArray,
    val dividends: DoubleArray,
    val bench: DoubleArray?,
    val missing: List<String>,
    val approx: Boolean,
)

data class Drawdown(val current: Double, val peakDate: String, val max: Double, val maxDate: String)

data class MonthReturn(val key: String, val year: Int, val month: Int, val pct: Double)

data class Slice(val key: String, val value: Double, val pct: Double)

object History {
    private val json = Json { ignoreUnknownKeys = true }

    fun valueOn(dates: List<String>, values: List<Double>, date: String): Double {
        if (dates.isEmpty()) return Double.NaN
        var lo = 0
        var hi = dates.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (dates[mid] <= date) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return values[maxOf(found, 0)]
    }

    /** Values aligned to an ascending date list: last value on or before each date (Get-AlignedSeries). */
    fun aligned(target: List<String>, dates: List<String>, values: List<Double>): DoubleArray {
        val out = DoubleArray(target.size) { Double.NaN }
        if (dates.isEmpty()) return out
        var j = 0
        for (i in target.indices) {
            while (j + 1 < dates.size && dates[j + 1] <= target[i]) j++
            out[i] = values[j]
        }
        return out
    }

    /** Yahoo daily chart (interval=1d, events=div|split) -> history (ConvertFrom-YahooDailyHistory). */
    fun parseDaily(body: String): DailyHistory? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val r = ((root["chart"] as? JsonObject)?.get("result") as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val meta = r["meta"] as? JsonObject
        val off = (meta?.get("gmtoffset") as? JsonPrimitive)?.longOrNull ?: 0L
        val (unit, cur) = Currency.normalize((meta?.get("currency") as? JsonPrimitive)?.content)
        val ts = (r["timestamp"] as? kotlinx.serialization.json.JsonArray)?.map { (it as? JsonPrimitive)?.longOrNull } ?: return null
        val q = ((r["indicators"] as? JsonObject)?.get("quote") as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject
        val cl = (q?.get("close") as? kotlinx.serialization.json.JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull } ?: return null
        fun date(t: Long) = Instant.ofEpochSecond(t + off).atOffset(ZoneOffset.UTC).toLocalDate().toString()
        val map = java.util.TreeMap<String, Double>()
        for (i in 0 until minOf(ts.size, cl.size)) {
            val t = ts[i] ?: continue
            val c = cl[i] ?: continue
            if (c > 0) map[date(t)] = c * unit
        }
        if (map.isEmpty()) return null
        val ev = r["events"] as? JsonObject
        val splits = (ev?.get("splits") as? JsonObject)?.values?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val num = (o["numerator"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val den = (o["denominator"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val d = (o["date"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            if (num > 0 && den > 0 && num != den) date(d) to num / den else null
        }?.sortedBy { it.first } ?: emptyList()
        val divs = (ev?.get("dividends") as? JsonObject)?.values?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val a = (o["amount"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val d = (o["date"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            if (a > 0) date(d) to a * unit else null
        }?.sortedBy { it.first } ?: emptyList()
        return DailyHistory(map.keys.toList(), map.values.toList(), cur, splits, divs)
    }

    fun dailyUrl(symbol: String, fromEpoch: Long, toEpoch: Long): String =
        "https://query1.finance.yahoo.com/v8/finance/chart/${Yahoo.encodeSymbol(symbol)}?interval=1d&period1=$fromEpoch&period2=$toEpoch&events=div%7Csplit"
}

object Analysis {
    /**
     * Daily depot value, net invested money and cumulated dividends in [base]
     * from the bookings (Get-PortfolioValueSeries). Shares are adjusted for later
     * splits because Yahoo's closes are split-adjusted.
     */
    fun valueSeries(
        transactions: List<Transaction>,
        prices: Map<String, DailyHistory>,
        base: String,
        fx: FxHistory,
        benchmark: DailyHistory? = null,
        endDate: String = LocalDate.now().toString(),
        maxPoints: Int = 1500,
    ): ValueSeries? {
        val books = transactions.withIndex().filter { it.value.date <= endDate && it.value.type in Transaction.TYPES }
            .sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value }
        if (books.isEmpty()) return null
        val start = books.first().date
        val syms = books.filter { it.type != Transaction.DIVIDEND }.map { it.ticker.uppercase() }.distinct()
        val missing = syms.filter { prices[it] == null }
        val axisSet = sortedSetOf<String>()
        syms.forEach { s -> prices[s]?.dates?.forEach { d -> if (d >= start && d <= endDate) axisSet.add(d) } }
        if (axisSet.isEmpty()) return null
        var axis = axisSet.toList()
        if (axis.size > maxPoints) {
            val step = Math.ceil(axis.size / maxPoints.toDouble()).toInt()
            val keep = axis.filterIndexed { i, _ -> i % step == 0 }.toMutableList()
            if (keep.last() != axis.last()) keep.add(axis.last())
            axis = keep
        }
        val n = axis.size
        var approx = false
        val valBase = HashMap<String, DoubleArray>()
        for (s in syms) {
            val p = prices[s] ?: continue
            val cl = History.aligned(axis, p.dates, p.closes)
            valBase[s] = DoubleArray(n) { j ->
                val (rf, a1) = fx.rate(p.currency, axis[j])
                val (rt, a2) = fx.rate(base, axis[j])
                if (a1 || a2) approx = true
                cl[j] / rf * rt
            }
        }
        val benchBase = benchmark?.let { b ->
            val cl = History.aligned(axis, b.dates, b.closes)
            DoubleArray(n) { j -> fx.convert(cl[j], b.currency, base, axis[j]) }
        }
        fun laterSplitFactor(s: String, d: String): Double =
            (prices[s]?.splits ?: emptyList()).filter { it.first > d }.fold(1.0) { f, sp -> f * sp.second }

        val shares = HashMap<String, Double>().apply { syms.forEach { put(it, 0.0) } }
        val value = DoubleArray(n)
        val invested = DoubleArray(n)
        val divCum = DoubleArray(n)
        val bench = benchBase?.let { DoubleArray(n) }
        var net = 0.0
        var dv = 0.0
        var units = 0.0
        var b = 0
        for (j in 0 until n) {
            val d = axis[j]
            while (b < books.size && books[b].date <= d) {
                val t = books[b]
                val s = t.ticker.uppercase()
                val sf = if (s in shares) laterSplitFactor(s, t.date) else 1.0
                when (t.type) {
                    Transaction.BUY -> if (t.shares > 0 && t.price > 0) {
                        val cv = fx.convert(t.shares * t.price + t.fee, t.currency, base, t.date)
                        shares[s] = (shares[s] ?: 0.0) + t.shares * sf
                        net += cv
                        if (benchmark != null) {
                            val bp = fx.convert(benchmark.valueOn(t.date), benchmark.currency, base, t.date)
                            if (bp > 0) units += cv / bp
                        }
                    }
                    Transaction.SELL -> if (t.shares > 0 && t.price > 0) {
                        val qa = minOf(t.shares * sf, shares[s] ?: 0.0)
                        val q = qa / sf
                        val pr = fx.convert(q * t.price - t.fee, t.currency, base, t.date)
                        shares[s] = (shares[s] ?: 0.0) - qa
                        net -= pr
                        if (benchmark != null) {
                            val bp = fx.convert(benchmark.valueOn(t.date), benchmark.currency, base, t.date)
                            if (bp > 0) units = maxOf(0.0, units - pr / bp)
                        }
                    }
                    Transaction.DIVIDEND -> if (t.price > 0) dv += fx.convert(t.price - t.fee, t.currency, base, t.date)
                }
                b++
            }
            var tot = 0.0
            for (s in syms) {
                val sh = shares[s] ?: 0.0
                val px = valBase[s]?.get(j) ?: continue
                if (sh > 0 && !px.isNaN()) tot += sh * px
            }
            value[j] = tot
            invested[j] = net
            divCum[j] = dv
            if (bench != null && benchBase != null) bench[j] = units * benchBase[j]
        }
        return ValueSeries(axis, value, invested, divCum, bench, missing, approx)
    }

    /**
     * Bookings that stand for the current positions when there are none: one buy
     * per position on [date] at that day's close (the "what if held" view).
     */
    fun openingBookings(positions: List<Position>, prices: Map<String, DailyHistory>, date: String): List<Transaction> =
        positions.mapNotNull { p ->
            val h = prices[p.ticker] ?: return@mapNotNull null
            val px = h.valueOn(date).takeIf { !it.isNaN() && it > 0 } ?: return@mapNotNull null
            Transaction("open-${p.ticker}", date, p.ticker, Transaction.BUY, p.shares, px, 0.0, h.currency)
        }

    /**
     * Shares of the current positions that the bookings do not explain (e.g. positions taken over
     * from IBKR while the bookings only cover the last weeks). Those are treated as held since the
     * start of the analysis, otherwise the depot value there would be far too small.
     */
    fun unexplained(positions: List<Position>, transactions: List<Transaction>): List<Position> {
        val net = HashMap<String, Double>()
        transactions.forEach { t ->
            val k = t.ticker.uppercase()
            when (t.type) {
                Transaction.BUY -> net[k] = (net[k] ?: 0.0) + t.shares
                Transaction.SELL -> net[k] = (net[k] ?: 0.0) - t.shares
            }
        }
        return positions.mapNotNull { p ->
            val rest = p.shares - (net[p.ticker.uppercase()] ?: 0.0).coerceAtLeast(0.0)
            if (rest > 1e-6 && rest / p.shares > 0.001) p.copy(shares = rest) else null
        }
    }

    /** Internal rate of return p.a.; NaN when it cannot be computed (Get-Xirr). */
    fun xirr(dates: List<String>, amounts: List<Double>): Double {
        val n = minOf(dates.size, amounts.size)
        if (n < 2 || amounts.none { it < 0 } || amounts.none { it > 0 }) return Double.NaN
        val dt = dates.take(n).map { LocalDate.parse(it.take(10)) }
        val d0 = dt.min()
        val t = DoubleArray(n) { ChronoUnit.DAYS.between(d0, dt[it]) / 365.0 }
        val a = amounts.take(n).toDoubleArray()
        if (t.max() <= 0) return Double.NaN
        fun npv(r: Double): Pair<Double, Double> {
            var f = 0.0
            var df = 0.0
            for (i in 0 until n) {
                val v = Math.pow(1 + r, t[i])
                f += a[i] / v
                df += -t[i] * a[i] / (v * (1 + r))
            }
            return f to df
        }
        var r = 0.1
        for (it in 0 until 60) {
            val (f, df) = npv(r)
            if (kotlin.math.abs(f) < 1e-9) return r
            if (df == 0.0 || df.isNaN()) break
            val next = r - f / df
            if (next.isNaN() || next.isInfinite() || next <= -0.9999) break
            if (kotlin.math.abs(next - r) < 1e-12) return next
            r = next
        }
        var lo = -0.9999
        var hi = 1.0
        var flo = npv(lo).first
        var fhi = npv(hi).first
        var g = 0
        while (flo * fhi > 0 && g < 40) { hi *= 2; fhi = npv(hi).first; g++ }
        if (flo * fhi > 0) return Double.NaN
        repeat(300) {
            val mid = (lo + hi) / 2
            val fm = npv(mid).first
            if (kotlin.math.abs(fm) < 1e-9 || hi - lo < 1e-12) return mid
            if (flo * fm < 0) { hi = mid } else { lo = mid; flo = fm }
        }
        return (lo + hi) / 2
    }

    /**
     * XIRR of the depot between [fromIdx] and the end: the value at the start counts as
     * money in, bookings as flows, today's value as money out.
     */
    fun xirrOf(vs: ValueSeries, transactions: List<Transaction>, fx: FxHistory, base: String, fromIdx: Int = 0): Double {
        val from = vs.dates[fromIdx]
        val dates = ArrayList<String>()
        val amounts = ArrayList<Double>()
        if (fromIdx > 0 && vs.value[fromIdx] > 0) { dates.add(from); amounts.add(-vs.value[fromIdx]) }
        transactions.filter { (if (fromIdx > 0) it.date > from else it.date >= from) && it.date <= vs.dates.last() }.forEach { t ->
            val a = when (t.type) {
                Transaction.BUY -> -(t.shares * t.price + t.fee)
                Transaction.SELL -> t.shares * t.price - t.fee
                Transaction.DIVIDEND -> t.price - t.fee
                else -> 0.0
            }
            if (a != 0.0) { dates.add(t.date); amounts.add(fx.convert(a, t.currency, base, t.date)) }
        }
        dates.add(vs.dates.last()); amounts.add(vs.value.last())
        return xirr(dates, amounts)
    }

    /** Time-weighted index (start 100), flows taken out (Get-TwrIndex). */
    fun twrIndex(value: DoubleArray, invested: DoubleArray?, dividends: DoubleArray?, start: Int = 0): DoubleArray {
        val n = value.size
        val out = DoubleArray(n) { Double.NaN }
        if (n == 0 || start >= n) return out
        out[start] = 100.0
        for (i in start + 1 until n) {
            val v0 = value[i - 1]
            val v1 = value[i]
            if (v0 <= 0 || v0.isNaN() || v1.isNaN()) { out[i] = out[i - 1]; continue }
            val dI = invested?.let { it[i] - it[i - 1] } ?: 0.0
            val dD = dividends?.let { it[i] - it[i - 1] } ?: 0.0
            out[i] = out[i - 1] * ((v1 + dD - dI) / v0)
        }
        return out
    }

    /** Distance from the high of the flow-free index (Get-DrawdownStats). */
    fun drawdown(dates: List<String>, value: DoubleArray, invested: DoubleArray, dividends: DoubleArray?, start: Int = 0): Drawdown? {
        if (value.size - start < 2) return null
        var idx = 1.0
        var peak = 1.0
        var peakDate = dates[start]
        var max = 0.0
        var maxDate = ""
        var days = 0
        for (i in start + 1 until value.size) {
            val v0 = value[i - 1]
            if (v0 <= 0 || v0.isNaN() || value[i].isNaN()) continue
            val dI = invested[i] - invested[i - 1]
            val dD = dividends?.let { it[i] - it[i - 1] } ?: 0.0
            idx *= (value[i] + dD - dI) / v0
            days++
            if (idx >= peak) { peak = idx; peakDate = dates[i] }
            val dd = (idx / peak - 1) * 100
            if (dd < max) { max = dd; maxDate = dates[i] }
        }
        if (days == 0) return null
        return Drawdown((idx / peak - 1) * 100, peakDate, max, maxDate)
    }

    /** Time-weighted return per calendar month (Get-MonthlyReturns). */
    fun monthlyReturns(dates: List<String>, value: DoubleArray, invested: DoubleArray, dividends: DoubleArray?): List<MonthReturn> {
        val out = ArrayList<MonthReturn>()
        var cur: String? = null
        var factor = 1.0
        var days = 0
        fun flush() { cur?.let { if (days > 0) out.add(MonthReturn(it, it.take(4).toInt(), it.substring(5, 7).toInt(), (factor - 1) * 100)) } }
        for (i in 1 until minOf(dates.size, value.size)) {
            val v0 = value[i - 1]
            if (v0 <= 0 || v0.isNaN() || value[i].isNaN()) continue
            val key = dates[i].take(7)
            if (key != cur) { flush(); cur = key; factor = 1.0; days = 0 }
            var dI = invested[i] - invested[i - 1]
            var dD = dividends?.let { it[i] - it[i - 1] } ?: 0.0
            if (dI.isNaN() || dI.isInfinite()) dI = 0.0
            if (dD.isNaN() || dD.isInfinite()) dD = 0.0
            val step = (value[i] + dD - dI) / v0
            if (step.isNaN() || step.isInfinite() || step <= 0) continue
            factor *= step
            days++
        }
        flush()
        return out
    }

    /** Groups sorted by value with percent (Get-AllocationBreakdown). */
    fun allocation(items: List<Pair<String, Double>>): List<Slice> {
        val sum = LinkedHashMap<String, Double>()
        for ((k, v) in items) {
            if (v <= 0 || v.isNaN()) continue
            val key = k.ifBlank { "Unbekannt" }
            sum[key] = (sum[key] ?: 0.0) + v
        }
        val total = sum.values.sum()
        return sum.map { Slice(it.key, it.value, if (total > 0) it.value / total * 100 else 0.0) }
            .sortedWith(compareByDescending<Slice> { it.value }.thenBy { it.key })
    }

    /** Index of the first date on or after the start of a range ("1M", "3M", "YTD", "1J", "MAX"). */
    fun rangeStart(dates: List<String>, range: String, today: LocalDate = LocalDate.now()): Int {
        val from = when (range) {
            "1M" -> today.minusMonths(1)
            "3M" -> today.minusMonths(3)
            "YTD" -> LocalDate.of(today.year - 1, 12, 31)
            "1J" -> today.minusYears(1)
            "3J" -> today.minusYears(3)
            else -> return 0
        }.toString()
        val i = dates.indexOfFirst { it >= from }
        return if (i < 0) 0 else maxOf(0, minOf(i, dates.size - 2))
    }

    data class DividendYear(val year: Int, val gross: Double, val net: Double, val byTicker: Map<String, Double>)

    /** Booked dividends per year in [base] (net = after withholding tax). */
    fun dividendsByYear(transactions: List<Transaction>, fx: FxHistory, base: String): List<DividendYear> =
        transactions.filter { it.type == Transaction.DIVIDEND && it.price > 0 }.groupBy { it.date.take(4).toIntOrNull() ?: 0 }
            .filterKeys { it > 0 }.map { (y, l) ->
                DividendYear(
                    y,
                    l.sumOf { fx.convert(it.price, it.currency, base, it.date) },
                    l.sumOf { fx.convert(it.price - it.fee, it.currency, base, it.date) },
                    l.groupBy { it.ticker }.mapValues { (_, v) -> v.sumOf { fx.convert(it.price - it.fee, it.currency, base, it.date) } },
                )
            }.sortedByDescending { it.year }

    /**
     * Expected dividends of the next 12 months: the per-share payments of the last
     * 12 months (from Yahoo's dividend events) x today's shares, gross, in [base].
     */
    fun dividendProjection(positions: List<Position>, prices: Map<String, DailyHistory>, fx: FxRates, base: String, today: LocalDate = LocalDate.now()): List<Pair<String, Double>> {
        val from = today.minusYears(1).toString()
        return positions.mapNotNull { p ->
            val h = prices[p.ticker] ?: return@mapNotNull null
            val perShare = h.dividends.filter { it.first > from }.sumOf { it.second }
            if (perShare <= 0) return@mapNotNull null
            fx.convert(perShare * p.shares, h.currency, base)?.let { p.ticker to it }
        }.sortedByDescending { it.second }
    }
}
