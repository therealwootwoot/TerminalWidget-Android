package com.terminalwidget.core

/** Trading costs of one year: fees, turnover and the share fees take of it. Amounts in the base currency. */
object Costs {
    data class Report(
        val year: Int, val trades: Int, val fees: Double, val turnover: Double,
        /** fees / turnover in percent, 0 when nothing was traded */
        val feePct: Double,
        val avgFee: Double,
        /** biggest fee payers: ticker, trades, fees */
        val byTicker: List<Triple<String, Int, Double>>,
        /** fees per broker label (blank broker = "ohne Broker") */
        val byBroker: List<Pair<String, Double>>,
        /** trades whose fee is at least 1 % of their value: ticker, date, percent */
        val expensive: List<Triple<String, String, Double>>,
    )

    fun report(transactions: List<Transaction>, year: Int, conv: (Double, String, String) -> Double): Report {
        val key = year.toString()
        val trades = transactions.filter { it.isTrade && it.date.startsWith(key) && it.shares > 0 && it.price > 0 }
        fun cur(t: Transaction) = t.currency.uppercase().ifBlank { "EUR" }
        val fee = { t: Transaction -> conv(t.fee, cur(t), t.date) }
        val value = { t: Transaction -> conv(t.shares * t.price, cur(t), t.date) }
        val fees = trades.sumOf(fee)
        val turnover = trades.sumOf(value)
        val byTicker = trades.groupBy { it.ticker.uppercase() }
            .map { (s, l) -> Triple(s, l.size, l.sumOf(fee)) }.filter { it.third > 0 }.sortedByDescending { it.third }
        val byBroker = trades.groupBy { it.broker.ifBlank { tr("ohne Broker") } }
            .map { (b, l) -> b to l.sumOf(fee) }.filter { it.second > 0 }.sortedByDescending { it.second }
        val expensive = trades.filter { value(it) > 0 && fee(it) / value(it) >= 0.01 }
            .map { Triple(it.ticker.uppercase(), it.date, fee(it) / value(it) * 100) }.sortedByDescending { it.third }
        return Report(year, trades.size, fees, turnover, if (turnover > 0) fees / turnover * 100 else 0.0,
            if (trades.isNotEmpty()) fees / trades.size else 0.0, byTicker, byBroker, expensive)
    }
}
