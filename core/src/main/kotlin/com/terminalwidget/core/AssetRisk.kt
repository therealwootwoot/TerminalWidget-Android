package com.terminalwidget.core

import java.time.LocalDate
import kotlin.math.sqrt

/** Price risk of one symbol in its own currency, from daily closes. */
data class AssetRisk(
    val from: String, val to: String,
    /** return in % per period; periods the history does not cover are left out */
    val returns: List<Pair<String, Double>>,
    val stats: Risk.Stats,
    /** volatility p.a. of the last 30 trading days in % */
    val vol30: Double?,
    val correlation: Double?,
    /** distance to the highest close of the history in % */
    val fromHigh: Double,
)

object AssetRisks {
    private val PERIODS = listOf(tr("1 Monat") to 1L, tr("3 Monate") to 3L, tr("6 Monate") to 6L, tr("1 Jahr") to 12L)

    /** Null when there are too few closes. [bench] is optional and compared on the common days only. */
    fun of(symbol: String, history: DailyHistory, benchSymbol: String, bench: DailyHistory?): AssetRisk? {
        val own = Risk.returnMatrix(mapOf(symbol to history))
        if (!own.ok) return null
        val both = bench?.takeIf { benchSymbol != symbol }
            ?.let { Risk.returnMatrix(mapOf(symbol to history, benchSymbol to it)) }?.takeIf { it.ok }
        val weights = mapOf(symbol to 1.0)
        val beta = both?.let { Risk.stats(it, weights, benchSymbol).beta }
        val last = history.closes.last()
        val end = LocalDate.parse(history.dates.last())
        val returns = PERIODS.mapNotNull { (label, months) ->
            val start = end.minusMonths(months).toString()
            if (start < history.dates.first()) null
            else History.valueOn(history.dates, history.closes, start).takeIf { it > 0 }?.let { label to (last / it - 1) * 100 }
        }
        val recent = own.r.getValue(symbol).takeLast(30)
        val mean = recent.average()
        val vol = if (recent.size < 30) null else sqrt(recent.sumOf { (it - mean) * (it - mean) } / (recent.size - 1)) * sqrt(252.0) * 100
        return AssetRisk(history.dates.first(), history.dates.last(), returns,
            Risk.stats(own, weights).copy(beta = beta ?: Double.NaN), vol,
            both?.let { Risk.correlation(it.r.getValue(symbol), it.r.getValue(benchSymbol)) }?.takeIf { it.isFinite() },
            (last / history.closes.max() - 1) * 100)
    }
}
