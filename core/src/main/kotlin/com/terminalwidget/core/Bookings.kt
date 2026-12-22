package com.terminalwidget.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * One booking, same fields as the desktop transactions.json. For a dividend,
 * [price] is the gross total and [fee] the withheld tax (as on the desktop).
 */
data class Transaction(
    val id: String,
    val date: String,
    val ticker: String,
    val type: String,
    val shares: Double,
    val price: Double,
    val fee: Double = 0.0,
    val currency: String = "EUR",
    val realized: Double = 0.0,
    val note: String = "",
    val broker: String = "",
) {
    val isTrade: Boolean get() = type == BUY || type == SELL

    /** cash amount of the booking in its currency (buy negative, sell/dividend positive) */
    val cashAmount: Double get() = when (type) {
        BUY -> -(shares * price + fee)
        SELL -> shares * price - fee
        DIVIDEND -> price - fee
        else -> 0.0
    }

    companion object {
        const val BUY = "Kauf"
        const val SELL = "Verkauf"
        const val DIVIDEND = "Dividende"
        val TYPES = listOf(BUY, SELL, DIVIDEND)
    }
}

/** Result of replaying the bookings of one ticker (Get-PositionFromTransactions). */
data class BookedPosition(
    val ticker: String,
    val shares: Double,
    val avgPrice: Double,
    val currency: String,
    val realized: Double,
    val used: Int,
    val skipped: Int,
    val clamped: Boolean,
    /** how many stock splits were applied to the holding */
    val splits: Int = 0,
)

object Bookings {
    /** The position list after booking [t] (buy: new average price, sell: fewer shares); dividends change nothing. */
    fun applyToPositions(list: List<Position>, t: Transaction, fx: FxRates): List<Position> {
        if (!t.isTrade) return list
        val old = list.firstOrNull { it.ticker == t.ticker }
        val pos = if (t.type == Transaction.BUY) {
            if (old == null || old.shares <= 0) {
                val (n, a) = buy(0.0, 0.0, t.shares, t.price, t.fee)
                Position(t.ticker, n, a, t.currency)
            } else {
                val price = if (old.currency == t.currency) t.price else fx.convert(t.price, t.currency, old.currency) ?: t.price
                val fee = if (old.currency == t.currency) t.fee else fx.convert(t.fee, t.currency, old.currency) ?: t.fee
                val (n, a) = buy(old.shares, old.avgPrice, t.shares, price, fee)
                old.copy(shares = n, avgPrice = a)
            }
        } else old?.let {
            val (n, a, _) = sell(it.shares, it.avgPrice, minOf(t.shares, it.shares), t.price, t.fee)
            if (n <= 0) null else it.copy(shares = n, avgPrice = a)
        }
        return if (pos != null) Portfolio.upsert(list, pos) else list.filterNot { it.ticker == t.ticker }
    }

    /** Average price after a buy; the fee goes into the cost (Get-BuyResult). */
    fun buy(oldShares: Double, oldAvg: Double, shares: Double, price: Double, fee: Double): Pair<Double, Double> {
        val n = oldShares + shares
        if (n <= 0) return 0.0 to 0.0
        return n to (oldShares * oldAvg + shares * price + fee) / n
    }

    /** (shares left, avg, realized) after a sell (Get-SellResult). */
    fun sell(oldShares: Double, oldAvg: Double, shares: Double, price: Double, fee: Double): Triple<Double, Double, Double> {
        val realized = (price - oldAvg) * shares - fee
        var left = oldShares - shares
        if (left <= 0.000001) left = 0.0
        return Triple(left, if (left > 0) oldAvg else 0.0, realized)
    }

    /**
     * Replays buys and sells in date order. Bookings in another currency than the first
     * are skipped; a sell larger than the holding is clamped. [splits] (date to ratio, 10.0 for 10:1)
     * multiply the holding and divide the average price from their date on. A booking on the split
     * date counts as after the split (Get-PositionFromTransactions -Splits).
     */
    fun position(all: List<Transaction>, ticker: String, splits: List<Pair<String, Double>> = emptyList()): BookedPosition? {
        val sym = ticker.trim().uppercase()
        val rows = all.withIndex().filter { it.value.ticker.uppercase() == sym && it.value.isTrade }
            .sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value }
        if (rows.isEmpty()) return null
        var cur = ""
        var sh = 0.0
        var avg = 0.0
        var real = 0.0
        var used = 0
        var skipped = 0
        var clamped = false
        val events = splits.filter { it.second > 0 && it.second.isFinite() }.sortedBy { it.first }
        var next = 0
        var applied = 0
        fun applySplit(ratio: Double) { if (sh > 0) { sh *= ratio; avg /= ratio; applied++ } }
        for (t in rows) {
            while (next < events.size && events[next].first <= t.date) applySplit(events[next++].second)
            val c = t.currency.uppercase().ifBlank { "EUR" }
            if (cur.isEmpty()) cur = c
            if (c != cur || t.shares <= 0 || t.price <= 0) { skipped++; continue }
            if (t.type == Transaction.BUY) {
                val (n, a) = buy(sh, avg, t.shares, t.price, t.fee)
                sh = n; avg = a
            } else {
                var q = t.shares
                if (q > sh + 0.000001) { q = sh; clamped = true }
                if (q <= 0) { skipped++; continue }
                val (n, a, r) = sell(sh, avg, q, t.price, t.fee)
                sh = n; avg = a; real += r
            }
            used++
        }
        while (next < events.size) applySplit(events[next++].second)
        return BookedPosition(sym, sh, avg, cur, real, used, skipped, clamped, applied)
    }

    /** Positions from all bookings (only tickers still held). */
    fun positions(all: List<Transaction>, splits: Map<String, List<Pair<String, Double>>> = emptyMap()): List<Position> =
        all.filter { it.isTrade }.map { it.ticker.uppercase() }.distinct().mapNotNull { s ->
            position(all, s, splits[s].orEmpty())?.takeIf { it.shares > 0.000001 }?.let { Position(it.ticker, it.shares, it.avgPrice, it.currency) }
        }

    /**
     * [current] with the [tickers] rebuilt from the bookings. When the splits of a ticker are unknown
     * ([unknownSplits]) an existing position is kept; a new one is built without them.
     */
    fun rebuild(
        current: List<Position>, all: List<Transaction>, tickers: Set<String>,
        splits: Map<String, List<Pair<String, Double>>>, unknownSplits: Set<String>,
    ): List<Position> {
        val held = current.map { it.ticker.uppercase() }.toSet()
        val replace = tickers.map { it.uppercase() }.filterNot { it in unknownSplits && it in held }.toSet()
        var list = current.filterNot { it.ticker.uppercase() in replace }
        positions(all.filter { it.ticker.uppercase() in replace }, splits).forEach { list = Portfolio.upsert(list, it) }
        return list
    }

    /** The realized result of a new sell, stored with the booking like the desktop does. */
    fun withRealized(all: List<Transaction>, t: Transaction, splits: List<Pair<String, Double>> = emptyList()): Transaction {
        if (t.type != Transaction.SELL) return t
        val before = position(all.filter { it.date <= t.date && it.id != t.id }, t.ticker, splits.filter { it.first <= t.date }) ?: return t
        if (before.shares <= 0) return t
        val q = minOf(t.shares, before.shares)
        return t.copy(realized = sell(before.shares, before.avgPrice, q, t.price, t.fee).third)
    }

    /** Same date, ticker, type, shares and price within 0.5 % (Test-DuplicateTransaction). */
    fun isDuplicate(existing: List<Transaction>, n: Transaction): Boolean = existing.any { t ->
        t.date == n.date && t.ticker.equals(n.ticker, true) && t.type == n.type &&
            kotlin.math.abs(t.shares - n.shares) <= 1e-6 * maxOf(1.0, n.shares) &&
            kotlin.math.abs(t.price - n.price) / maxOf(1e-9, kotlin.math.abs(n.price)) <= 0.005
    }

    data class YearSummary(val year: Int, val realized: Double, val dividendsGross: Double, val dividendTax: Double, val fees: Double)

    /** Realized results, dividends and fees per year, in [base] at today's rates. */
    fun yearSummaries(all: List<Transaction>, fx: FxRates, base: String): List<YearSummary> =
        all.groupBy { it.date.take(4).toIntOrNull() ?: 0 }.filterKeys { it > 0 }.map { (y, list) ->
            fun conv(v: Double, c: String) = fx.convert(v, c, base) ?: 0.0
            YearSummary(
                y,
                realized = list.filter { it.type == Transaction.SELL }.sumOf { conv(it.realized, it.currency) },
                dividendsGross = list.filter { it.type == Transaction.DIVIDEND }.sumOf { conv(it.price, it.currency) },
                dividendTax = list.filter { it.type == Transaction.DIVIDEND }.sumOf { conv(it.fee, it.currency) },
                fees = list.filter { it.isTrade }.sumOf { conv(it.fee, it.currency) },
            )
        }.sortedByDescending { it.year }

    /** Net dividends (gross minus withholding tax) per calendar month of [year], in [base]. */
    fun monthlyDividends(all: List<Transaction>, fx: FxRates, base: String, year: Int): DoubleArray {
        val out = DoubleArray(12)
        all.filter { it.type == Transaction.DIVIDEND && it.date.take(4).toIntOrNull() == year }.forEach { t ->
            val m = t.date.substring(5, 7).toIntOrNull() ?: return@forEach
            if (m in 1..12) out[m - 1] += (fx.convert(t.price - t.fee, t.currency, base) ?: 0.0)
        }
        return out
    }

    /** Largest net dividend payers of [year], biggest first. */
    fun topPayers(all: List<Transaction>, fx: FxRates, base: String, year: Int, n: Int = 3): List<Pair<String, Double>> =
        all.filter { it.type == Transaction.DIVIDEND && it.date.take(4).toIntOrNull() == year }
            .groupBy { it.ticker }
            .map { (k, l) -> k to l.sumOf { fx.convert(it.price - it.fee, it.currency, base) ?: 0.0 } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(n)

    private val DATE_FORMATS = listOf("dd.MM.yyyy", "d.M.yyyy", "dd.MM.yy", "d.M.yy", "yyyy-MM-dd", "dd/MM/yyyy", "d/M/yyyy", "yyyyMMdd", "yyyy/MM/dd", "dd-MM-yyyy")
        .map { DateTimeFormatter.ofPattern(it) }

    /** "24.11.2025", "24.11.25", "2025-11-24", ... -> "2025-11-24"; "" when invalid (ConvertTo-IsoDate). */
    /** Last close on or before [day], at most a week old, so a weekend takes the Friday. */
    fun closeOn(s: ChartSeries, day: LocalDate): Double? = s.bars.lastOrNull { b ->
        val d = java.time.Instant.ofEpochSecond(b.time + s.gmtOffset).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        !d.isAfter(day) && b.close > 0
    }?.takeIf { b -> !java.time.Instant.ofEpochSecond(b.time + s.gmtOffset).atZone(java.time.ZoneOffset.UTC).toLocalDate().isBefore(day.minusDays(7)) }?.close

    fun isoDate(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return ""
        for (f in DATE_FORMATS) {
            try {
                val d = LocalDate.parse(t, f)
                return d.toString()
            } catch (_: DateTimeParseException) {
            }
        }
        return ""
    }
}
