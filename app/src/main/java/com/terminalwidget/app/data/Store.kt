package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import com.terminalwidget.core.Dataset
import com.terminalwidget.core.Alert
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartType
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec

data class WatchlistRef(val id: String, val name: String)

/** A further depot. [cloudId] is its id on the PC, null = only on this phone. */
data class DepotRef(val id: String, val name: String, val cloudId: String? = null)

/**
 * Persists the app state in the [Database] (JSON via :core StateCodec).
 * Positions, bookings, cash, savings plans and target weights belong to one [depot] ("" = main depot, stored
 * under the keys used before 1.6). Everything else is shared by all depots.
 */
class Store(context: Context, val depot: String = HOME) : com.terminalwidget.core.PortfolioRepository {
    private val app = context.applicationContext

    /** Key of a value that belongs to the depot. */
    private fun own(key: String) = depotKey(key, depot)

    /** This store for another depot. */
    fun of(id: String) = if (id == depot) this else Store(app, id)

    /** All depots besides the main one, in display order. */
    var depots: List<DepotRef>
        get() = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(prefs.getString("depots", "[]")!!).let { it as kotlinx.serialization.json.JsonArray }.map { e ->
                fun s(k: String) = ((e as kotlinx.serialization.json.JsonObject)[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                DepotRef(s("Id")!!, s("Name")!!, s("CloudId"))
            }
        }.getOrDefault(emptyList())
        set(v) = synchronized(dataLock) { prefs.edit().putString("depots", encodeDepots(v)).apply() }

    internal fun encodeDepots(v: List<DepotRef>) = kotlinx.serialization.json.JsonArray(v.map { d ->
        kotlinx.serialization.json.JsonObject(listOfNotNull("Id" to d.id, "Name" to d.name, d.cloudId?.let { "CloudId" to it })
            .associate { it.first to kotlinx.serialization.json.JsonPrimitive(it.second) })
    }).toString()

    /** Name of the main depot, as on the PC once synced. */
    var homeName: String
        get() = prefs.getString("depot_home_name", null)?.takeIf { it.isNotBlank() } ?: tr("Hauptdepot")
        set(v) = prefs.edit().putString("depot_home_name", v).apply()

    /** The depot the app shows. Widgets, reports and depot alerts always use the main depot. */
    var activeDepot: String
        get() = prefs.getString("depot_active", HOME)!!.takeIf { id -> depots.any { it.id == id } } ?: HOME
        set(v) = prefs.edit().putString("depot_active", v).apply()

    /** Depot that receives IBKR imports. */
    var ibkrDepot: String
        get() = prefs.getString("ibkr_depot", HOME)!!.takeIf { id -> depots.any { it.id == id } } ?: HOME
        set(v) = prefs.edit().putString("ibkr_depot", v).apply()

    /** One store per depot, the main depot first. */
    fun everyDepot(): List<Store> = (listOf(HOME) + depots.map { it.id }).map(::of)

    /** Names of the further depots with edits that have not reached the cloud. */
    fun pendingDepots(): List<String> = depots.filter { d ->
        d.cloudId != null && com.terminalwidget.core.DEPOT_DATASETS.any { prefs.getBoolean("cloud.depot.${d.id}.pending.$it", false) }
    }.map { it.name }

    /** True once the depot has been synced: from then on the PC decides about its name and removal. */
    fun depotSynced(id: String): Boolean = prefs.contains("cloud.depot.$id.revision")

    /** Removes a further depot with its data and sync state. Returns what is needed to bring it back. */
    fun removeDepot(id: String): () -> Unit = synchronized(dataLock) {
        val list = depots
        val ref = list.first { it.id == id }
        val kept = DEPOT_KEYS.mapNotNull { k -> prefs.getString(depotKey(k, id), null)?.let { depotKey(k, id) to it } }
        val edit = prefs.edit().putString("depots", encodeDepots(list - ref))
        dropDepot(edit, id)
        edit.apply()
        return {
            synchronized(dataLock) {
                if (depots.none { it.id == id }) {
                    val back = prefs.edit().putString("depots", encodeDepots(depots.toMutableList().apply { add(minOf(list.indexOf(ref), size), ref) }))
                    kept.forEach { (k, v) -> back.putString(k, v) }
                    back.apply()
                }
            }
        }
    }

    internal fun dropDepot(edit: android.content.SharedPreferences.Editor, id: String) {
        DEPOT_KEYS.forEach { edit.remove(depotKey(it, id)) }
        forgetDepotSync(edit, id)
    }

    internal fun forgetDepotSync(edit: android.content.SharedPreferences.Editor, id: String) {
        prefs.all.keys.filter { it.startsWith("cloud.depot.$id.") }.forEach { edit.remove(it) }
    }

    override fun snapshot() = com.terminalwidget.core.PortfolioSnapshot(transactions, positions, savingsPlans)

    internal val prefs = Database.of(app)

    /** Null while the data still lives in the preferences of 1.6. */
    internal val database: Database? get() = prefs as? Database

    /** Decodes a stored value once, until it changes. The decoded values are immutable. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> decoded(key: String, decode: (String?) -> T): T {
        val raw = prefs.getString(key, null) ?: return decode(null)
        cache[key]?.let { (text, value) -> if (text === raw) return value as T }
        return decode(raw).also { cache[key] = raw to it }
    }

    // Coalesce edits by dataset. The preference value itself is the durable queue payload.
    private fun android.content.SharedPreferences.Editor.queue(dataset: Dataset) = this.also { editor ->
        if (!prefs.contains("cloud.account")) return@also
        editor.putBoolean(
            if (depot != HOME && dataset in com.terminalwidget.core.DEPOT_DATASETS) "cloud.depot.$depot.pending.$dataset" else "cloud.pending.$dataset", true)
        if (prefs.getBoolean("cloud.auto", false) && prefs.getBoolean("cloud.connected", false) &&
            !prefs.getBoolean("cloud.review", false)) {
            runCatching { CloudManager.afterEdit(app) }
        }
    }

    /** First-run introduction done; users who already have data never see it. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false) || prefs.contains(K_WATCHLIST) || prefs.contains(K_POSITIONS)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    /** The active watchlist (the one the start screen shows). */
    var watchlist: List<String>
        get() = watchlistOf(activeWatchlist)
        set(v) = setWatchlistOf(activeWatchlist, v)

    /** All watchlists in display order; "main" is the original list under the old key. */
    var watchlists: List<WatchlistRef>
        get() = prefs.getString(K_LISTS, null)?.lines()?.mapNotNull { l ->
            val i = l.indexOf('|'); if (i <= 0) null else WatchlistRef(l.substring(0, i), l.substring(i + 1))
        }?.takeIf { it.isNotEmpty() } ?: listOf(WatchlistRef(MAIN, "Watchlist"))
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.WATCH).putString(K_LISTS, v.joinToString("\n") { "${it.id}|${it.name.replace("\n", " ")}" }).apply() }

    var activeWatchlist: String
        get() = prefs.getString("wl_active", null)?.takeIf { id -> watchlists.any { it.id == id } } ?: watchlists.first().id
        set(v) = prefs.edit().putString("wl_active", v).apply()

    /** Watchlist shown in the home screen widget. */
    var widgetWatchlist: String
        get() = prefs.getString("wl_widget", null)?.takeIf { id -> watchlists.any { it.id == id } } ?: activeWatchlist
        set(v) = prefs.edit().putString("wl_widget", v).apply()

    fun watchlistOf(id: String): List<String> =
        StateCodec.decodeWatchlist(prefs.getString(key(id), null)) ?: if (id == MAIN) DEFAULT_WATCHLIST else emptyList()

    fun setWatchlistOf(id: String, v: List<String>) = synchronized(dataLock) { prefs.edit().queue(Dataset.WATCH).putString(key(id), StateCodec.encodeWatchlist(v)).apply() }

    fun removeWatchlistData(id: String) = synchronized(dataLock) { prefs.edit().queue(Dataset.WATCH).remove(key(id)).apply() }

    /** Every symbol of every watchlist, for refreshing quotes. */
    fun allWatchlistSymbols(): List<String> = watchlists.flatMap { watchlistOf(it.id) }.distinct()

    internal fun key(id: String) = if (id == MAIN) K_WATCHLIST else "$K_WATCHLIST:$id"

    var positions: List<Position>
        get() = decoded(own(K_POSITIONS), StateCodec::decodePositions) ?: emptyList()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.ACCOUNT).putString(own(K_POSITIONS), StateCodec.encodePositions(v)).apply() }

    var quotes: Map<String, Quote>
        get() = decoded(K_QUOTES) { text -> StateCodec.decodeQuotes(text).associateBy { it.symbol } }
        set(v) = prefs.edit().putString(K_QUOTES, StateCodec.encodeQuotes(v.values)).apply()

    var fx: FxRates
        get() = StateCodec.decodeFx(prefs.getString(K_FX, null))
        set(v) = prefs.edit().putString(K_FX, StateCodec.encodeFx(v)).apply()

    var baseCurrency: String
        get() = prefs.getString(K_BASE, null) ?: "EUR"
        set(v) = prefs.edit().putString(K_BASE, v).apply()

    var alerts: List<Alert>
        get() = decoded(K_ALERTS, StateCodec::decodeAlerts) ?: emptyList()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.ALERTS).putString(K_ALERTS, StateCodec.encodeAlerts(v)).apply() }

    internal fun checkAlerts(now: Long, context: (Alert) -> com.terminalwidget.core.AlertContext?) =
        synchronized(dataLock) {
            val before = alerts
            val (updated, hits) = com.terminalwidget.core.Alerts.check(before, now, context)
            if (updated != before || hits.isNotEmpty()) {
                val editor = prefs.edit().queue(Dataset.ALERTS).putString(K_ALERTS, StateCodec.encodeAlerts(updated))
                if (hits.isNotEmpty()) {
                    val log = alertLog + hits.map { StateCodec.LogEntry(now, it.alert.ticker, it.text) }
                    editor.putString(K_LOG, StateCodec.encodeLog(log.takeLast(LOG_MAX)))
                }
                editor.apply()
            }
            hits
        }

    /** Pause button of an alert notification. Returns the time it stays quiet until, null when the alert is gone or expires before. */
    internal fun remindAlert(id: String, kind: String, now: Long): Long? = synchronized(dataLock) {
        val list = alerts
        val next = list.firstOrNull { it.id == id }?.let { com.terminalwidget.core.Alerts.remind(it, kind, now) } ?: return null
        alerts = list.map { if (it.id == id) next else it }
        next.snoozeUntil
    }

    /** Alert history, newest last, at most [LOG_MAX] entries. */
    var alertLog: List<StateCodec.LogEntry>
        get() = decoded(K_LOG, StateCodec::decodeLog)
        set(v) = prefs.edit().putString(K_LOG, StateCodec.encodeLog(v.takeLast(LOG_MAX))).apply()

    var transactions: List<com.terminalwidget.core.Transaction>
        get() = decoded(own("transactions"), StateCodec::decodeTransactions) ?: emptyList()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.ACCOUNT).putString(own("transactions"), StateCodec.encodeTransactions(v)).apply() }

    var timeframe: Timeframe
        get() = runCatching { Timeframe.valueOf(prefs.getString("tf", "D1")!!) }.getOrDefault(Timeframe.D1)
        set(v) = prefs.edit().putString("tf", v.name).apply()

    /** Chart options, defaults as on the desktop (line, volume, RSI, SMA, VWAP, extended hours). */
    var chartOptions: ChartOptions
        get() = ChartOptions(
            type = runCatching { ChartType.valueOf(prefs.getString("c_type", "LINE")!!) }.getOrDefault(ChartType.LINE),
            showVolume = prefs.getBoolean("c_vol", true),
            showRsi = prefs.getBoolean("c_rsi", true),
            showSma = prefs.getBoolean("c_sma", true),
            showVwap = prefs.getBoolean("c_vwap", true),
            showBollinger = prefs.getBoolean("c_bb", false),
            showExtended = prefs.getBoolean("c_ext", true),
            showPrevClose = prefs.getBoolean("c_prev", true),
            logScale = prefs.getBoolean("c_log", false),
            showEvents = prefs.getBoolean("c_events", true),
            showEma = prefs.getBoolean("c_ema20", false),
            showMacd = prefs.getBoolean("c_macd", false),
            showDrawings = prefs.getBoolean("c_draw", true),
            showTrades = prefs.getBoolean("c_trades", true),
        )
        set(v) = prefs.edit().putString("c_type", v.type.name).putBoolean("c_vol", v.showVolume).putBoolean("c_rsi", v.showRsi)
            .putBoolean("c_sma", v.showSma).putBoolean("c_vwap", v.showVwap).putBoolean("c_bb", v.showBollinger)
            .putBoolean("c_ext", v.showExtended).putBoolean("c_prev", v.showPrevClose)
            .putBoolean("c_log", v.logScale).putBoolean("c_events", v.showEvents)
            .putBoolean("c_ema20", v.showEma).putBoolean("c_macd", v.showMacd).putBoolean("c_draw", v.showDrawings).putBoolean("c_trades", v.showTrades).apply()

    /** Target weights in % per position for the rebalancing (phone only). */
    var rebalanceTargets: Map<String, Double>
        get() = com.terminalwidget.core.Planner.decodeTargets(prefs.getString(own("rebalance"), null))
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.WEIGHTS).putString(own("rebalance"), com.terminalwidget.core.Planner.encodeTargets(v)).apply() }

    /** Chart drawings per ticker, same format as the desktop drawings.json. */
    var drawings: Map<String, List<com.terminalwidget.core.Drawing>>
        get() = decoded("drawings", com.terminalwidget.core.Drawings::decode) ?: emptyMap()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.DRAWINGS).putString("drawings", com.terminalwidget.core.Drawings.encode(v)).apply() }

    /** Own price targets and notes per ticker (desktop OwnTargets / notes.json). */
    var targets: Map<String, com.terminalwidget.core.OwnTarget>
        get() = decoded("targets", com.terminalwidget.core.TickerMeta::decodeTargets) ?: emptyMap()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.TARGETS).putString("targets", com.terminalwidget.core.TickerMeta.encodeTargets(v)).apply() }
    var notes: Map<String, com.terminalwidget.core.TickerNote>
        get() = decoded("notes", com.terminalwidget.core.TickerMeta::decodeNotes) ?: emptyMap()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.NOTES).putString("notes", com.terminalwidget.core.TickerMeta.encodeNotes(v)).apply() }

    /** SMA50/200 cross per symbol from daily closes, refreshed once a day: "SYM" -> "date|spread|golden|death". */
    var crossCache: Map<String, String>
        get() = prefs.getString("cross_cache", "")!!.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
        set(v) = prefs.edit().putString("cross_cache", v.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()

    /** Comparison tickers in the chart (desktop CompareTicker + CompareMore, at most 3). */
    var compare: List<String>
        get() = prefs.getString("c_cmp", "")!!.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = prefs.edit().putString("c_cmp", v.joinToString(",")).apply()

    /** Earnings and dividend dates per symbol (desktop events.json). */
    var events: Map<String, com.terminalwidget.core.TickerEvents>
        get() = decoded("events", com.terminalwidget.core.Events::decode) ?: emptyMap()
        set(v) = prefs.edit().putString("events", com.terminalwidget.core.Events.encode(v)).apply()
    var eventsTry: Long
        get() = prefs.getLong("events_try", 0)
        set(v) = prefs.edit().putLong("events_try", v).apply()

    /** Savings plans (desktop savingsplans.json) and the day they were last checked. */
    var savingsPlans: List<com.terminalwidget.core.SavingsPlan>
        get() = decoded(own("plans"), com.terminalwidget.core.SavingsPlans::decode) ?: emptyList()
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.ACCOUNT).putString(own("plans"), com.terminalwidget.core.SavingsPlans.encode(v)).apply() }
    /** Persist the three related savings-plan records in one transaction. */
    fun savePortfolioSnapshot(
        transactions: List<com.terminalwidget.core.Transaction>,
        positions: List<Position>,
        plans: List<com.terminalwidget.core.SavingsPlan>,
    ): Boolean = synchronized(dataLock) {
        prefs.edit().queue(Dataset.ACCOUNT)
            .putString(own("transactions"), StateCodec.encodeTransactions(transactions))
            .putString(own(K_POSITIONS), StateCodec.encodePositions(positions))
            .putString(own("plans"), com.terminalwidget.core.SavingsPlans.encode(plans))
            .commit()
    }

    /** plan id -> why a due month is not booked yet (last savings round) */
    var plansWaiting: Map<String, String>
        get() = com.terminalwidget.core.SavingsPlans.decodeWaiting(prefs.getString(own("plans_waiting"), null))
        set(v) = prefs.edit().putString(own("plans_waiting"), com.terminalwidget.core.SavingsPlans.encodeWaiting(v)).apply()
    var plansChecked: String
        get() = prefs.getString(own("plans_checked"), "") ?: ""
        set(v) = prefs.edit().putString(own("plans_checked"), v).apply()

    var lastUpdate: Long
        get() = prefs.getLong(K_UPDATED, 0L)
        set(v) = prefs.edit().putLong(K_UPDATED, v).apply()

    var cash: com.terminalwidget.core.CashAccount
        get() = StateCodec.decodeCash(prefs.getString(own("cash"), null), baseCurrency) ?: com.terminalwidget.core.CashAccount(currency = baseCurrency)
        set(v) = synchronized(dataLock) { prefs.edit().queue(Dataset.ACCOUNT).putString(own("cash"), StateCodec.encodeCash(v)).apply() }

    var ibkrQuery: String
        get() = prefs.getString("ibkr_query", "") ?: ""
        set(v) = prefs.edit().putString("ibkr_query", v).apply()

    /** Password for encrypted automatic backups, kept with the Keystore key; "" = backups stay plain. */
    val backupPass: String get() = Secret.unprotect(prefs.getString("backup_pass", null))

    /** A password was set, even when the Keystore can no longer read it (then [backupPass] is ""). */
    val backupEncrypted: Boolean get() = !prefs.getString("backup_pass", null).isNullOrEmpty()

    /** False when the Keystore refused: the previous setting stays, so nothing is silently left unencrypted. */
    fun saveBackupPass(v: String): Boolean {
        val stored = if (v.isEmpty()) "" else Secret.protect(v).ifEmpty { return false }
        return prefs.edit().putString("backup_pass", stored).commit()
    }

    /** Flex token, encrypted with a Keystore key; "" when not remembered. */
    var ibkrToken: String
        get() = Secret.unprotect(prefs.getString("ibkr_token", null))
        set(v) = prefs.edit().putString("ibkr_token", if (v.isBlank()) "" else Secret.protect(v.trim())).apply()

    /** Depot report notifications (Mon–Fri), on by default. */
    var reportMorning: Boolean
        get() = prefs.getBoolean("report_morning", true)
        set(v) = prefs.edit().putBoolean("report_morning", v).apply()
    /** Morning report mentions expected ex-dividend dates of the next three days. */
    var dividendReminder: Boolean
        get() = prefs.getBoolean("dividend_reminder", true)
        set(v) = prefs.edit().putBoolean("dividend_reminder", v).apply()
    /** quiet hours for alert notifications, "22-7" or "" = off (see core QuietHours) */
    var quietHours: String
        get() = prefs.getString("quiet_hours", "") ?: ""
        set(v) = prefs.edit().putString("quiet_hours", v).apply()
    /** kinds of notifications switched off in the app */
    var notesOff: Set<com.terminalwidget.core.NoteKind>
        get() = prefs.getString("notes_off", "").orEmpty().split(',').mapNotNull { n -> com.terminalwidget.core.NoteKind.entries.firstOrNull { it.name == n } }.toSet()
        set(v) = prefs.edit().putString("notes_off", v.joinToString(",") { it.name }).apply()
    /** the last notifications and whether Android showed them */
    var noteLog: List<com.terminalwidget.core.NoteEntry>
        get() = com.terminalwidget.core.NoteCheck.decode(prefs.getString("note_log", null))
        set(v) = prefs.edit().putString("note_log", com.terminalwidget.core.NoteCheck.encode(v)).apply()
    /** report times in minutes of the day */
    fun reportTime(evening: Boolean): Int = if (evening) prefs.getInt("report_evening_at", 22 * 60 + 15).coerceIn(com.terminalwidget.core.NoteCheck.EVENING)
        else prefs.getInt("report_morning_at", 8 * 60 + 30).coerceIn(com.terminalwidget.core.NoteCheck.MORNING)
    fun setReportTime(evening: Boolean, minutes: Int) = prefs.edit().putInt(if (evening) "report_evening_at" else "report_morning_at", minutes).apply()

    /** What this phone is called in the sync history and in backups. */
    var deviceName: String
        get() = com.terminalwidget.core.SyncLog.deviceName(prefs.getString("device_name", "").orEmpty(), android.os.Build.MODEL.orEmpty())
        set(v) = prefs.edit().putString("device_name", com.terminalwidget.core.SyncLog.deviceName(v, "").takeIf { v.isNotBlank() }.orEmpty()).apply()
    var syncLog: List<com.terminalwidget.core.SyncEntry>
        get() = com.terminalwidget.core.SyncLog.decode(prefs.getString("sync_log", null))
        set(v) = prefs.edit().putString("sync_log", com.terminalwidget.core.SyncLog.encode(v)).apply()

    var reportEvening: Boolean
        get() = prefs.getBoolean("report_evening", true)
        set(v) = prefs.edit().putBoolean("report_evening", v).apply()

    /** Ask for fingerprint / face / screen lock when the app opens. */
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(v) = prefs.edit().putBoolean("app_lock", v).apply()

    /** Automatic daily backup into a folder the user picked (SAF tree uri, "" = off). */
    var autoBackupDir: String
        get() = prefs.getString("backup_dir", "") ?: ""
        set(v) = prefs.edit().putString("backup_dir", v).apply()
    var autoBackupLast: Long
        get() = prefs.getLong("backup_last", 0)
        set(v) = prefs.edit().putLong("backup_last", v).apply()
    var autoBackupError: String
        get() = prefs.getString("backup_error", "") ?: ""
        set(v) = prefs.edit().putString("backup_error", v).apply()

    /** Desktop sync: folder with the desktop's mirror ZIP (SAF tree uri, "" = off). */
    var syncDir: String
        get() = prefs.getString("sync_dir", "") ?: ""
        set(v) = prefs.edit().putString("sync_dir", v).apply()
    /** stamp (yyyyMMdd_HHmmss) of the last desktop state taken over or skipped */
    var syncSeen: String
        get() = prefs.getString("sync_seen", "") ?: ""
        set(v) = prefs.edit().putString("sync_seen", v).apply()
    var syncLast: Long
        get() = prefs.getLong("sync_last", 0)
        set(v) = prefs.edit().putLong("sync_last", v).apply()
    var syncAuto: Boolean
        get() = prefs.getBoolean("sync_auto", true)
        set(v) = prefs.edit().putBoolean("sync_auto", v).apply()
    var syncError: String
        get() = prefs.getString("sync_error", "") ?: ""
        set(v) = prefs.edit().putString("sync_error", v).apply()

    /** Daily background fetch of the Flex report. */
    var ibkrAuto: Boolean
        get() = prefs.getBoolean("ibkr_auto", false)
        set(v) = prefs.edit().putBoolean("ibkr_auto", v).apply()

    /** Last fetch: time (ms), account(s), new rows found, error text ("" = ok). */
    var ibkrLastSync: Long
        get() = prefs.getLong("ibkr_last", 0)
        set(v) = prefs.edit().putLong("ibkr_last", v).apply()
    var ibkrAccount: String
        get() = prefs.getString("ibkr_account", "") ?: ""
        set(v) = prefs.edit().putString("ibkr_account", v).apply()
    var ibkrLastNew: Int
        get() = prefs.getInt("ibkr_new", 0)
        set(v) = prefs.edit().putInt("ibkr_new", v).apply()
    var ibkrLastError: String
        get() = prefs.getString("ibkr_error", "") ?: ""
        set(v) = prefs.edit().putString("ibkr_error", v).apply()

    /** Chosen Yahoo symbols per IBKR instrument ("MSFT@NASDAQ" -> "MSFT"). */
    var ibkrSymbols: Map<String, String>
        get() = runCatching {
            (kotlinx.serialization.json.Json.parseToJsonElement(prefs.getString("ibkr_symbols", "{}")!!) as kotlinx.serialization.json.JsonObject)
                .mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrDefault(emptyMap())
        set(v) = prefs.edit().putString("ibkr_symbols", kotlinx.serialization.json.JsonObject(v.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }).toString()).apply()

    companion object {
        internal val dataLock = Any()
        private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Any?>>()
        /** the main depot */
        const val HOME = ""
        internal val DEPOT_KEYS = listOf("positions", "transactions", "cash", "plans", "rebalance", "plans_waiting", "plans_checked")
        internal fun depotKey(key: String, depot: String) = if (depot == HOME) key else "$key@$depot"
        // same start list as the desktop widget
        val DEFAULT_WATCHLIST = listOf("NVDA", "ABBN.SW", "MSFT", "AAPL", "AMD", "AMZN")
        private const val K_WATCHLIST = "watchlist"
        private const val K_LISTS = "wl_lists"
        const val MAIN = "main"
        private const val K_POSITIONS = "positions"
        private const val K_QUOTES = "quotes"
        private const val K_FX = "fx"
        private const val K_BASE = "base"
        private const val K_UPDATED = "updated"
        private const val K_ALERTS = "alerts"
        private const val K_LOG = "alert_log"
        const val LOG_MAX = 300
    }
}
