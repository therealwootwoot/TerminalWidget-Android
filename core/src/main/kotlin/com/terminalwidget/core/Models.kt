package com.terminalwidget.core

/** One bar of a chart (epoch seconds, prices in the normalized currency). [ext] = pre/post market. */
data class Bar(
    val time: Long,
    val close: Double,
    val open: Double = close,
    val high: Double = close,
    val low: Double = close,
    val volume: Double = 0.0,
    val ext: Boolean = false,
)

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
    val tp: TradingPeriod? = null,
    val instrumentType: String = "",
    /** ex-dividend events (epoch seconds, amount per share in [currency]) when requested with events=div */
    val dividends: List<Pair<Long, Double>> = emptyList(),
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
    /** RSI-14 and SMA-20 of the hourly regular-session closes (desktop: Rsi14, SmaFastH) */
    val rsi: Double? = null,
    val sma: Double? = null,
    /** latest pre-/after-market price and its session ("PRE"/"POST"), null when none */
    val extPrice: Double? = null,
    val extSession: String = "",
    val tp: TradingPeriod? = null,
    /** today's regular-session open (first regular bar), for the gap */
    val open: Double? = null,
    /** relative volume of today (Volumen x alerts), null when unknown */
    val relVol: Double? = null,
    val source: String = "Yahoo Finance",
    /** Independent reference quotes never trigger alerts. */
    val reference: Boolean = false,
) {
    /** opening gap against the previous close in % (Gap% alerts) */
    val gapPct: Double? get() = open?.let { o -> prevClose?.takeIf { it > 0 && o > 0 }?.let { (o / it - 1) * 100.0 } }
    val extPct: Double? get() = extPrice?.takeIf { price > 0 }?.let { (it - price) / price * 100.0 }
    fun high52DistPct(): Double? = high52?.takeIf { it > 0 }?.let { (price / it - 1) * 100.0 }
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

/**
 * Chart time ranges and bar sizes as in the desktop widget (Get-TimeframeParams, keys 1-6)
 * plus 5 years. [warmup] is the longer range fetched so SMA / RSI / Bollinger start filled
 * (Get-WarmupParams); [days] is how far back the shown window reaches (0 = trading days).
 */
enum class Timeframe(val label: String, val range: String, val interval: String, val warmup: String, val days: Int) {
    D1(tr("1T"), "1d", "2m", "5d", 0),
    D5(tr("5T"), "5d", "15m", "1mo", 0),
    M1("1M", "1mo", "1h", "3mo", 31),
    M3("3M", "3mo", "1d", "1y", 92),
    M6("6M", "6mo", "1d", "2y", 183),
    Y1(tr("1J"), "1y", "1d", "2y", 365),
    Y2(tr("2J"), "2y", "1d", "5y", 731),
    Y3(tr("3J"), "3y", "1wk", "5y", 1096),
    Y5(tr("5J"), "5y", "1wk", "10y", 1826);

    val intraday: Boolean get() = this == D1 || this == D5 || this == M1
    /** trading days shown for the intraday ranges */
    val tradingDays: Int get() = when (this) { D1 -> 1; D5 -> 5; else -> 0 }
}
