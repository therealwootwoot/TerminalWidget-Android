package com.terminalwidget.core

/** The own depot on any day of its history: what was held, what it was worth and what was booked. Nothing is traded. */
object DepotReplay {
    data class Holding(val symbol: String, val shares: Double, val value: Double)

    data class Frame(
        val date: String, val value: Double, val invested: Double, val dividends: Double,
        /** change since the frame before without money paid in or taken out, in % */
        val change: Double?,
        /** time-weighted return since the start, in % */
        val total: Double,
        val holdings: List<Holding>, val booked: List<Transaction>,
    ) {
        val gain: Double get() = value + dividends - invested
    }

    class Film internal constructor(
        val series: ValueSeries, private val index: DoubleArray, private val transactions: List<Transaction>,
        private val prices: Map<String, DailyHistory>, private val fx: FxHistory, private val base: String,
    ) {
        val size: Int get() = series.dates.size

        /** Positions of days with a booking, so a player can jump to the next one. */
        val events: List<Int> = transactions.map { t -> series.dates.binarySearch(t.date).let { if (it < 0) -it - 1 else it } }
            .filter { it < series.dates.size }.distinct().sorted()

        fun frame(i: Int): Frame {
            val date = series.dates[i]
            val before = if (i > 0) series.dates[i - 1] else ""
            val shares = LinkedHashMap<String, Double>()
            for (t in transactions) {
                if (t.date > date) break
                val s = t.ticker.uppercase()
                // Yahoo's closes are split-adjusted, so shares bought before a split have to be as well
                val n = t.shares * (prices[s]?.splits.orEmpty()).filter { it.first > t.date }.fold(1.0) { f, sp -> f * sp.second }
                if (t.type == Transaction.BUY && t.price > 0) shares[s] = (shares[s] ?: 0.0) + n
                if (t.type == Transaction.SELL && t.price > 0) shares[s] = ((shares[s] ?: 0.0) - n).coerceAtLeast(0.0)
            }
            val holdings = shares.filterValues { it > 1e-9 }.map { (s, n) ->
                val h = prices[s]
                val later = h?.splits.orEmpty().filter { it.first > date }.fold(1.0) { f, sp -> f * sp.second }
                // shown is the number of shares as it was on that day
                Holding(s, n / later, if (h == null || h.dates.isEmpty()) 0.0 else fx.convert(h.valueOn(date), h.currency, base, date) * n)
            }.sortedByDescending { it.value }
            return Frame(date, series.value[i], series.invested[i], series.dividends[i],
                if (i > 0 && index[i - 1] > 0) (index[i] / index[i - 1] - 1) * 100 else null, index[i] - 100,
                holdings, transactions.filter { it.date <= date && it.date > before })
        }
    }

    fun film(transactions: List<Transaction>, prices: Map<String, DailyHistory>, fx: FxHistory, base: String, endDate: String = java.time.LocalDate.now().toString()): Film? {
        val sorted = transactions.withIndex().sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value }
        val vs = Analysis.valueSeries(sorted, prices, base, fx, endDate = endDate) ?: return null
        val index = Analysis.twrIndex(vs.value, vs.invested, vs.dividends)
        return Film(vs, index, sorted, prices, fx, base)
    }
}
