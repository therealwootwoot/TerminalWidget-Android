package com.terminalwidget.core

import kotlin.math.abs

/** Calculators of the depot: add-on buy / target cost (desktop Nachkauf-Simulation) and rebalancing (Get-RebalancePlan). */
object Planner {
    data class AddOn(val shares: Double, val newShares: Double, val newAvg: Double, val avgChange: Double)

    /** What buying for [amount] at [price] does to a holding of [shares] at average cost [avg]. Null for an invalid input. */
    fun addOn(shares: Double, avg: Double, price: Double, amount: Double): AddOn? {
        if (!(price > 0) || !(amount > 0) || shares < 0 || avg < 0 || !price.isFinite() || !amount.isFinite()) return null
        val add = amount / price
        val n = shares + add
        val a = (shares * avg + amount) / n
        return AddOn(add, n, a, if (avg > 0) a - avg else 0.0)
    }

    data class ToTarget(val shares: Double, val amount: Double)

    /**
     * How much to buy at [price] so that the average cost falls (or rises) to [target]. Null when the target
     * does not lie between the current average cost and the price, or the inputs are invalid.
     */
    fun toTargetAvg(shares: Double, avg: Double, price: Double, target: Double): ToTarget? {
        if (!(shares > 0) || !(avg > 0) || !(price > 0) || !(target > 0)) return null
        val denom = target - price
        if (abs(denom) <= 1e-4) return null
        val req = shares * (avg - target) / denom
        if (!(req > 0) || !req.isFinite()) return null
        return ToTarget(req, req * price)
    }

    data class Holding(val symbol: String, val value: Double, val price: Double)

    data class Line(
        val symbol: String, val value: Double, val pct: Double, val target: Double, val targetValue: Double,
        val drift: Double, val trade: Double, val shares: Double, val after: Double,
    )

    data class Plan(val lines: List<Line>, val base: Double, val invest: Double, val left: Double, val targetSum: Double)

    /**
     * Rebalancing to target weights in % (only holdings with a target take part). [money] is new money to
     * invest. [buyOnly]: nothing is sold, the money goes to the most underweight holdings (scaled when it is
     * not enough). Values and [Holding.price] in one currency.
     */
    fun rebalance(holdings: List<Holding>, targets: Map<String, Double>, money: Double = 0.0, buyOnly: Boolean = false): Plan {
        val part = holdings.filter { targets.containsKey(it.symbol.uppercase()) && it.value.isFinite() && it.value >= 0 }
        val tSum = part.sumOf { maxOf(0.0, targets.getValue(it.symbol.uppercase())) }
        val sumV = part.sumOf { it.value }
        val cash = maxOf(0.0, money.takeIf { it.isFinite() } ?: 0.0)
        val base = sumV + cash
        if (part.isEmpty() || base <= 0) return Plan(emptyList(), base, 0.0, cash, tSum)
        val raw = part.map { h ->
            val t = maxOf(0.0, targets.getValue(h.symbol.uppercase()))
            val tv = base * t / 100.0
            Triple(h, t, tv - h.value)
        }
        val trades = if (buyOnly) {
            val short = raw.sumOf { if (it.third > 0) it.third else 0.0 }
            val f = if (short > cash && short > 0) cash / short else 1.0
            raw.map { if (it.third > 0) it.third * f else 0.0 }
        } else raw.map { it.third }
        var net = 0.0
        val lines = raw.mapIndexed { i, (h, t, _) ->
            val trade = trades[i].let { if (abs(it) < 0.005) 0.0 else it }
            net += trade
            Line(h.symbol.uppercase(), h.value, if (sumV > 0) h.value / sumV * 100 else 0.0, t, base * t / 100.0,
                (if (sumV > 0) h.value / sumV * 100 else 0.0) - t, trade, if (h.price > 0) trade / h.price else 0.0, h.value + trade)
        }
        return Plan(lines, base, net, cash - net, tSum)
    }

    /** CSV of a plan for a spreadsheet (German Excel: semicolon, decimal comma). */
    fun planCsv(p: Plan, currency: String): String = buildString {
        append('\uFEFF')
        fun n(v: Double, d: Int = 2) = String.format(java.util.Locale.GERMANY, "%.${d}f", if (v == 0.0) 0.0 else v)
        append("Wert;Aktuell $currency;Anteil %;Ziel %;Abweichung %;Kauf/Verkauf $currency;Stück\r\n")
        p.lines.forEach { append("${it.symbol};${n(it.value)};${n(it.pct, 1)};${n(it.target, 1)};${n(it.drift, 1)};${n(it.trade)};${n(it.shares, 4)}\r\n") }
    }

    fun encodeTargets(m: Map<String, Double>): String =
        kotlinx.serialization.json.buildJsonObject { m.toSortedMap().forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) } }.toString()

    /** { "SAP.DE": 25, ... } in %; entries that are not numbers or not positive are dropped. */
    fun decodeTargets(text: String?): Map<String, Double> {
        val o = text?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it) }.getOrNull() } as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
        return o.mapNotNull { (k, v) ->
            val d = (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 && it <= 100 }
            d?.let { Yahoo.cleanSymbol(k) to it }
        }.filter { it.first.isNotEmpty() }.toMap()
    }
}
