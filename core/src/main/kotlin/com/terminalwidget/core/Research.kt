package com.terminalwidget.core

import kotlinx.serialization.json.*
import java.net.URI
import java.time.*
import java.time.format.DateTimeFormatter

data class Headline(val title: String, val publisher: String, val url: String, val time: Long, val excerpt: String? = null)
data class Contract(val symbol: String, val side: String, val strike: Double, val expiry: Long,
                    val last: Double?, val bid: Double?, val ask: Double?, val time: Long?,
                    val volume: Double? = null, val openInterest: Double? = null)
/** One expiry with its contracts, the other [expiries] on offer and the price of the underlying. */
data class OptionChain(val contracts: List<Contract>, val expiries: List<Long>, val spot: Double?, val currency: String?)
data class Profile(val name: String?, val sector: String?, val industry: String?, val country: String?,
                   val description: String?, val metrics: Map<String, Double>, val currency: String?)
data class ReleaseEvent(val title: String, val instant: Instant)
data class Tone(val label: String, val words: List<String>)

object Research {
    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
    private fun JsonObject.num(name: String): Double? {
        val value = get(name)
        return ((if (value is JsonObject) value["raw"] else value) as? JsonPrimitive)?.doubleOrNull?.takeIf(Double::isFinite)
    }
    private fun root(body: String, key: String) = (Json.parseToJsonElement(body).jsonObject[key] as? JsonObject)
        ?.get("result")?.let { it as? JsonArray }?.firstOrNull() as? JsonObject

    fun headlines(body: String, symbol: String): List<Headline> {
        val items = Json.parseToJsonElement(body).jsonObject["news"] as? JsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val tickers = obj["relatedTickers"] as? JsonArray
            if (tickers != null && tickers.none { it == JsonPrimitive(symbol) }) return@mapNotNull null
            val link = obj.text("link") ?: return@mapNotNull null
            val uri = runCatching { URI(link) }.getOrNull() ?: return@mapNotNull null
            if (uri.scheme != "https" || uri.host == null || uri.userInfo != null) return@mapNotNull null
            val time = obj.num("providerPublishTime")?.toLong()?.takeIf { it > 0 } ?: return@mapNotNull null
            Headline(obj.text("title") ?: return@mapNotNull null, obj.text("publisher") ?: return@mapNotNull null, link, time, obj.text("summary")?.take(1000))
        }.distinctBy { it.url }.sortedByDescending { it.time }
    }

    private val positive = setOf("beats", "gains", "rises", "surges", "upgrades", "profit", "growth", "record", "rally", "steigt", "gewinn")
    private val negative = setOf("misses", "falls", "cuts", "plunges", "downgrades", "loss", "decline", "drops", "slump", "sinkt", "verlust")
    fun tone(title: String): Tone? {
        val tokens = Regex("\\p{L}+").findAll(title.lowercase()).map { it.value }.toList()
        if (tokens.any { it in setOf("not", "no", "never", "nicht", "kein") }) return null
        val hits = tokens.filter { it in positive || it in negative }.distinct()
        if (hits.isEmpty()) return null
        val score = hits.count { it in positive } * 2 - hits.size
        return Tone(when { score > 0 -> tr("positiv"); score < 0 -> tr("negativ"); else -> tr("gemischt") }, hits)
    }

    fun profile(body: String): Profile? {
        val data = root(body, "quoteSummary") ?: return null
        val company = data["assetProfile"] as? JsonObject
        val price = data["price"] as? JsonObject
        val detail = data["summaryDetail"] as? JsonObject
        val financial = data["financialData"] as? JsonObject
        val metrics = buildMap {
            detail?.num("marketCap")?.let { put(tr("Marktkapitalisierung"), it) }
            detail?.num("trailingPE")?.let { put(tr("KGV (TTM)"), it) }
            detail?.num("forwardPE")?.let { put(tr("KGV (Schätzung)"), it) }
            detail?.num("dividendYield")?.let { put(tr("Dividendenrendite %"), it * 100) }
            financial?.num("profitMargins")?.let { put(tr("Gewinnmarge %"), it * 100) }
            financial?.num("returnOnEquity")?.let { put(tr("Eigenkapitalrendite %"), it * 100) }
            financial?.num("revenueGrowth")?.let { put(tr("Umsatzwachstum %"), it * 100) }
        }
        return Profile(price?.text("longName"), company?.text("sector"), company?.text("industry"),
            company?.text("country"), company?.text("longBusinessSummary"), metrics, price?.text("currency"))
    }

    fun optionChain(body: String, symbol: String): OptionChain? {
        val chain = root(body, "optionChain") ?: return null
        if (chain.text("underlyingSymbol") != symbol) return null
        val quote = chain["quote"] as? JsonObject
        return OptionChain(contracts(body, symbol),
            (chain["expirationDates"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.longOrNull }.filter { it > 0 }.distinct().sorted(),
            quote?.num("regularMarketPrice")?.takeIf { it > 0 }, quote?.text("currency"))
    }

    fun contracts(body: String, symbol: String): List<Contract> {
        val chain = root(body, "optionChain") ?: return emptyList()
        if (chain.text("underlyingSymbol") != symbol) return emptyList()
        return (chain["options"] as? JsonArray).orEmpty().flatMap { row ->
            listOf("calls", "puts").flatMap { side ->
                ((row as? JsonObject)?.get(side) as? JsonArray).orEmpty().mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    val id = o.text("contractSymbol") ?: return@mapNotNull null
                    val strike = o.num("strike")?.takeIf { it > 0 } ?: return@mapNotNull null
                    val expiry = o.num("expiration")?.toLong()?.takeIf { it > 0 } ?: return@mapNotNull null
                    Contract(id, if (side == "calls") "Call" else "Put", strike, expiry, o.num("lastPrice"),
                        o.num("bid"), o.num("ask"), o.num("lastTradeDate")?.toLong(),
                        o.num("volume"), o.num("openInterest"))
                }
            }
        }
    }

    /** BLS publishes Eastern local times. Resolve each date with its own DST rules. */
    fun calendar(text: String, now: Instant): List<ReleaseEvent> {
        val lines = text.replace("\r\n", "\n").replace("\n ", "")
        val format = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss")
        return lines.split("BEGIN:VEVENT").drop(1).mapNotNull { block ->
            val fields = block.substringBefore("END:VEVENT").lines()
            val start = fields.firstOrNull { it.startsWith("DTSTART;") || it.startsWith("DTSTART:") } ?: return@mapNotNull null
            val summary = fields.firstOrNull { it.startsWith("SUMMARY:") }?.substringAfter(':')?.replace("\\,", ",")
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val zone = when {
                start.endsWith('Z') -> ZoneOffset.UTC
                start.substringBefore(':') in setOf("DTSTART;TZID=US-Eastern", "DTSTART;TZID=America/New_York") -> ZoneId.of("America/New_York")
                else -> return@mapNotNull null
            }
            val time = runCatching { LocalDateTime.parse(start.substringAfter(':').removeSuffix("Z"), format).atZone(zone).toInstant() }
                .getOrNull() ?: return@mapNotNull null
            if (time < now) null else ReleaseEvent(summary, time)
        }.distinct().sortedBy { it.instant }
    }
}
