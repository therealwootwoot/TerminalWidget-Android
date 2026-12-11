package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** Own price target per ticker (desktop config.json "OwnTargets": { "NVDA": { "Price": 150, "Currency": "USD" } }). */
data class OwnTarget(val price: Double, val currency: String)

/** Free-text note per ticker (desktop notes.json: { "NVDA": { "Text": "...", "Updated": "yyyy-MM-dd HH:mm" } }). */
data class TickerNote(val text: String, val updated: String)

object TickerMeta {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun parse(text: String?) = text?.let { runCatching { json.parseToJsonElement(it.removePrefix("﻿").trim()) }.getOrNull() }

    fun encodeTargets(m: Map<String, OwnTarget>): String = buildJsonObject {
        m.forEach { (k, t) -> put(k, buildJsonObject { put("Price", t.price); put("Currency", t.currency) }) }
    }.toString()

    /** Accepts the bare map or a whole desktop config.json (then "OwnTargets" is used). Null when neither. */
    fun decodeTargets(text: String?): Map<String, OwnTarget>? {
        val root = parse(text) as? JsonObject ?: return null
        val obj = (root["OwnTargets"] as? JsonObject) ?: if (root.containsKey("Watchlist")) return null else root
        return obj.entries.mapNotNull { (k, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val p = (o["Price"] as? JsonPrimitive)?.let { it.doubleOrNull ?: Fmt.parseDecimal(it.content) }?.takeIf { it > 0 } ?: return@mapNotNull null
            val c = (o["Currency"] as? JsonPrimitive)?.content?.uppercase()?.takeIf { it.length == 3 } ?: "EUR"
            Yahoo.cleanSymbol(k) to OwnTarget(p, c)
        }.toMap()
    }

    fun encodeNotes(m: Map<String, TickerNote>): String = buildJsonObject {
        m.forEach { (k, n) -> put(k, buildJsonObject { put("Text", n.text); put("Updated", n.updated) }) }
    }.toString()

    fun decodeNotes(text: String?): Map<String, TickerNote>? {
        val obj = parse(text) as? JsonObject ?: return null
        return obj.entries.mapNotNull { (k, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val t = (o["Text"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Yahoo.cleanSymbol(k) to TickerNote(t, (o["Updated"] as? JsonPrimitive)?.content ?: "")
        }.toMap()
    }

    /** Distance from the price to the own target in % (positive = target above the price). */
    fun targetDistPct(t: OwnTarget, q: Quote?, fx: FxRates): Double? {
        q ?: return null
        val tp = if (t.currency == q.currency) t.price else fx.convert(t.price, t.currency, q.currency) ?: return null
        return if (q.price > 0) (tp / q.price - 1) * 100 else null
    }

    /** Target in the quote currency (for the chart line), or null. */
    fun targetInQuote(t: OwnTarget, quoteCurrency: String, fx: FxRates): Double? =
        if (t.currency == quoteCurrency) t.price else fx.convert(t.price, t.currency, quoteCurrency)

    /** One line, at most [max] characters (Get-NoteSnippet). */
    fun snippet(text: String, max: Int = 60): String {
        val t = text.replace(Regex("\\s+"), " ").trim()
        return if (t.length <= max) t else t.take(maxOf(1, max - 1)).trimEnd() + "…"
    }
}
