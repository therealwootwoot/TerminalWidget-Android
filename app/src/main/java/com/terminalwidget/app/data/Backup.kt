package com.terminalwidget.app.data

import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartType
import com.terminalwidget.core.StateCodec
import com.terminalwidget.core.SavingsPlans
import com.terminalwidget.core.Timeframe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One JSON file with all app data: watchlist, positions, bookings, alerts with history,
 * cash account and settings. The parts use the desktop file formats. The Flex token is
 * never written (it is bound to this phone's Keystore anyway).
 */
object Backup {
    private const val MARK = "TerminalWidgetBackup"

    fun isBackup(text: String): Boolean = text.contains("\"$MARK\"") &&
        runCatching { (Json.parseToJsonElement(text.trim().removePrefix("\uFEFF")) as JsonObject).containsKey(MARK) }.getOrDefault(false)

    private fun el(s: String): JsonElement = runCatching { Json.parseToJsonElement(s) }.getOrDefault(JsonNull)

    fun encode(store: Store): String {
        val o = store.chartOptions
        return buildJsonObject {
            put(MARK, 1)
            put("Created", java.time.Instant.now().toString())
            put("Watchlist", el(StateCodec.encodeWatchlist(store.watchlist)))
            put("Watchlists", kotlinx.serialization.json.JsonArray(store.watchlists.map { w ->
                buildJsonObject { put("Id", w.id); put("Name", w.name); put("Symbols", el(StateCodec.encodeWatchlist(store.watchlistOf(w.id)))) }
            }))
            put("ActiveWatchlist", store.activeWatchlist)
            put("Portfolio", el(StateCodec.encodePositions(store.positions)))
            put("Transactions", el(StateCodec.encodeTransactions(store.transactions)))
            put("Alerts", el(StateCodec.encodeAlerts(store.alerts)))
            put("AlertLog", el(StateCodec.encodeLog(store.alertLog)))
            put("Cash", el(StateCodec.encodeCash(store.cash)))
            put("OwnTargets", el(com.terminalwidget.core.TickerMeta.encodeTargets(store.targets)))
            put("Notes", el(com.terminalwidget.core.TickerMeta.encodeNotes(store.notes)))
            put("SavingsPlans", el(SavingsPlans.encode(store.savingsPlans)))
            put("Drawings", el(com.terminalwidget.core.Drawings.encode(store.drawings)))
            put("Settings", buildJsonObject {
                put("Currency", store.baseCurrency)
                put("Timeframe", store.timeframe.name)
                put("ChartType", o.type.name)
                put("Volume", o.showVolume); put("Rsi", o.showRsi); put("Sma", o.showSma); put("Vwap", o.showVwap)
                put("Bollinger", o.showBollinger); put("Extended", o.showExtended); put("PrevClose", o.showPrevClose)
                put("IbkrQueryId", store.ibkrQuery)
                put("IbkrSymbols", JsonObject(store.ibkrSymbols.mapValues { JsonPrimitive(it.value) }))
            })
        }.toString()
    }

    /** Replaces the app data with the backup. Returns a German summary, or null when it cannot be read. */
    fun restore(store: Store, text: String): String? {
        val o = runCatching { Json.parseToJsonElement(text.trim().removePrefix("\uFEFF")) as JsonObject }.getOrNull() ?: return null
        if (o[MARK] != JsonPrimitive(1)) return null
        fun part(k: String) = o[k]?.takeIf { it !is JsonNull }?.toString()
        val wl = StateCodec.decodeWatchlist(part("Watchlist"))
        val pos = StateCodec.decodePositions(part("Portfolio"))
        val tx = StateCodec.decodeTransactions(part("Transactions"))
        // Desktop import decoders skip malformed rows. A full backup must be lossless
        // before we touch preferences. RC21 did not yet include savings plans.
        if (pos == null || tx == null) return null
        val plans = SavingsPlans.decode(part("SavingsPlans"))
        val valid = runCatching {
            el(StateCodec.encodePositions(pos)) == o["Portfolio"] &&
                el(StateCodec.encodeTransactions(tx)) == o["Transactions"] &&
                ("SavingsPlans" !in o || (plans != null && el(SavingsPlans.encode(plans)) == o["SavingsPlans"]))
        }.getOrDefault(false)
        if (!valid) return null
        val al = StateCodec.decodeAlerts(part("Alerts"))
        val cash = StateCodec.decodeCash(part("Cash"))
        val lists = (o["Watchlists"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull<JsonElement, Triple<String, String, List<String>>> { e ->
            val w = e as? JsonObject ?: return@mapNotNull null
            val id = (w["Id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val name = (w["Name"] as? JsonPrimitive)?.content ?: id
            Triple(id, name, StateCodec.decodeWatchlist(w["Symbols"]?.toString()) ?: emptyList())
        }
        if (!store.savePortfolioSnapshot(tx, pos, plans ?: store.savingsPlans)) return null
        if (!lists.isNullOrEmpty()) {
            store.watchlists.forEach { store.removeWatchlistData(it.id) }
            store.watchlists = lists.map { WatchlistRef(it.first, it.second) }
            lists.forEach { store.setWatchlistOf(it.first, it.third) }
            (o["ActiveWatchlist"] as? JsonPrimitive)?.content?.let { store.activeWatchlist = it }
        } else wl?.let { store.watchlist = it }
        al?.let { store.alerts = it }
        part("AlertLog")?.let { store.alertLog = StateCodec.decodeLog(it) }
        cash?.let { store.cash = it }
        com.terminalwidget.core.TickerMeta.decodeTargets(part("OwnTargets"))?.let { store.targets = it }
        com.terminalwidget.core.TickerMeta.decodeNotes(part("Notes"))?.let { store.notes = it }
        com.terminalwidget.core.Drawings.decode(part("Drawings"))?.let { store.drawings = it }
        (o["Settings"] as? JsonObject)?.let { s ->
            fun str(k: String) = (s[k] as? JsonPrimitive)?.content
            fun bool(k: String, d: Boolean) = (s[k] as? JsonPrimitive)?.booleanOrNull ?: d
            str("Currency")?.takeIf { it.length == 3 }?.let { store.baseCurrency = it }
            str("Timeframe")?.let { n -> Timeframe.entries.firstOrNull { it.name == n } }?.let { store.timeframe = it }
            val d = ChartOptions()
            store.chartOptions = ChartOptions(
                type = str("ChartType")?.let { n -> ChartType.entries.firstOrNull { it.name == n } } ?: d.type,
                showVolume = bool("Volume", d.showVolume), showRsi = bool("Rsi", d.showRsi), showSma = bool("Sma", d.showSma),
                showVwap = bool("Vwap", d.showVwap), showBollinger = bool("Bollinger", d.showBollinger),
                showExtended = bool("Extended", d.showExtended), showPrevClose = bool("PrevClose", d.showPrevClose),
            )
            str("IbkrQueryId")?.let { store.ibkrQuery = it }
            (s["IbkrSymbols"] as? JsonObject)?.let { m -> store.ibkrSymbols = m.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.filterValues { it.isNotEmpty() } }
        }
        return "Sicherung geladen: ${wl?.size ?: 0} Watchlist-Werte, ${pos.size} Positionen, ${tx.size} Buchungen, ${al?.size ?: 0} Alarme"
    }
}
