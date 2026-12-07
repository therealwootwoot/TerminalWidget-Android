package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Stores the app state as JSON strings. Positions use the same shape as the
 * desktop portfolio.json, so a file from %LOCALAPPDATA%\TerminalWidget can be
 * imported as is: { "NVDA": { "Shares": 10, "AvgPrice": 95.5, "Currency": "USD", ... } }
 */
object StateCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun parse(text: String) = runCatching { json.parseToJsonElement(text.removePrefix("﻿").trim()) }.getOrNull()

    fun encodeWatchlist(list: List<String>): String = buildJsonArray { list.forEach { add(it) } }.toString()

    fun decodeWatchlist(text: String?): List<String>? {
        val arr = text?.let { parse(it) } as? JsonArray ?: return null
        return arr.mapNotNull { (it as? JsonPrimitive)?.content?.let(Yahoo::cleanSymbol)?.takeIf(String::isNotEmpty) }.distinct()
    }

    fun encodePositions(list: List<Position>): String = buildJsonObject {
        list.forEach { p ->
            put(p.ticker, buildJsonObject {
                put("Shares", p.shares)
                put("AvgPrice", p.avgPrice)
                put("Currency", p.currency)
            })
        }
    }.toString()

    /** Reads the desktop portfolio.json shape. Entries without shares are skipped. */
    fun decodePositions(text: String?): List<Position>? {
        val obj = text?.let { parse(it) } as? JsonObject ?: return null
        return obj.entries.mapNotNull { (ticker, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val shares = o.d("Shares") ?: return@mapNotNull null
            if (shares == 0.0) return@mapNotNull null
            val cur = (o["Currency"] as? JsonPrimitive)?.content?.trim()?.uppercase()
                ?.takeIf { it.length == 3 && it.all(Char::isLetter) } ?: "EUR"
            Position(Yahoo.cleanSymbol(ticker), shares, o.d("AvgPrice") ?: 0.0, cur)
        }
    }

    /** The watchlist from a desktop config.json ("Watchlist": [...]), or null. */
    fun watchlistFromDesktopConfig(text: String): List<String>? {
        val obj = parse(text) as? JsonObject ?: return null
        val wl = obj["Watchlist"] ?: return null
        return decodeWatchlist(wl.toString())
    }

    fun encodeQuotes(quotes: Collection<Quote>): String = buildJsonArray {
        quotes.forEach { q ->
            add(buildJsonObject {
                put("s", q.symbol); put("n", q.name); put("c", q.currency)
                put("p", q.price); q.prevClose?.let { put("pc", it) }
                put("x", q.exchange); put("t", q.time)
                putJsonArray("sp") { q.spark.forEach { add(it) } }
            })
        }
    }.toString()

    fun decodeQuotes(text: String?): List<Quote> {
        val arr = text?.let { parse(it) } as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val s = o.s("s") ?: return@mapNotNull null
            Quote(
                symbol = s, name = o.s("n") ?: s, currency = o.s("c") ?: "USD",
                price = o.d("p") ?: return@mapNotNull null, prevClose = o.d("pc"),
                exchange = o.s("x") ?: "", time = (o["t"] as? JsonPrimitive)?.longOrNull ?: 0,
                spark = (o["sp"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } ?: emptyList(),
            )
        }
    }

    fun encodeFx(fx: FxRates): String = buildJsonObject { fx.asMap().forEach { (k, v) -> put(k, v) } }.toString()

    fun decodeFx(text: String?): FxRates {
        val obj = text?.let { parse(it) } as? JsonObject ?: return FxRates()
        return FxRates(obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.doubleOrNull?.let { k to it } }.toMap())
    }

    private fun JsonObject.d(key: String): Double? = (this[key] as? JsonPrimitive)?.let {
        it.doubleOrNull ?: Fmt.parseDecimal(it.jsonPrimitive.content)
    }
    private fun JsonObject.s(key: String): String? = (this[key] as? JsonPrimitive)?.content
}
