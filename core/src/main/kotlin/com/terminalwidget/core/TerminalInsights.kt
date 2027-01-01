package com.terminalwidget.core

import kotlin.math.abs

/** Comparisons use the same age policy as sector breadth. No reference or absent prices. */
object TerminalInsights {
    fun current(q: Quote?, now: Long) = q != null && q.price.isFinite() && q.price > 0 &&
        q.age(now) in setOf(QuoteAge.RECENT, QuoteAge.DELAYED)

    fun movers(quotes: Collection<Quote>, now: Long, direction: Int): List<Quote> =
        quotes.asSequence().filter { current(it, now) }.distinctBy { it.symbol }
            .filter { q -> q.changePct?.let { it.isFinite() && it != 0.0 && (direction == 0 || it * direction > 0) } == true }
            .sortedByDescending { abs(it.changePct!!) }.toList()

    data class Income(val realized: Double?, val dividends: Double?)

    /** All recorded sales and net dividends at current FX. One missing rate invalidates that total. */
    fun income(transactions: List<Transaction>, fx: FxRates, base: String): Income {
        fun total(type: String): Double? {
            var value = 0.0
            var found = false
            for (tx in transactions) {
                if (tx.type != type) continue
                found = true
                val amount = if (type == Transaction.SELL) tx.realized else tx.cashAmount
                value += fx.convert(amount, tx.currency, base) ?: return null
            }
            return value.takeIf { found && it.isFinite() }
        }
        return Income(total(Transaction.SELL), total(Transaction.DIVIDEND))
    }

    /** Long-only holdings. Do not infer portfolio weights or day returns from a partial basket. */
    data class Exposure(val symbol: String, val weight: Double, val day: Double?) {
        val concentrated get() = weight >= 25
        val falling get() = day != null && day <= -3
        val warning get() = concentrated || falling
    }

    fun exposure(sum: PortfolioSummary, now: Long): Exposure? {
        if (sum.incomplete != 0 || sum.marketValue <= 0 || !sum.marketValue.isFinite() ||
            sum.positions.any { !current(it.quote, now) || (it.marketValue ?: 0.0) <= 0 }) return null
        val largest = sum.positions.groupBy { it.position.ticker }
            .mapValues { (_, rows) -> rows.sumOf { it.marketValue!! } }.maxByOrNull { it.value } ?: return null
        val day = sum.dayPct?.takeIf { it.isFinite() && sum.positions.all { p -> p.dayPnl != null } }
        return Exposure(largest.key, largest.value / sum.marketValue * 100, day)
    }

    /** Compare net return on starting capital only with a complete common quote snapshot. */
    data class Simulation(val name: String, val result: Double, val feesPct: Double)
    fun simulations(simulators: List<DesktopSimulator>, quotes: Map<String, Quote>, now: Long): List<Simulation> {
        val prices = quotes.filterValues { current(it, now) }.mapValues { it.value.price }
        return simulators.flatMap { bot ->
            bot.variants.orEmpty().mapNotNull { variant ->
                val book = variant.book
                if (book.start <= 0) return@mapNotNull null
                val balance = PaperEngine.balance(book, prices)
                val pct = balance.netPnl / book.start * 100
                if (balance.missing.isNotEmpty() || !pct.isFinite()) return@mapNotNull null
                Simulation(bot.label + " · " + variant.name, pct, book.fees / book.start * 100)
            }
        }.sortedByDescending { it.result }
    }

    private val topics = Regex("""(?i)\b(earnings|results|guidance|profit warning|forecast|dividends?|buybacks?|merger|acquisition|downgrade[ds]?|upgrade[ds]?|quartalszahlen|prognose|gewinnwarnung|dividende|übernahme|fusion|aktienrückkauf)\b""")
    fun topics(title: String) = topics.findAll(title).map { it.value }.distinctBy { it.lowercase() }.toList()

    fun strategy(r: TechnicalReading): String = when {
        r.zScore?.let { abs(it) >= 3 } == true -> tr("Ausreißer prüfen. Nachrichten und Volumen mit dem letzten Kursbalken abgleichen.")
        r.score >= 2 -> tr("Trendfolge beobachten. Hält der Kurs über dem EMA 20 und bleibt das Momentum positiv?")
        r.score <= -2 -> tr("Risiko prüfen. Positionsgröße und Verlustgrenze bei schwachem Trend überprüfen.")
        else -> tr("Uneinheitlicher Trend. Vor einer Bewertung auf übereinstimmende Signale warten.")
    }
}
