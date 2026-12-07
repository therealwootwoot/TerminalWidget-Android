package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

/** URLs and response parsing for Yahoo Finance (same endpoints as the desktop widget). */
object Yahoo {
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Mobile"
    private const val BASE = "https://query1.finance.yahoo.com"
    private val QUOTE_TYPES = setOf("EQUITY", "ETF", "INDEX", "CRYPTOCURRENCY", "CURRENCY", "MUTUALFUND", "FUTURE")
    private val json = Json { ignoreUnknownKeys = true }

    /** Encodes ^ & / etc. but keeps "=" (FX symbols like EURUSD=X), like Get-ChartUrl. */
    fun encodeSymbol(symbol: String): String =
        URLEncoder.encode(symbol.trim(), "UTF-8").replace("+", "%20").replace("%3D", "=")

    fun chartUrl(symbol: String, range: String, interval: String): String =
        "$BASE/v8/finance/chart/${encodeSymbol(symbol)}?interval=$interval&range=$range"

    fun chartUrl(symbol: String, tf: Timeframe): String = chartUrl(symbol, tf.range, tf.interval)

    /** One call per symbol gives price, previous close and an intraday sparkline. */
    fun quoteUrl(symbol: String): String = chartUrl(symbol, "1d", "5m")

    fun searchUrl(query: String): String =
        "$BASE/v1/finance/search?q=${URLEncoder.encode(query.trim(), "UTF-8")}&quotesCount=10&newsCount=0"

    fun parseChart(body: String): ChartSeries? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return null
        val result = root.obj("chart")?.arr("result")?.firstOrNull() as? JsonObject ?: return null
        val meta = result.obj("meta") ?: return null
        val symbol = meta.str("symbol")?.uppercase() ?: return null
        val (unit, currency) = Currency.normalize(meta.str("currency"))
        val rawPrice = meta.num("regularMarketPrice")

        val times = result.arr("timestamp")?.map { (it as? JsonPrimitive)?.longOrNull } ?: emptyList()
        val closes = result.obj("indicators")?.arr("quote")?.firstOrNull()
            ?.let { it as? JsonObject }?.arr("close")
            ?.map { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.doubleOrNull } ?: emptyList()
        val bars = ArrayList<Bar>()
        for (i in 0 until minOf(times.size, closes.size)) {
            val t = times[i] ?: continue
            val c = closes[i] ?: continue
            if (c > 0) bars.add(Bar(t, c * unit))
        }
        val price = (rawPrice?.takeIf { it > 0 }?.times(unit)) ?: bars.lastOrNull()?.close ?: return null
        val prev = (meta.num("chartPreviousClose") ?: meta.num("previousClose"))?.takeIf { it > 0 }?.times(unit)
        val name = meta.str("shortName") ?: meta.str("longName") ?: symbol
        return ChartSeries(
            symbol = symbol,
            name = name,
            currency = currency,
            exchange = meta.str("exchangeName") ?: meta.str("fullExchangeName") ?: "",
            price = price,
            prevClose = prev,
            marketTime = meta.num("regularMarketTime")?.toLong() ?: bars.lastOrNull()?.time ?: 0L,
            gmtOffset = (meta["gmtoffset"] as? JsonPrimitive)?.intOrNull ?: 0,
            bars = bars,
            high52 = meta.num("fiftyTwoWeekHigh")?.takeIf { it > 0 }?.times(unit),
            low52 = meta.num("fiftyTwoWeekLow")?.takeIf { it > 0 }?.times(unit),
        )
    }

    /** A quote from a range=1d chart response (chartPreviousClose is yesterday's close there). */
    fun parseQuote(body: String): Quote? = parseChart(body)?.toQuote()

    fun ChartSeries.toQuote(): Quote = Quote(
        symbol = symbol,
        name = name,
        currency = currency,
        price = price,
        prevClose = prevClose,
        exchange = exchange,
        time = marketTime,
        spark = Sparkline.downsample(bars.map { it.close }, 40),
        high52 = high52,
        low52 = low52,
    )

    fun parseSearch(body: String): List<SearchHit> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
        val quotes = root.arr("quotes") ?: return emptyList()
        return quotes.mapNotNull { el ->
            val q = el as? JsonObject ?: return@mapNotNull null
            val sym = q.str("symbol") ?: return@mapNotNull null
            val type = q.str("quoteType") ?: ""
            if (type !in QUOTE_TYPES) return@mapNotNull null
            SearchHit(
                symbol = sym.uppercase(),
                name = q.str("shortname") ?: q.str("longname") ?: sym,
                exchange = q.str("exchDisp") ?: q.str("exchange") ?: "",
                type = type,
            )
        }
    }

    /** Cleans a typed symbol (trim, upper case, no spaces inside). */
    fun cleanSymbol(raw: String): String = raw.trim().uppercase().replace(" ", "")

    private fun JsonElement.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}

object Sparkline {
    /** Keeps at most [max] points, always including the last one. */
    fun downsample(values: List<Double>, max: Int): List<Double> {
        if (values.size <= max || max < 2) return values
        val step = (values.size - 1).toDouble() / (max - 1)
        return List(max) { i -> values[Math.round(i * step).toInt().coerceAtMost(values.size - 1)] }
    }
}
