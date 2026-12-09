package com.terminalwidget.core

import java.time.LocalDate
import java.time.YearMonth

/**
 * Dividend center: expected payments of the next 12 months, yields and the next ex-dates.
 * The forecast repeats each ex-date of the last 12 months one year later with today's
 * shares (Yahoo's dividend events are ex-dates), so dates and amounts are estimates.
 */
object Dividends {
    data class Payment(val ticker: String, val exDate: LocalDate, val perShare: Double, val currency: String, val amount: Double)

    data class Holding(
        val ticker: String,
        /** per-share payments of the last 12 months, in the history currency */
        val perShare: Double,
        val currency: String,
        val payments: Int,
        /** expected per year in base */
        val annual: Double,
        val yieldPct: Double?,
        val yocPct: Double?,
        val nextEx: LocalDate?,
    )

    data class Center(
        val months: List<Pair<YearMonth, Double>>,
        val upcoming: List<Payment>,
        val holdings: List<Holding>,
        val annual: Double,
        val yieldPct: Double?,
        val yocPct: Double?,
        /** booked net dividends of the last 12 months, in base */
        val received12m: Double,
        val receivedThisYear: Double,
        /** positions with no dividend in the last 12 months */
        val withoutDividend: List<String>,
    )

    fun build(
        positions: List<Position>,
        histories: Map<String, DailyHistory>,
        quotes: Map<String, Quote>,
        fx: FxRates,
        base: String,
        transactions: List<Transaction>,
        today: LocalDate = LocalDate.now(),
    ): Center {
        val from = today.minusYears(1)
        val payments = ArrayList<Payment>()
        val holdings = ArrayList<Holding>()
        val without = ArrayList<String>()
        for (p in positions.filter { it.shares > 0 }) {
            val h = histories[p.ticker]
            val past = h?.dividends.orEmpty().mapNotNull { (d, a) -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { it to a } }
                .filter { it.first.isAfter(from) && !it.first.isAfter(today) }
            if (h == null || past.isEmpty()) { without += p.ticker; continue }
            val mine = past.map { (d, a) ->
                var next = d.plusYears(1)
                while (!next.isAfter(today)) next = next.plusYears(1)
                Payment(p.ticker, next, a, h.currency, fx.convert(a * p.shares, h.currency, base) ?: 0.0)
            }
            payments += mine
            val perShare = past.sumOf { it.second }
            val price = quotes[p.ticker]?.let { q -> fx.convert(q.price, q.currency, h.currency) }
            val cost = fx.convert(p.avgPrice, p.currency, h.currency)
            holdings += Holding(
                p.ticker, perShare, h.currency, past.size, mine.sumOf { it.amount },
                price?.takeIf { it > 0 }?.let { perShare / it * 100 },
                cost?.takeIf { it > 0 }?.let { perShare / it * 100 },
                mine.minOfOrNull { it.exDate },
            )
        }
        val first = YearMonth.from(today)
        val buckets = DoubleArray(12)
        for (pay in payments) {
            val i = (YearMonth.from(pay.exDate).let { (it.year - first.year) * 12 + it.monthValue - first.monthValue }).coerceIn(0, 11)
            buckets[i] += pay.amount
        }
        val months = (0 until 12).map { first.plusMonths(it.toLong()) to buckets[it] }
        val annual = holdings.sumOf { it.annual }
        val value = positions.sumOf { p -> quotes[p.ticker]?.let { q -> fx.convert(q.price * p.shares, q.currency, base) } ?: 0.0 }
        val cost = positions.sumOf { p -> fx.convert(p.avgPrice * p.shares, p.currency, base) ?: 0.0 }
        val divs = transactions.filter { it.type == Transaction.DIVIDEND && it.price > 0 }
        fun net(t: Transaction) = fx.convert(t.price - t.fee, t.currency, base) ?: 0.0
        return Center(
            months, payments.sortedBy { it.exDate }, holdings.sortedByDescending { it.annual }, annual,
            if (value > 0 && annual > 0) annual / value * 100 else null,
            if (cost > 0 && annual > 0) annual / cost * 100 else null,
            divs.filter { it.date > from.toString() && it.date <= today.toString() }.sumOf(::net),
            divs.filter { it.date.startsWith(today.year.toString()) }.sumOf(::net),
            without,
        )
    }

    /** Ex-dates expected within [days] days from [today] (for the morning report). */
    fun exSoon(c: Center, today: LocalDate = LocalDate.now(), days: Long = 3): List<Payment> =
        c.upcoming.filter { !it.exDate.isAfter(today.plusDays(days)) }
}
