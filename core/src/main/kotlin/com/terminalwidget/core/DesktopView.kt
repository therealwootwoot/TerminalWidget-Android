package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** [positions] is null when the file cannot be read. */
data class DesktopDepot(val id: String, val name: String, val positions: List<Position>?, val bookings: Int)
data class DesktopFill(val time: String, val symbol: String, val side: String, val qty: Double, val price: Double, val pnl: Double?)
data class DesktopVariant(
    val id: String, val name: String, val enabled: Boolean, val book: PaperEngine.Book, val pending: Int, val lastFills: List<DesktopFill>,
)
/** [variants] is null when the account exists but cannot be read, empty when it was never started. */
data class DesktopSimulator(val label: String, val status: String, val variants: List<DesktopVariant>?)

/**
 * Read-only view of what else the desktop keeps in the shared snapshot: every depot and both
 * simulators. Nothing here is ever merged into the phone's data or written back.
 */
data class DesktopView(val revision: Revision, val depots: List<DesktopDepot>, val simulators: List<DesktopSimulator>) {
    val symbols: Set<String> get() = (depots.flatMap { d -> d.positions.orEmpty().map { it.ticker } } +
        simulators.flatMap { s -> s.variants.orEmpty().flatMap { v -> v.book.positions.map { it.symbol } } }).toSet()

    companion object {
        fun read(text: String, revision: Revision): DesktopView {
            val (settings, files) = WidgetDocument.envelope(text, revision)
            fun raw(name: String) = (files[name] as? JsonPrimitive)?.contentOrNull
            fun depot(id: String, name: String, folder: String): DesktopDepot {
                val text = raw("${folder}portfolio.json")
                return DesktopDepot(id, name, if (text == null) emptyList() else StateCodec.decodePositions(text),
                    StateCodec.decodeTransactions(raw("${folder}transactions.json"))?.size ?: 0)
            }
            val main = (settings["MainDepotName"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: tr("Hauptdepot")
            val depots = listOf(depot("main", main, "")) + settings.getValue("Depots").jsonArray.map {
                val id = it.jsonObject.getValue("Id").jsonPrimitive.content
                depot(id, it.jsonObject.text("Name").ifBlank { id }, "depots/$id/")
            }
            return DesktopView(revision, depots, listOf(
                simulator(tr("Tagesbot"), "Bot", raw("bot/state.json"), settings),
                simulator("Intraday-Bot", "Id", raw("intraday/state.json"), settings),
            ))
        }

        private fun simulator(label: String, prefix: String, text: String?, settings: JsonObject): DesktopSimulator {
            fun on(key: String) = (settings[prefix + key] as? JsonPrimitive)?.booleanOrNull == true
            val status = when {
                on("Kill") -> tr("Not-Aus")
                !on("Enabled") -> tr("Aus")
                on("Paused") -> tr("Pausiert")
                else -> tr("Läuft")
            }
            if (text == null) return DesktopSimulator(label, status, emptyList())
            return DesktopSimulator(label, status, runCatching {
                rows(Json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject["Variants"]).map(::variant)
            }.getOrNull())
        }

        private fun variant(v: JsonObject): DesktopVariant {
            val book = v.getValue("Book").jsonObject
            val fills = rows(book["Fills"])
            return DesktopVariant(
                v.text("Id"), v.text("Name").ifBlank { v.text("Id") }, (v["Enabled"] as? JsonPrimitive)?.booleanOrNull == true,
                PaperEngine.Book(book.number("Start"), book.number("Cash"),
                    rows(book["Positions"]).map { PaperEngine.Position(it.getValue("Symbol").jsonPrimitive.content, it.number("Shares"), it.number("Avg")) },
                    book.optional("TotalFees") ?: fills.sumOf { it.optional("Fee") ?: 0.0 }, book.optional("Financing") ?: 0.0),
                rows(v["Pending"]).size,
                fills.takeLast(5).asReversed().map {
                    DesktopFill(it.text("Time").ifBlank { it.text("Date") }, it.text("Symbol"), it.text("Side"), it.number("Qty"), it.number("Price"), it.optional("Pnl"))
                },
            )
        }

        /** PowerShell can write a list with one entry as a bare object, and null entries. */
        private fun rows(e: JsonElement?): List<JsonObject> = when (e) {
            null, JsonNull -> emptyList()
            is JsonArray -> e.filter { it !is JsonNull }.map { it.jsonObject }
            else -> listOf(e.jsonObject)
        }
        private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        private fun JsonObject.optional(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
        /** A missing amount must not look like zero: the whole account is then shown as unreadable. */
        private fun JsonObject.number(key: String) = requireNotNull(optional(key)) { key }
    }
}
