package com.terminalwidget.core

/** One position valued in the base currency. Values are null when a quote or FX rate is missing. */
data class PositionValue(
    val position: Position,
    val quote: Quote?,
    val marketValue: Double?,
    val cost: Double?,
    val dayPnl: Double?,
) {
    val pnl: Double? get() = if (marketValue != null && cost != null) marketValue - cost else null
    val pnlPct: Double? get() = if (pnl != null && cost != null && cost > 0) pnl!! / cost * 100.0 else null
}

data class PortfolioSummary(
    val base: String,
    val positions: List<PositionValue>,
    val marketValue: Double,
    val cost: Double,
    val dayPnl: Double,
    /** Positions left out of the totals because a quote or FX rate is missing. */
    val incomplete: Int,
) {
    val pnl: Double get() = marketValue - cost
    val pnlPct: Double? get() = if (cost > 0) pnl / cost * 100.0 else null
    val dayPct: Double? get() = (marketValue - dayPnl).takeIf { it > 0 }?.let { dayPnl / it * 100.0 }
}

object Portfolio {
    /**
     * Market value uses the quote currency; cost uses the position currency (the
     * currency the average price was booked in). Both are converted to [base]
     * at today's rate.
     */
    fun value(pos: Position, quote: Quote?, fx: FxRates, base: String): PositionValue {
        val cost = fx.convert(pos.shares * pos.avgPrice, pos.currency, base)
        if (quote == null) return PositionValue(pos, null, null, cost, null)
        val mv = fx.convert(pos.shares * quote.price, quote.currency, base)
        val day = quote.change?.let { fx.convert(pos.shares * it, quote.currency, base) }
        return PositionValue(pos, quote, mv, cost, day)
    }

    fun summarize(positions: List<Position>, quotes: Map<String, Quote>, fx: FxRates, base: String): PortfolioSummary {
        val values = positions.map { value(it, quotes[it.ticker], fx, base) }
        var mv = 0.0
        var cost = 0.0
        var day = 0.0
        var incomplete = 0
        for (v in values) {
            if (v.marketValue == null || v.cost == null) { incomplete++; continue }
            mv += v.marketValue
            cost += v.cost
            day += v.dayPnl ?: 0.0
        }
        val sorted = values.sortedByDescending { it.marketValue ?: -1.0 }
        return PortfolioSummary(base, sorted, mv, cost, day, incomplete)
    }

    /** Currencies whose EUR rate is needed to value these positions in [base]. */
    fun neededCurrencies(positions: List<Position>, quotes: Map<String, Quote>, base: String): Set<String> {
        val set = HashSet<String>()
        set.add(base.uppercase())
        positions.forEach { p ->
            set.add(p.currency.uppercase())
            quotes[p.ticker]?.let { set.add(it.currency.uppercase()) }
        }
        set.remove("EUR")
        return set
    }

    /** Adds or replaces a position by ticker (keeps the order). */
    fun upsert(list: List<Position>, pos: Position): List<Position> {
        val i = list.indexOfFirst { it.ticker == pos.ticker }
        return if (i < 0) list + pos else list.toMutableList().also { it[i] = pos }
    }
}
