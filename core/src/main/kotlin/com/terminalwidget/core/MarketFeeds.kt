package com.terminalwidget.core

import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** A partial reply contains only observations actually returned by the provider. */
fun interface QuoteProvider {
    suspend fun fetch(symbols: List<String>): Map<String, Quote>
}

class QuoteChain(private val sources: List<QuoteProvider>) : QuoteProvider {
    override suspend fun fetch(symbols: List<String>): Map<String, Quote> {
        val missing = symbols.toMutableSet()
        val output = linkedMapOf<String, Quote>()
        for (provider in sources) {
            if (missing.isEmpty()) break
            for ((key, quote) in provider.fetch(missing.toList())) {
                if (key == quote.symbol && quote.price.isFinite() && quote.price > 0 && missing.remove(key)) {
                    output[key] = quote
                }
            }
        }
        return output
    }
}

object FeedParser {
    fun yahooBatch(text: String): Map<String, Quote> {
        val rows = Json.parseToJsonElement(text).jsonObject["spark"]?.jsonObject?.get("result") as? JsonArray
        return rows.orEmpty().mapNotNull { item ->
            runCatching {
                val row = item.jsonObject
                val symbol = row.getValue("symbol").jsonPrimitive.content.uppercase()
                val response = row.getValue("response").jsonArray.single().jsonObject
                val chart = Yahoo.parseResult(response) ?: return@runCatching null
                if (chart.symbol != symbol) return@runCatching null
                // Spark has only closing prices. Never derive an open, volume or a gap from them.
                val q = with(Yahoo) { chart.toQuote() }
                symbol to q.copy(prevClose = Yahoo.sessionPrevClose(chart), open = null, relVol = null)
            }.getOrNull()
        }.toMap()
    }

    fun referenceRates(text: String, base: String): Map<String, Quote> {
        val root = Json.parseToJsonElement(text).jsonObject
        require(root.getValue("base").jsonPrimitive.content == base)
        val day = LocalDate.parse(root.getValue("date").jsonPrimitive.content)
        val time = day.atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        return root.getValue("rates").jsonObject.mapNotNull { (currency, v) ->
            val price = v.jsonPrimitive.doubleOrNull?.takeIf { it.isFinite() && it > 0 } ?: return@mapNotNull null
            val symbol = "$base$currency=X"
            symbol to Quote(symbol, "$base/$currency", currency, price, null, time = time, source = "Frankfurter", reference = true)
        }.toMap()
    }

    fun coinbase(text: String, symbol: String): Quote? {
        val root = Json.parseToJsonElement(text).jsonObject
        val price = root["price"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() && it > 0 } ?: return null
        val time = Instant.parse(root.getValue("time").jsonPrimitive.content).epochSecond
        return Quote(symbol, symbol, symbol.substringAfter('-'), price, null, time = time, source = "Coinbase", reference = true)
    }

    fun retryDelaySeconds(header: String?, attempts: Int): Long =
        (header?.toLongOrNull() ?: (60L shl attempts.coerceIn(0, 5))).coerceIn(30, 3600)
}

enum class QuoteAge { UNKNOWN, RECENT, DELAYED, OLD, REFERENCE }

fun Quote.age(now: Long): QuoteAge = when {
    time <= 0 || time > now + 60 -> QuoteAge.UNKNOWN
    now - time > 86_400 -> QuoteAge.OLD
    reference -> QuoteAge.REFERENCE
    now - time > 900 -> QuoteAge.DELAYED
    else -> QuoteAge.RECENT
}
