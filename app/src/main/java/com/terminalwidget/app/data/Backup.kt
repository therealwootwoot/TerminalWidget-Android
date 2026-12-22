package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import com.terminalwidget.core.Planner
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

    /** Device and day of a backup, for the question before it replaces everything. "" when it does not say (before 1.8). */
    fun origin(text: String): String = runCatching {
        val o = Json.parseToJsonElement(text.trim().removePrefix("\uFEFF")) as JsonObject
        fun s(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
        val day = runCatching { java.time.Instant.parse(s("Created")).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() }.getOrDefault("")
        listOf(com.terminalwidget.core.SyncLog.deviceName(s("Device"), " ").takeIf { s("Device").isNotBlank() }.orEmpty(), com.terminalwidget.core.I18n.date(day))
            .filter { it.isNotBlank() }.joinToString(" · ")
    }.getOrDefault("")

    private fun el(s: String): JsonElement = runCatching { Json.parseToJsonElement(s) }.getOrDefault(JsonNull)

    fun encode(active: Store): String {
        val store = active.of(Store.HOME)
        val o = store.chartOptions
        val snapshot = store.snapshot()
        return buildJsonObject {
            put(MARK, 1)
            put("Created", java.time.Instant.now().toString())
            put("Device", store.deviceName)
            put("Watchlist", el(StateCodec.encodeWatchlist(store.watchlist)))
            put("Watchlists", kotlinx.serialization.json.JsonArray(store.watchlists.map { w ->
                buildJsonObject { put("Id", w.id); put("Name", w.name); put("Symbols", el(StateCodec.encodeWatchlist(store.watchlistOf(w.id)))) }
            }))
            put("ActiveWatchlist", store.activeWatchlist)
            put("WidgetWatchlist", store.widgetWatchlist)
            put("RebalanceTargets", el(Planner.encodeTargets(store.rebalanceTargets)))
            put("Portfolio", el(StateCodec.encodePositions(snapshot.positions)))
            put("Transactions", el(StateCodec.encodeTransactions(snapshot.transactions)))
            put("Alerts", el(StateCodec.encodeAlerts(store.alerts)))
            put("AlertLog", el(StateCodec.encodeLog(store.alertLog)))
            put("Cash", el(StateCodec.encodeCash(store.cash)))
            put("OwnTargets", el(com.terminalwidget.core.TickerMeta.encodeTargets(store.targets)))
            put("Notes", el(com.terminalwidget.core.TickerMeta.encodeNotes(store.notes)))
            put("SavingsPlans", el(SavingsPlans.encode(snapshot.plans)))
            put("Drawings", el(com.terminalwidget.core.Drawings.encode(store.drawings)))
            put("Depots", kotlinx.serialization.json.JsonArray(store.depots.map { ref ->
                val d = store.of(ref.id)
                val part = d.snapshot()
                buildJsonObject {
                    put("Id", ref.id); put("Name", ref.name)
                    put("Portfolio", el(StateCodec.encodePositions(part.positions)))
                    put("Transactions", el(StateCodec.encodeTransactions(part.transactions)))
                    put("SavingsPlans", el(SavingsPlans.encode(part.plans)))
                    put("Cash", el(StateCodec.encodeCash(d.cash)))
                    put("RebalanceTargets", el(Planner.encodeTargets(d.rebalanceTargets)))
                }
            }))
            put("Settings", buildJsonObject {
                put("Currency", store.baseCurrency)
                put("Timeframe", store.timeframe.name)
                put("ChartType", o.type.name)
                put("Volume", o.showVolume); put("Rsi", o.showRsi); put("Sma", o.showSma); put("Vwap", o.showVwap)
                put("Bollinger", o.showBollinger); put("Extended", o.showExtended); put("PrevClose", o.showPrevClose)
                put("LogScale", o.logScale)
                put("Events", o.showEvents)
                put("Macd", o.showMacd)
                put("Ema20", o.showEma)
                put("Drawings", o.showDrawings)
                put("Trades", o.showTrades)
                put("IbkrQueryId", store.ibkrQuery)
                put("IbkrSymbols", JsonObject(store.ibkrSymbols.mapValues { JsonPrimitive(it.value) }))
            })
        }.toString()
    }

    /** Replaces the app data with the backup. Returns a German summary, or null when it cannot be read. */
    fun restore(store: Store, text: String): String? = synchronized(Store.dataLock) {
        restoreLocked(store.of(Store.HOME), text)
    }

    /** The further depots of a backup as ready preference values, or null when one of them would lose data. */
    private fun depots(raw: JsonElement): List<Pair<DepotRef, Map<String, String>>>? {
        val rows = raw as? kotlinx.serialization.json.JsonArray ?: return null
        val out = rows.map { e ->
            val o = e as? JsonObject ?: return null
            fun string(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            val id = string("Id")?.takeIf { it.matches(Regex("[a-z0-9]{1,40}")) } ?: return null
            fun <T> same(key: String, decode: (String) -> T?, encode: (T) -> String): String? =
                runCatching { decode(o[key].toString())?.let(encode) }.getOrNull()?.takeIf { el(it) == o[key] }
            DepotRef(id, string("Name") ?: return null) to mapOf(
                "positions" to (same("Portfolio", StateCodec::decodePositions, StateCodec::encodePositions) ?: return null),
                "transactions" to (same("Transactions", StateCodec::decodeTransactions, StateCodec::encodeTransactions) ?: return null),
                "plans" to (same("SavingsPlans", SavingsPlans::decode, SavingsPlans::encode) ?: return null),
                "cash" to (same("Cash", { StateCodec.decodeCash(it) }, StateCodec::encodeCash) ?: return null),
                "rebalance" to (same("RebalanceTargets", Planner::decodeTargets, Planner::encodeTargets) ?: return null),
            )
        }
        return out.takeIf { l -> l.map { it.first.id }.toSet().size == l.size }
    }

    private fun restoreLocked(store: Store, text: String): String? {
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
        val weights = Planner.decodeTargets(part("RebalanceTargets"))
        if ("RebalanceTargets" in o && el(Planner.encodeTargets(weights)) != o["RebalanceTargets"]) return null
        if ("Watchlist" in o && (wl == null || el(StateCodec.encodeWatchlist(wl)) != o["Watchlist"])) return null
        if ("Alerts" in o && (al == null || al.size != (o["Alerts"] as? kotlinx.serialization.json.JsonArray)?.size)) return null
        if ("Cash" in o && (cash == null || el(StateCodec.encodeCash(cash)) != o["Cash"])) return null
        val lists = o["Watchlists"]?.let { raw ->
            val rows = raw as? kotlinx.serialization.json.JsonArray ?: return null
            val ids = mutableSetOf<String>()
            if (rows.isEmpty()) return null
            rows.map { e ->
                val w = e as? JsonObject ?: return null
                fun string(key: String) = (w[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val id = string("Id") ?: return null
                if (id.isBlank() || id.any { it in "|\r\n" } || !ids.add(id)) return null
                val name = string("Name") ?: return null
                val symbols = StateCodec.decodeWatchlist(w["Symbols"]?.toString()) ?: return null
                if (el(StateCodec.encodeWatchlist(symbols)) != w["Symbols"]) return null
                Triple(id, name, symbols)
            }
        }
        // backups before 1.6 know one depot only: the others then stay as they are
        val depots = o["Depots"]?.let { depots(it) ?: return null }
        if (!store.savePortfolioSnapshot(tx, pos, plans ?: store.savingsPlans)) return null
        if (depots != null) {
            val known = store.depots
            // the next sync lists the depots of the PC again, one missing here comes back
            val edit = store.prefs.edit().remove("cloud.depots.seen")
            known.forEach { store.dropDepot(edit, it.id) }
            edit.putString("depots", store.encodeDepots(depots.map { (ref, _) -> ref.copy(cloudId = known.firstOrNull { it.id == ref.id }?.cloudId) }))
            depots.forEach { (ref, values) -> values.forEach { (k, v) -> edit.putString(Store.depotKey(k, ref.id), v) } }
            if (!edit.commit()) return null
        }
        if (store.prefs.contains("cloud.account")) {
            store.prefs.edit().putBoolean("cloud.review", true)
                .putString("cloud.message", tr("Sicherung geladen. Vor dem Abgleich erneut prüfen.")).apply()
        }
        if (!lists.isNullOrEmpty()) {
            store.watchlists.forEach { store.removeWatchlistData(it.id) }
            store.watchlists = lists.map { WatchlistRef(it.first, it.second) }
            lists.forEach { store.setWatchlistOf(it.first, it.third) }
            (o["ActiveWatchlist"] as? JsonPrimitive)?.content?.let { store.activeWatchlist = it }
            (o["WidgetWatchlist"] as? JsonPrimitive)?.content?.let { store.widgetWatchlist = it }
        } else wl?.let { store.watchlist = it }
        if ("RebalanceTargets" in o) store.rebalanceTargets = weights
        store.plansChecked = ""
        store.plansWaiting = emptyMap()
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
            val d = store.chartOptions
            store.chartOptions = ChartOptions(
                type = str("ChartType")?.let { n -> ChartType.entries.firstOrNull { it.name == n } } ?: d.type,
                showVolume = bool("Volume", d.showVolume), showRsi = bool("Rsi", d.showRsi), showSma = bool("Sma", d.showSma),
                showVwap = bool("Vwap", d.showVwap), showBollinger = bool("Bollinger", d.showBollinger),
                showExtended = bool("Extended", d.showExtended), showPrevClose = bool("PrevClose", d.showPrevClose),
                logScale = bool("LogScale", d.logScale), showEvents = bool("Events", d.showEvents),
                showEma = bool("Ema20", d.showEma), showMacd = bool("Macd", d.showMacd), showDrawings = bool("Drawings", d.showDrawings),
                showTrades = bool("Trades", d.showTrades),
            )
            str("IbkrQueryId")?.let { store.ibkrQuery = it }
            (s["IbkrSymbols"] as? JsonObject)?.let { m -> store.ibkrSymbols = m.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.filterValues { it.isNotEmpty() } }
        }
        return tr("Sicherung geladen: {0} Watchlist-Werte, {1} Positionen, {2} Buchungen, {3} Alarme", wl?.size ?: 0, pos.size, tx.size, al?.size ?: 0) +
            if (depots.isNullOrEmpty()) "" else tr(", {0} Depots", depots.size + 1)
    }
}
