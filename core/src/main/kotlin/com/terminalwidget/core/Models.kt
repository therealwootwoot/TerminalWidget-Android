package com.terminalwidget.core

/** One price point of a chart (epoch seconds, close in the normalized currency). */
data class Bar(val time: Long, val close: Double)

/**
 * A parsed Yahoo chart response. Prices are already normalized (GBp -> GBP etc.).
 * [prevClose] is the previous session close for range=1d, otherwise the close
 * before the start of the range (Yahoo's chartPreviousClose).
 */
data class ChartSeries(
    val symbol: String,
    val name: String,
    val currency: String,
    val exchange: String,
    val price: Double,
    val prevClose: Double?,
    val marketTime: Long,
    val gmtOffset: Int,
    val bars: List<Bar>,
    val high52: Double? = null,
    val low52: Double? = null,
)

/** The latest quote of one symbol, plus a small intraday sparkline. */
data class Quote(
    val symbol: String,
    val name: String,
    val currency: String,
    val price: Double,
    val prevClose: Double?,
    val exchange: String = "",
    val time: Long = 0,
    val spark: List<Double> = emptyList(),
    val high52: Double? = null,
    val low52: Double? = null,
) {
    val change: Double? get() = prevClose?.takeIf { it > 0 }?.let { price - it }
    val changePct: Double? get() = prevClose?.takeIf { it > 0 }?.let { (price - it) / it * 100.0 }
}

data class SearchHit(val symbol: String, val name: String, val exchange: String, val type: String)

/** A holding, same fields as the desktop portfolio.json (AvgPrice is in [currency]). */
data class Position(
    val ticker: String,
    val shares: Double,
    val avgPrice: Double,
    val currency: String = "EUR",
)

/** Chart time ranges, as in the desktop widget (1-6) plus 5 years. */
enum class Timeframe(val label: String, val range: String, val interval: String) {
    D1("1T", "1d", "5m"),
    D5("5T", "5d", "15m"),
    M1("1M", "1mo", "1d"),
    M3("3M", "3mo", "1d"),
    M6("6M", "6mo", "1d"),
    Y1("1J", "1y", "1d"),
    Y5("5J", "5y", "1wk");

    val intraday: Boolean get() = this == D1 || this == D5
}
