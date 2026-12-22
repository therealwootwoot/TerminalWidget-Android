package com.terminalwidget.core

import kotlin.math.abs
import kotlin.math.sqrt

/** Read-only analysis of a point in time. All timestamps are epoch seconds. */
fun interface MarketStudy<T> {
    fun evaluate(bars: List<Bar>, asOf: Long): T?
}

data class TechnicalReading(
    val time: Long, val ema: Double, val momentum: Double, val rsi: Double?,
    val volatility: Double, val zScore: Double?, val evidence: Map<String, Int>,
) {
    val score get() = evidence.values.sum()
}

/** Arithmetic returns per bar, no annualisation or assumption about trading hours. */
object TrendStudy : MarketStudy<TechnicalReading> {
    override fun evaluate(bars: List<Bar>, asOf: Long): TechnicalReading? {
        val window = bars.filter { it.time <= asOf }
        if (window.size < 22 || window.any { it.time <= 0 || !it.close.isFinite() || it.close <= 0 } ||
            window.zipWithNext().any { (a, b) -> a.time >= b.time }) return null
        val prices = window.map { it.close }
        val ema = Indicators.ema(prices, 20).last()
        val momentum = (prices.last() / prices[prices.lastIndex - 10] - 1) * 100
        val returns = prices.takeLast(22).zipWithNext { a, b -> (b / a - 1) * 100 }
        if (!ema.isFinite() || !momentum.isFinite() || returns.any { !it.isFinite() }) return null
        val baseline = returns.dropLast(1)
        val avg = baseline.average()
        val sd = sqrt(baseline.sumOf { (it - avg) * (it - avg) } / 19)
        if (!sd.isFinite()) return null
        val z = if (sd > 1e-8) (returns.last() - avg) / sd else null
        val rsi = Indicators.rsi(prices).last().takeIf { it.isFinite() && prices.takeLast(15).distinct().size > 1 }
        val evidence = buildMap {
            put(tr("Kurs vs. EMA 20"), prices.last().compareTo(ema))
            put("Momentum 10", momentum.compareTo(0.0))
            if (rsi != null) put("RSI 14", when { rsi > 55 -> 1; rsi < 45 -> -1; else -> 0 })
        }
        return TechnicalReading(window.last().time, ema, momentum, rsi, sd, z, evidence)
    }
}

data class Breadth(val total: Int, val up: Int, val down: Int, val flat: Int, val mean: Double?, val regime: String?) {
    val observed get() = up + down + flat
}

object Intelligence {
    fun breadth(universe: List<String>, quotes: Map<String, Quote>, now: Long): Breadth {
        val symbols = universe.distinct()
        val changes = symbols.mapNotNull { symbol ->
            quotes[symbol]?.takeIf { !it.reference && it.age(now) in listOf(QuoteAge.RECENT, QuoteAge.DELAYED) }
                ?.changePct?.takeIf(Double::isFinite)
        }
        val up = changes.count { it > 0 }
        val down = changes.count { it < 0 }
        val avg = changes.takeIf { it.isNotEmpty() }?.average()
        val regime = when {
            avg == null || changes.size < 6 || changes.size * 4 < symbols.size * 3 -> null
            up * 3 >= 2 * changes.size && avg > 0 -> tr("Breiter Aufwärtstrend")
            down * 3 >= 2 * changes.size && avg < 0 -> tr("Breiter Abwärtstrend")
            else -> tr("Gemischter Markt")
        }
        return Breadth(symbols.size, up, down, changes.size - up - down, avg, regime)
    }

    /** Inverse Herfindahl index, aggregating repeated lots first. */
    fun effectivePositions(values: List<Pair<String, Double>>): Double? {
        if (values.isEmpty() || values.any { !it.second.isFinite() || it.second < 0 }) return null
        val total = values.sumOf { it.second }
        if (total <= 0 || !total.isFinite()) return null
        val hhi = values.groupBy { it.first }.values.sumOf { group ->
            val weight = group.sumOf { it.second } / total
            weight * weight
        }
        return 1.0 / hhi
    }

    data class RelativeRisk(val trackingError: Double, val correlation: Double?, val excess: Double)

    fun relative(portfolio: DoubleArray, index: DoubleArray): RelativeRisk? {
        if (portfolio.size != index.size || portfolio.size < 2) return null
        val active = portfolio.zip(index) { a, b -> a - b }
        if (active.any { !it.isFinite() }) return null
        val avg = active.average()
        val tracking = sqrt(active.sumOf { (it - avg) * (it - avg) } / (active.size - 1) * 252) * 100
        val correlation = Risk.correlation(portfolio, index).takeIf { it.isFinite() }
        return RelativeRisk(tracking, correlation, avg * 10_000)
    }

    fun strongestPair(series: Map<String, DoubleArray>): Triple<String, String, Double>? {
        val keys = series.keys.sorted()
        return keys.flatMapIndexed { i, first ->
            keys.drop(i + 1).mapNotNull { second ->
                val a = series.getValue(first)
                val b = series.getValue(second)
                if (a.size < 2 || a.size != b.size) return@mapNotNull null
                val corr = Risk.correlation(a, b)
                if (corr.isFinite()) Triple(first, second, corr) else null
            }
        }.maxByOrNull { abs(it.third) }
    }
}

/** The reading of the trend study in plain words. */
object TrendWords {
    /** -1 to 1 for a gauge: how many of the signs point the same way. */
    fun position(r: TechnicalReading): Double = if (r.evidence.isEmpty()) 0.0 else r.score.toDouble() / r.evidence.size

    fun headline(r: TechnicalReading): String = position(r).let {
        when {
            it >= 0.99 -> tr("Zuletzt klar aufwärts")
            it > 0 -> tr("Zuletzt eher aufwärts")
            it <= -0.99 -> tr("Zuletzt klar abwärts")
            it < 0 -> tr("Zuletzt eher abwärts")
            else -> tr("Zuletzt ohne klare Richtung")
        }
    }

    /** One sentence with what the headline rests on. [price] is the last close. */
    fun reason(r: TechnicalReading, price: Double): String {
        val move = Fmt.number(kotlin.math.abs(r.momentum), 1)
        val above = price >= r.ema
        val rising = r.momentum >= 0
        val first = when {
            above && rising -> tr("Der Kurs liegt über seinem Durchschnitt und ist zuletzt um {0} % gestiegen.", move)
            above -> tr("Der Kurs liegt über seinem Durchschnitt, ist zuletzt aber um {0} % gefallen.", move)
            rising -> tr("Der Kurs liegt unter seinem Durchschnitt, ist zuletzt aber um {0} % gestiegen.", move)
            else -> tr("Der Kurs liegt unter seinem Durchschnitt und ist zuletzt um {0} % gefallen.", move)
        }
        val rsi = r.rsi ?: return first
        return first + " " + when {
            rsi >= 70 -> tr("Er ist schnell gestiegen (RSI {0}).", Fmt.number(rsi, 0))
            rsi <= 30 -> tr("Er ist schnell gefallen (RSI {0}).", Fmt.number(rsi, 0))
            rsi > 55 -> tr("Die Käufer überwiegen (RSI {0}).", Fmt.number(rsi, 0))
            rsi < 45 -> tr("Die Verkäufer überwiegen (RSI {0}).", Fmt.number(rsi, 0))
            else -> tr("Käufer und Verkäufer halten sich die Waage (RSI {0}).", Fmt.number(rsi, 0))
        }
    }
}
