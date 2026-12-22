package com.terminalwidget.core

/** Quick filters over the quotes of a watchlist (no extra requests: RSI, 52W range, change and volume are in the quotes). */
object Screener {
    val PRESETS = listOf(
        "" to tr("Alle"),
        "oversold" to "RSI < 30",
        "overbought" to "RSI > 70",
        "high52" to tr("Nahe 52W-Hoch"),
        "low52" to tr("Nahe 52W-Tief"),
        "up3" to tr("Tag ≥ +3 %"),
        "down3" to tr("Tag ≤ −3 %"),
        "vol" to tr("Volumen ≥ 2x"),
    )

    fun matches(key: String, q: Quote): Boolean = when (key) {
        "oversold" -> q.rsi?.let { it < 30 } == true
        "overbought" -> q.rsi?.let { it > 70 } == true
        "high52" -> q.high52DistPct()?.let { it >= -5 } == true
        "low52" -> q.low52?.takeIf { it > 0 }?.let { q.price / it - 1 <= 0.05 } == true
        "up3" -> q.changePct?.let { it >= 3 } == true
        "down3" -> q.changePct?.let { it <= -3 } == true
        "vol" -> q.relVol?.let { it >= 2 } == true
        else -> true
    }

    /** Symbols of [order] that pass the filter; a symbol without a quote never passes a real filter. */
    fun filter(key: String, order: List<String>, quotes: Map<String, Quote>): List<String> =
        if (key.isEmpty()) order else order.filter { s -> quotes[s]?.let { matches(key, it) } == true }
}
