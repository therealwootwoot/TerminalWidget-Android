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

    fun chartUrl(symbol: String, range: String, interval: String, prePost: Boolean = false): String =
        "$BASE/v8/finance/chart/${encodeSymbol(symbol)}?interval=$interval&range=$range" + (if (prePost) "&includePrePost=true" else "")

    /** Chart request with the warm-up range (extra bars only feed the indicators). */
    fun chartUrl(symbol: String, tf: Timeframe, extended: Boolean = true): String =
        chartUrl(symbol, tf.warmup, tf.interval, prePost = extended && (tf == Timeframe.D1 || tf == Timeframe.D5)) + "&events=div"

    /**
     * Same request as the desktop quote (5 days, hourly, with pre/post market): price,
     * session day change, 5D sparkline, RSI/SMA (1h) and the extended-hours quote.
     */
    fun quoteUrl(symbol: String): String = chartUrl(symbol, "5d", "1h", prePost = true)

    fun searchUrl(query: String): String =
        "$BASE/v1/finance/search?q=${URLEncoder.encode(query.trim(), "UTF-8")}&quotesCount=10&newsCount=0"

    fun parseTradingPeriod(meta: JsonObject): TradingPeriod? {
        val ctp = meta["currentTradingPeriod"] as? JsonObject ?: return null
        val reg = ctp["regular"] as? JsonObject ?: return null
        val regS = reg.num("start")?.toLong() ?: return null
        val regE = reg.num("end")?.toLong() ?: return null
        val preS = (ctp["pre"] as? JsonObject)?.num("start")?.toLong()?.takeIf { it > 0 } ?: regS
        val postE = (ctp["post"] as? JsonObject)?.num("end")?.toLong()?.takeIf { it > 0 } ?: regE
        val off = (meta["gmtoffset"] as? JsonPrimitive)?.intOrNull ?: reg.num("gmtoffset")?.toInt() ?: 0
        val is247 = (regE - regS) >= 86_000 || meta.str("instrumentType") == "CRYPTOCURRENCY"
        return TradingPeriod(regS, regE, preS, postE, off, is247, meta.str("exchangeTimezoneName") ?: "")
    }

    fun parseChart(body: String): ChartSeries? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return null
        val result = root.obj("chart")?.arr("result")?.firstOrNull() as? JsonObject ?: return null
        return parseResult(result)
    }

    internal fun parseResult(result: JsonObject): ChartSeries? {
        val meta = result.obj("meta") ?: return null
        val symbol = meta.str("symbol")?.uppercase() ?: return null
        val (unit, currency) = Currency.normalize(meta.str("currency"))
        val rawPrice = meta.num("regularMarketPrice")
        val tp = parseTradingPeriod(meta)

        val times = result.arr("timestamp")?.map { (it as? JsonPrimitive)?.longOrNull } ?: emptyList()
        val q = result.obj("indicators")?.arr("quote")?.firstOrNull() as? JsonObject
        fun col(name: String): List<Double?> =
            q?.arr(name)?.map { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.doubleOrNull } ?: emptyList()
        val closes = col("close")
        val opens = col("open")
        val highs = col("high")
        val lows = col("low")
        val vols = col("volume")
        val bars = ArrayList<Bar>()
        for (i in 0 until minOf(times.size, closes.size)) {
            val t = times[i] ?: continue
            val c = closes[i] ?: continue
            if (c <= 0) continue
            val o = opens.getOrNull(i)?.takeIf { it > 0 } ?: c
            val h = highs.getOrNull(i)?.takeIf { it > 0 } ?: maxOf(o, c)
            val l = lows.getOrNull(i)?.takeIf { it > 0 } ?: minOf(o, c)
            bars.add(
                Bar(
                    time = t, close = c * unit, open = o * unit, high = maxOf(h, o, c) * unit, low = minOf(l, o, c) * unit,
                    volume = vols.getOrNull(i) ?: 0.0, ext = tp != null && tp.session(t) != "R",
                ),
            )
        }
        val price = (rawPrice?.takeIf { it > 0 }?.times(unit)) ?: bars.lastOrNull()?.close ?: return null
        val prev = (meta.num("chartPreviousClose") ?: meta.num("previousClose"))?.takeIf { it > 0 }?.times(unit)
        val name = meta.str("shortName") ?: meta.str("longName") ?: symbol
        val divs = ((result["events"] as? JsonObject)?.get("dividends") as? JsonObject)?.values?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val t = o.num("date")?.toLong() ?: return@mapNotNull null
            val a = o.num("amount")?.takeIf { it > 0 } ?: return@mapNotNull null
            t to a * unit
        }?.sortedBy { it.first } ?: emptyList()
        return ChartSeries(
            symbol = symbol,
            name = name,
            currency = currency,
            exchange = meta.str("fullExchangeName") ?: meta.str("exchangeName") ?: "",
            price = price,
            prevClose = prev,
            marketTime = meta.num("regularMarketTime")?.toLong() ?: bars.lastOrNull()?.time ?: 0L,
            gmtOffset = (meta["gmtoffset"] as? JsonPrimitive)?.intOrNull ?: 0,
            bars = bars,
            high52 = meta.num("fiftyTwoWeekHigh")?.takeIf { it > 0 }?.times(unit),
            low52 = meta.num("fiftyTwoWeekLow")?.takeIf { it > 0 }?.times(unit),
            tp = tp,
            instrumentType = meta.str("instrumentType") ?: "",
            dividends = divs,
        )
    }

    /** A quote from the 5d/1h/pre-post response (Update-QuoteFromResult). */
    fun parseQuote(body: String): Quote? = parseChart(body)?.toQuote()

    /**
     * Previous session close from intraday bars: the last regular close whose exchange
     * day is before the day of the newest regular bar (Get-SessionPrevClose). Null when
     * the bars hold only one day.
     */
    fun sessionPrevClose(s: ChartSeries): Double? {
        val reg = s.bars.filterNot { it.ext }
        val last = reg.lastOrNull() ?: return null
        val day = { b: Bar -> s.tp?.day(b.time) ?: Math.floorDiv(b.time + s.gmtOffset, 86_400L) }
        val lastDay = day(last)
        return reg.lastOrNull { day(it) < lastDay }?.close
    }

    fun ChartSeries.toQuote(): Quote {
        val reg = bars.filterNot { it.ext }.map { it.close }.toMutableList()
        if (reg.isEmpty() || kotlin.math.abs(reg.last() - price) > 1e-5) reg.add(price)
        val prev = sessionPrevClose(this) ?: prevClose
        val newest = bars.lastOrNull()
        val regBars = bars.filterNot { it.ext }
        val dayOf = { b: Bar -> tp?.day(b.time) ?: Math.floorDiv(b.time + gmtOffset, 86_400L) }
        val open = regBars.lastOrNull()?.let { last -> val d = dayOf(last); regBars.firstOrNull { dayOf(it) == d }?.open }
        val ext = if (tp != null && (tp.hasPre || tp.hasPost) && newest != null && newest.ext) newest else null
        return Quote(
            symbol = symbol,
            name = name,
            currency = currency,
            price = price,
            prevClose = prev,
            exchange = exchange,
            time = marketTime,
            spark = Sparkline.downsample(reg, 60),
            high52 = high52,
            low52 = low52,
            rsi = Indicators.lastValid(Indicators.rsi(reg, 14)),
            sma = Indicators.lastValid(Indicators.sma(reg, 20)),
            extPrice = ext?.close,
            extSession = ext?.let { tp?.session(it.time) } ?: "",
            tp = tp,
            open = open,
            relVol = Alerts.relativeVolume(regBars.map { it.time }, regBars.map { it.volume }, tp?.gmtOffset ?: gmtOffset),
        )
    }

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
