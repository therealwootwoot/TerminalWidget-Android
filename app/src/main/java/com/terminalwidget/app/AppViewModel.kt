package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.core.BackupFile
import android.app.Application
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.core.Approval
import kotlinx.coroutines.flow.drop
import androidx.glance.appwidget.updateAll
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.terminalwidget.app.data.Repository
import com.terminalwidget.app.data.SplitData
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.app.data.IbkrClient
import com.terminalwidget.app.data.Backup
import com.terminalwidget.core.FlexPosition
import com.terminalwidget.core.FlexReport
import com.terminalwidget.core.Ibkr
import com.terminalwidget.core.PlanRow
import com.terminalwidget.core.PlanState
import com.terminalwidget.core.PositionCheck
import com.terminalwidget.app.widget.TickerWidget
import com.terminalwidget.core.Alert
import com.terminalwidget.core.AlertEval
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.ChartModel
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartSeries
import com.terminalwidget.core.Charts
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.PortfolioSummary
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.SearchHit
import com.terminalwidget.core.StateCodec
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.CashAccount
import com.terminalwidget.core.CashBalance
import com.terminalwidget.core.CashEntry
import com.terminalwidget.core.CashPlanRow
import com.terminalwidget.core.CashPlanState
import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.FxHistory
import com.terminalwidget.core.History
import com.terminalwidget.core.CsvImport
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.Transaction
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit

data class AppState(
    val watchlist: List<String> = emptyList(),
    val positions: List<Position> = emptyList(),
    val quotes: Map<String, Quote> = emptyMap(),
    val fx: FxRates = FxRates(),
    val base: String = "EUR",
    val refreshing: Boolean = false,
    val lastUpdate: Long = 0,
    val message: String? = null,
    val alerts: List<Alert> = emptyList(),
    val alertLog: List<StateCodec.LogEntry> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val cash: CashAccount = CashAccount(),
    /** last refresh reached no quote server */
    val offline: Boolean = false,
    val onboarded: Boolean = true,
    val lists: List<com.terminalwidget.app.data.WatchlistRef> = emptyList(),
    val activeList: String = com.terminalwidget.app.data.Store.MAIN,
    val widgetList: String = com.terminalwidget.app.data.Store.MAIN,
    /** symbols per other watchlist, for "in list X" hints */
    val listSymbols: Map<String, List<String>> = emptyMap(),
    val targets: Map<String, com.terminalwidget.core.OwnTarget> = emptyMap(),
    val notes: Map<String, com.terminalwidget.core.TickerNote> = emptyMap(),
    val cross: Map<String, com.terminalwidget.core.Indicators.Cross> = emptyMap(),
    val events: Map<String, com.terminalwidget.core.TickerEvents> = emptyMap(),
    val plans: List<com.terminalwidget.core.SavingsPlan> = emptyList(),
    /** plan id -> why a due month is not booked yet */
    val planWaiting: Map<String, String> = emptyMap(),
    /** chart drawings per ticker (desktop drawings.json) */
    val drawings: Map<String, List<com.terminalwidget.core.Drawing>> = emptyMap(),
    /** target weights for the rebalancing, % per position */
    val rebalance: Map<String, Double> = emptyMap(),
    /** depots besides the main one; the depot shown right now ("" = main) and the positions of all the others */
    val depots: List<com.terminalwidget.app.data.DepotRef> = emptyList(),
    val homeName: String = tr("Hauptdepot"),
    val activeDepot: String = Store.HOME,
    val otherPositions: Map<String, List<Position>> = emptyMap(),
    /** depots whose name and removal the PC decides about */
    val syncedDepots: Set<String> = emptySet(),
) {
    val depotName: String get() = depotName(activeDepot)
    fun depotName(id: String): String = depots.firstOrNull { it.id == id }?.name ?: homeName
    fun positionsOf(depot: String): List<Position> = if (depot == activeDepot) positions else otherPositions[depot].orEmpty()

    /** Depot alerts, widgets and reports always mean the main depot. */
    private val homeSummary: PortfolioSummary by lazy {
        if (activeDepot == Store.HOME) summary else Portfolio.summarize(positionsOf(Store.HOME), quotes, fx, base)
    }

    val summary: PortfolioSummary by lazy { Portfolio.summarize(positions, quotes, fx, base) }

    /** Cash balance (account currency) or null while the cash account is off. */
    val cashInfo: CashBalance? get() = cash.info(transactions, fx)

    /** Cash balance in the base currency, or null when off or not convertible. */
    val cashInBase: Double? get() = cashInfo?.let { fx.convert(it.balance, it.currency, base) }

    /** Current state of an alert for display, from the cached quotes. */
    fun evaluate(a: Alert): AlertEval {
        val home = positionsOf(Store.HOME)
        val s = homeSummary
        val ctx = Repository.alertContext(a, quotes, quotes.keys, fx, home, s.takeIf { it.incomplete == 0 && home.isNotEmpty() }, cross, targets,
            depots.flatMap { positionsOf(it.id) })
            ?: return AlertEval(false)
        return Alerts.evaluate(a, ctx)
    }
}

data class ChartState(
    val symbol: String = "",
    val timeframe: Timeframe = Timeframe.D1,
    val series: ChartSeries? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val options: ChartOptions = ChartOptions(),
    /** comparison tickers and their series for this timeframe */
    val compareList: List<String> = emptyList(),
    val compare: Map<String, ChartSeries> = emptyMap(),
) {
    /** shown window + indicators, computed once per series / option change */
    val model: ChartModel? by lazy {
        series?.let { s -> Charts.build(s, timeframe, options, compareList.mapNotNull { c -> compare[c]?.takeIf { c != s.symbol && c != symbol } }) }
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    /** The store of the depot shown right now. Jobs that run over a depot switch keep their own reference. */
    private var store = Store(app).let { it.of(it.activeDepot) }
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    init {
        store.database?.takeRecovery()?.let { at ->
            val from = if (at > 0) tr("der Kopie {0}", com.terminalwidget.core.Diagnostics.age(System.currentTimeMillis() - at)) else tr("dem Stand vor Version 1.7")
            _state.update { it.copy(message = tr("Datenbank war beschädigt und wurde aus {0} wiederhergestellt. Bitte letzte Buchungen prüfen.", from)) }
        }
    }

    private val _chart = MutableStateFlow(ChartState(timeframe = store.timeframe, options = store.chartOptions, compareList = store.compare))
    val chart: StateFlow<ChartState> = _chart.asStateFlow()

    private val _search = MutableStateFlow<List<SearchHit>>(emptyList())
    val search: StateFlow<List<SearchHit>> = _search.asStateFlow()

    private var autoJob: Job? = null
    private var chartJob: Job? = null
    private var searchJob: Job? = null

    private fun loadState(): AppState {
        val lists = store.watchlists
        val active = store.activeWatchlist
        val symbols = lists.associate { it.id to store.watchlistOf(it.id) }
        return AppState(
            watchlist = symbols[active].orEmpty(),
            positions = store.positions,
            quotes = store.quotes,
            fx = store.fx,
            base = store.baseCurrency,
            lastUpdate = store.lastUpdate,
            alerts = store.alerts,
            alertLog = store.alertLog,
            transactions = store.transactions,
            cash = store.cash,
            onboarded = store.onboarded,
            lists = lists,
            activeList = active,
            widgetList = store.widgetWatchlist,
            listSymbols = symbols,
            targets = store.targets,
            notes = store.notes,
            cross = Repository.crossMap(store.crossCache),
            events = store.events,
            plans = store.savingsPlans,
            planWaiting = store.plansWaiting,
            drawings = store.drawings,
            rebalance = store.rebalanceTargets,
            depots = store.depots,
            homeName = store.homeName,
            activeDepot = store.depot,
            otherPositions = store.everyDepot().filter { it.depot != store.depot }.associate { it.depot to it.positions },
            syncedDepots = store.depots.map { it.id }.filter(store::depotSynced).toSet(),
        )
    }

    // ---- Several depots ----
    /** Shows another depot. Everything worked out for the previous one is dropped. */
    fun switchDepot(id: String) {
        if (id == store.depot || (id != Store.HOME && store.depots.none { it.id == id })) return
        ibkrJob?.cancel()
        _ibkr.value = IbkrUi()
        _csv.value = null
        useDepot(id)
    }

    private fun useDepot(id: String) {
        store.activeDepot = id
        store = store.of(store.activeDepot)
        _undo.value = null
        resetDepotViews()
        _state.value = loadState().copy(refreshing = _state.value.refreshing, offline = _state.value.offline)
    }

    private fun resetDepotViews() {
        _dividends.value = DividendState()
        riskJob?.cancel()
        _risk.update { RiskData(years = it.years, benchSymbol = it.benchSymbol) }
    }

    /** A new, empty depot. While the cloud is connected it is also created on the PC with the next sync. */
    fun createDepot(name: String) {
        val n = name.trim().take(40).ifEmpty { return }
        val id = "d" + newId().take(12)
        store.depots = store.depots + com.terminalwidget.app.data.DepotRef(id, n, if (cloudConnected()) freeCloudId(n) else null)
        useDepot(id)
        CloudManager.observe(getApplication())
    }

    private fun cloudConnected() = store.prefs.getBoolean("cloud.connected", false)
    private fun freeCloudId(name: String): String {
        val linked = store.prefs.getString("cloud.account", "").orEmpty().substringAfterLast('/')
        return com.terminalwidget.core.WidgetDocument.depotId(name, store.depots.mapNotNull { it.cloudId } + linked + "main")
    }

    /** A depot that only exists on the phone gets created on the PC with the next sync. */
    fun linkDepot(id: String) {
        if (!cloudConnected()) return
        store.depots = store.depots.map { if (it.id == id && it.cloudId == null) it.copy(cloudId = freeCloudId(it.name)) else it }
        _state.update { it.copy(depots = store.depots, message = tr("Wird beim nächsten Abgleich am PC angelegt")) }
        CloudManager.observe(getApplication())
    }

    fun renameDepot(id: String, name: String) {
        val n = name.trim().take(40).ifEmpty { return }
        if (store.depotSynced(id)) return
        store.depots = store.depots.map { if (it.id == id) it.copy(name = n) else it }
        _state.update { it.copy(depots = store.depots) }
    }

    fun deleteDepot(id: String) {
        val ref = store.depots.firstOrNull { it.id == id } ?: return
        if (store.depotSynced(id)) return
        if (store.depot == id) switchDepot(Store.HOME)
        val back = store.removeDepot(id)
        _undo.value = Undo(tr("„{0}“ gelöscht", ref.name)) { back(); _state.value = loadState() }
        _state.value = loadState().copy(refreshing = _state.value.refreshing, offline = _state.value.offline)
    }

    /** IBKR reports are booked into one fixed depot. Shows it before a report is read. */
    private fun showIbkrDepot() {
        if (store.depot == store.ibkrDepot) return
        useDepot(store.ibkrDepot)
        _state.update { it.copy(message = tr("IBKR-Import in „{0}“", it.depotName)) }
    }

    fun setIbkrDepot(id: String) {
        store.ibkrDepot = id
        ibkrConnRefresh()
    }

    /** Refreshes every minute while the app is in the foreground. */
    fun startAutoRefresh() {
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(60_000)
            }
        }
    }

    fun stopAutoRefresh() {
        autoJob?.cancel()
        autoJob = null
    }

    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { Repository.refresh(getApplication()) }.getOrNull() }
            val msg = when {
                r == null -> tr("Aktualisierung fehlgeschlagen")
                r.loaded == 0 && r.failed.isNotEmpty() -> tr("Keine Kurse geladen (offline?)")
                r.failed.isNotEmpty() -> tr("Keine Kurse für: ") + r.failed.joinToString(", ")
                r.hits.isNotEmpty() -> r.hits.joinToString("\n") { it.title }
                else -> null
            }
            val off = r == null || (r.loaded == 0 && r.failed.isNotEmpty())
            _state.value = loadState().copy(message = if (off) null else msg, offline = off)
            TickerWidget.updateAll(getApplication())
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    /** Loads the earnings and dividend dates again (pull to refresh in the calendar). */
    fun refreshEvents() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val ok = runCatching { com.terminalwidget.app.data.EventsData.refresh(store, (store.allWatchlistSymbols() + store.everyDepot().flatMap { it.positions }.map { it.ticker }).distinct(), force = true) }.getOrDefault(false)
            _state.value = loadState().copy(message = if (ok) null else tr("Termine konnten nicht geladen werden (Yahoo)"))
        }
    }

    // ---- Watchlist ----
    fun addSymbol(raw: String) {
        val s = Yahoo.cleanSymbol(raw)
        if (s.isEmpty() || s in store.watchlist) return
        store.watchlist = store.watchlist + s
        _state.update { it.withWatchlist(store.watchlist) }
        refresh()
    }

    /** Snackbar text with an undo action, shown once. */
    data class Undo(val text: String, val undo: () -> Unit)
    private val _undo = MutableStateFlow<Undo?>(null)
    val undo: StateFlow<Undo?> = _undo.asStateFlow()
    fun clearUndo() { _undo.value = null }

    // ---- Several watchlists ----
    private fun listsChanged() {
        _state.value = loadState().copy(refreshing = _state.value.refreshing, offline = _state.value.offline)
        viewModelScope.launch { TickerWidget.updateAll(getApplication()) }
    }

    fun switchList(id: String) { store.activeWatchlist = id; listsChanged() }

    fun createList(name: String) {
        val n = name.trim().ifEmpty { return }
        val id = "l" + System.currentTimeMillis().toString(36)
        store.watchlists = store.watchlists + com.terminalwidget.app.data.WatchlistRef(id, n)
        store.setWatchlistOf(id, emptyList())
        store.activeWatchlist = id
        listsChanged()
    }

    fun renameList(id: String, name: String) {
        val n = name.trim().ifEmpty { return }
        store.watchlists = store.watchlists.map { if (it.id == id) it.copy(name = n) else it }
        listsChanged()
    }

    fun deleteList(id: String) {
        val lists = store.watchlists
        if (lists.size <= 1) return
        val ref = lists.firstOrNull { it.id == id } ?: return
        val symbols = store.watchlistOf(id)
        val wasActive = store.activeWatchlist == id
        store.watchlists = lists.filterNot { it.id == id }
        store.removeWatchlistData(id)
        if (wasActive) store.activeWatchlist = store.watchlists.first().id
        _undo.value = Undo(tr("„{0}“ gelöscht", ref.name)) {
            val current = store.watchlists
            if (current.any { it.id == id }) return@Undo
            store.watchlists = current.toMutableList().apply { add(minOf(lists.indexOf(ref), size), ref) }
            store.setWatchlistOf(id, symbols)
            if (wasActive) store.activeWatchlist = id
            listsChanged()
        }
        listsChanged()
    }

    fun moveList(id: String, delta: Int) {
        val l = store.watchlists.toMutableList()
        val i = l.indexOfFirst { it.id == id }; val j = i + delta
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i)); store.watchlists = l; listsChanged()
    }

    /** Copies (or moves) a symbol from the active list into another one. */
    fun copyToList(symbol: String, target: String, move: Boolean) {
        if (target == store.activeWatchlist || store.watchlists.none { it.id == target }) return
        val t = store.watchlistOf(target)
        if (symbol !in t) store.setWatchlistOf(target, t + symbol)
        if (move) store.watchlist = store.watchlist - symbol
        val name = store.watchlists.firstOrNull { it.id == target }?.name ?: ""
        listsChanged()
        _state.update { it.copy(message = if (move) tr("{0} nach „{1}“ verschoben", symbol, name) else tr("{0} in „{1}“ kopiert", symbol, name)) }
    }

    fun setWidgetList(id: String) { store.widgetWatchlist = id; listsChanged() }

    /** First run: start with the sample watchlist, or empty. */
    fun finishOnboarding(sample: Boolean) {
        store.watchlist = if (sample) Store.DEFAULT_WATCHLIST else emptyList()
        store.onboarded = true
        _state.value = loadState()
        if (sample) refresh()
    }

    private fun AppState.withWatchlist(symbols: List<String>) =
        copy(watchlist = symbols, listSymbols = listSymbols + (activeList to symbols))

    fun removeSymbol(symbol: String) {
        val id = store.activeWatchlist
        val before = store.watchlistOf(id)
        val index = before.indexOf(symbol)
        if (index < 0) return
        _undo.value = Undo(tr("{0} entfernt", symbol)) {
            val current = store.watchlistOf(id)
            if (symbol !in current && store.watchlists.any { it.id == id }) {
                store.setWatchlistOf(id, current.toMutableList().apply { add(minOf(index, size), symbol) })
                listsChanged()
            }
        }
        store.setWatchlistOf(id, before - symbol)
        _state.update { it.withWatchlist(store.watchlist) }
        viewModelScope.launch { TickerWidget.updateAll(getApplication()) }
    }

    /** New order of the active watchlist (drag and drop). */
    fun reorderWatchlist(list: List<String>) {
        if (list.size != store.watchlist.size || list.toSet() != store.watchlist.toSet()) return
        store.watchlist = list
        _state.update { it.withWatchlist(list) }
        viewModelScope.launch { TickerWidget.updateAll(getApplication()) }
    }

    fun moveSymbol(symbol: String, delta: Int) {
        val l = store.watchlist.toMutableList()
        val i = l.indexOf(symbol)
        val j = i + delta
        if (i < 0 || j !in l.indices) return
        l.removeAt(i); l.add(j, symbol)
        store.watchlist = l
        _state.update { it.withWatchlist(l) }
        viewModelScope.launch { TickerWidget.updateAll(getApplication()) }
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 1) { _search.value = emptyList(); return }
        searchJob = viewModelScope.launch {
            delay(300)
            _search.value = runCatching { YahooClient.search(query) }.getOrDefault(emptyList())
        }
    }

    // ---- Savings plans (desktop Sparpläne) ----
    fun savePlan(p: com.terminalwidget.core.SavingsPlan) {
        val l = store.savingsPlans
        val i = l.indexOfFirst { it.id == p.id }
        store.savingsPlans = if (i < 0) l + p else l.toMutableList().also { it[i] = p }
        // a changed plan is checked again on the next refresh, its old waiting reason no longer applies
        store.plansChecked = ""
        store.plansWaiting = store.plansWaiting - p.id
        _state.update { it.copy(plans = store.savingsPlans, planWaiting = store.plansWaiting) }
    }

    fun deletePlan(id: String) {
        val before = store.savingsPlans
        store.savingsPlans = before.filterNot { it.id == id }
        _state.update { it.copy(plans = store.savingsPlans) }
        _undo.value = Undo(tr("Sparplan gelöscht")) { store.savingsPlans = before; _state.update { it.copy(plans = before) } }
    }

    /** Books due plan buys now ("Jetzt prüfen"). */
    fun runPlans() {
        viewModelScope.launch {
            val n = runCatching { com.terminalwidget.app.data.SavingsData.run(getApplication()) }.getOrDefault(-1)
            val waiting = store.plansWaiting.size
            _state.value = loadState().copy(message = when {
                n < 0 -> tr("Sparpläne konnten nicht geprüft werden")
                n == 0 && waiting > 0 -> if (waiting == 1) tr("Ein Sparplan wartet – Grund steht beim Plan") else tr("{0} Sparpläne warten – Grund steht beim Plan", waiting)
                n == 0 -> tr("Keine fälligen Sparplan-Käufe")
                n == 1 -> tr("1 Sparplan-Kauf gebucht")
                else -> tr("{0} Sparplan-Käufe gebucht", n)
            })
            if (n > 0) refresh()
        }
    }

    // ---- Own price target and note per ticker (desktop OwnTargets / notes.json) ----
    /** [price] <= 0 removes the target. */
    fun setTarget(symbol: String, price: Double, currency: String) {
        val m = store.targets.toMutableMap()
        if (price > 0) m[symbol] = com.terminalwidget.core.OwnTarget(price, currency) else m.remove(symbol)
        store.targets = m
        _state.update { it.copy(targets = m) }
    }

    /** Blank text removes the note. */
    fun setNote(symbol: String, text: String) {
        val m = store.notes.toMutableMap()
        val t = text.trim()
        if (t.isNotEmpty()) m[symbol] = com.terminalwidget.core.TickerNote(t, java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
        else m.remove(symbol)
        store.notes = m
        _state.update { it.copy(notes = m) }
    }

    // ---- Depot ----
    fun savePosition(pos: Position, oldTicker: String?) {
        var list = store.positions
        if (oldTicker != null && oldTicker != pos.ticker) list = list.filterNot { it.ticker == oldTicker }
        store.positions = Portfolio.upsert(list, pos)
        _state.update { it.copy(positions = store.positions) }
        refresh()
    }

    fun deletePosition(ticker: String) {
        store.positions = store.positions.filterNot { it.ticker == ticker }
        _state.update { it.copy(positions = store.positions) }
    }

    fun setBase(currency: String) {
        store.baseCurrency = currency
        _state.update { it.copy(base = currency) }
        refresh()
    }

    /** Imports a desktop portfolio.json or config.json (watchlist). */
    fun importDesktopFile(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null) { _state.update { it.copy(message = tr("Datei konnte nicht gelesen werden")) }; return@launch }
            // desktop mirror ZIP (KOPIE): same review as the sync folder
            if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                val own = withContext(Dispatchers.Default) { runCatching { BackupFile.unzip(bytes) } }
                if (own.isFailure) { _state.update { it.copy(message = tr("Das ZIP ist unvollständig – ist es fertig heruntergeladen?")) }; return@launch }
                own.getOrNull()?.let { importText(it); return@launch }
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: tr("Sicherung.zip")
                if (!com.terminalwidget.core.DesktopSync.looksComplete(bytes)) {
                    _state.update { it.copy(message = tr("Das ZIP ist unvollständig – ist es fertig heruntergeladen?")) }; return@launch
                }
                val files = withContext(Dispatchers.Default) { runCatching { com.terminalwidget.core.DesktopSync.unzip(bytes) }.getOrNull() }
                if (files.isNullOrEmpty()) { _state.update { it.copy(message = tr("Im ZIP sind keine Desktop-Daten")) }; return@launch }
                openSyncReview(files, name, com.terminalwidget.core.DesktopSync.stampOf(name) ?: "", manual = true)
                return@launch
            }
            importText(bytes.toString(Charsets.UTF_8))
        }
    }

    /** An encrypted backup waiting for its password. */
    data class LockedBackup(val text: String, val wrong: Boolean = false, val busy: Boolean = false)
    private val _lockedBackup = MutableStateFlow<LockedBackup?>(null)
    val lockedBackup: StateFlow<LockedBackup?> = _lockedBackup.asStateFlow()

    /** Tries [pass] on the waiting backup, null closes it. */
    fun unlockBackup(pass: String?) {
        val locked = _lockedBackup.value ?: return
        if (pass == null) { _lockedBackup.value = null; return }
        if (locked.busy) return
        _lockedBackup.value = locked.copy(busy = true)
        viewModelScope.launch {
            val plain = withContext(Dispatchers.Default) { com.terminalwidget.core.BackupCrypto.decrypt(locked.text, pass) }
            if (_lockedBackup.value?.text !== locked.text) return@launch // closed meanwhile
            _lockedBackup.value = if (plain == null) locked.copy(wrong = true, busy = false) else null
            if (plain != null) importText(plain)
        }
    }

    private fun importText(input: String) {
        viewModelScope.launch {
            var text = input
            if (com.terminalwidget.core.BackupCrypto.isEncrypted(text)) {
                val plain = withContext(Dispatchers.Default) {
                    store.backupPass.takeIf { it.isNotEmpty() }?.let { com.terminalwidget.core.BackupCrypto.decrypt(text, it) }
                }
                if (plain == null) { _lockedBackup.value = LockedBackup(text); return@launch }
                text = plain
            }
            if (Backup.isBackup(text)) {
                _pendingBackup.value = text
                return@launch
            }
            StateCodec.decodeCash(text, store.baseCurrency)?.let { imp ->
                val c = store.cash
                val ids = c.entries.map { it.id }.toSet()
                val add = imp.entries.filter { it.id !in ids }
                setCash(c.copy(enabled = true, currency = if (c.entries.isEmpty()) imp.currency else c.currency, fromTrades = c.fromTrades || imp.fromTrades,
                    baselineIds = (c.baselineIds + imp.baselineIds).distinct(), entries = c.entries + add))
                _state.update { it.copy(message = tr("Cash-Konto übernommen: {0} Einträge", add.size)) }
                return@launch
            }
            if (text.contains("<FlexQueryResponse")) {
                _ibkr.update { IbkrUi(status = tr("Bericht wird gelesen …"), busy = true) }
                ibkrLoad(text)
                return@launch
            }
            val wl = StateCodec.watchlistFromDesktopConfig(text)
            val pos = if (wl == null) StateCodec.decodePositions(text) else null
            val al = if (wl == null && pos == null) StateCodec.decodeAlerts(text)?.takeIf { it.isNotEmpty() } else null
            val tx = if (wl == null && pos == null && al == null) StateCodec.decodeTransactions(text)?.takeIf { it.isNotEmpty() } else null
            val csv = if (wl == null && pos == null && al == null && tx == null) CsvImport.parse(text).takeIf { it.headers.size >= 3 } else null
            if (csv != null) {
                prepareCsv(csv)
                return@launch
            }
            val msg = when {
                tx != null -> {
                    val old = store.transactions
                    val ids = old.map { it.id }.toSet()
                    val add = tx.filter { it.id !in ids && !Bookings.isDuplicate(old, it) }
                    store.transactions = old + add
                    tr("Buchungen übernommen: {0}. Positionen bei Bedarf unter Depot > Buchungen neu berechnen.", add.size)
                }
                al != null && al.isNotEmpty() -> {
                    val ids = store.alerts.map { it.id }.toSet()
                    store.alerts = store.alerts + al.filter { it.id !in ids }
                    tr("Alarme übernommen: {0}", al.count { it.id !in ids })
                }
                wl != null && wl.isNotEmpty() -> {
                    store.watchlist = (store.watchlist + wl).distinct()
                    tr("Watchlist übernommen: {0} Werte", wl.size)
                }
                pos != null && pos.isNotEmpty() -> {
                    var list = store.positions
                    pos.forEach { list = Portfolio.upsert(list, it) }
                    store.positions = list
                    tr("Depot übernommen: {0} Positionen", pos.size)
                }
                else -> tr("Keine portfolio.json, alerts.json oder config.json mit Watchlist erkannt")
            }
            _state.value = loadState().copy(message = msg)
            refresh()
        }
    }

    // ---- Bookings ----
    private fun setTransactions(list: List<Transaction>) {
        store.transactions = list.sortedWith(compareBy({ it.date }, { it.id }))
        _state.update { it.copy(transactions = store.transactions) }
    }

    /**
     * Saves a booking. Like the desktop, a new buy or sell also updates the position
     * (average price incl. fees, realized result on a sell).
     */
    fun saveTransaction(t: Transaction, applyToPosition: Boolean) {
        val all = store.transactions.filterNot { it.id == t.id }
        val booked = Bookings.withRealized(all, t)
        setTransactions(all + booked)
        if (applyToPosition && t.isTrade) {
            store.positions = Bookings.applyToPositions(store.positions, t, _state.value.fx)
            _state.update { it.copy(positions = store.positions) }
            refresh()
        }
    }

    fun deleteTransaction(id: String) = setTransactions(store.transactions.filterNot { it.id == id })

    /** Rebuilds all positions that have bookings from the bookings (Get-PositionFromTransactions). */
    fun rebuildPositionsFromBookings() {
        val booked = store.transactions.filter { it.isTrade }.map { it.ticker.uppercase() }.toSet()
        if (booked.isEmpty()) { _state.update { it.copy(message = tr("Keine Käufe oder Verkäufe gebucht")) }; return }
        if (positionJob?.isActive == true) return
        _state.update { it.copy(message = tr("Positionen werden berechnet, Splits werden geprüft …")) }
        val depot = store
        positionJob = viewModelScope.launch {
            val note = rebuildPositions(depot, booked)
            _state.update { it.copy(message = tr("Positionen aus {0} Werten mit Buchungen neu berechnet{1}", booked.size, note)) }
            refresh()
        }
    }

    private var positionJob: Job? = null

    /** Rebuilds [tickers] on the data as it is after the split download. Returns a note about unknown splits. */
    private suspend fun rebuildPositions(s: Store, tickers: Set<String>, imported: Set<String> = emptySet()): String {
        val splits = SplitData.load(s.transactions, tickers)
        if (imported.isNotEmpty() && splits.splits.values.any { it.isNotEmpty() }) {
            // the results of imported sells were worked out before the splits were known
            val all = s.transactions
            s.transactions = all.map { t ->
                if (t.id in imported) Bookings.withRealized(all, t, splits.splits[t.ticker.uppercase()].orEmpty()) else t
            }.sortedWith(compareBy({ it.date }, { it.id }))
        }
        val list = Bookings.rebuild(s.positions, s.transactions, tickers, splits.splits, splits.failed)
        s.positions = list
        // the depot may have been switched while the splits were loading
        _state.update {
            if (it.activeDepot == s.depot) it.copy(positions = list, transactions = s.transactions)
            else it.copy(otherPositions = it.otherPositions + (s.depot to list))
        }
        return splitNote(splits.failed)
    }

    private fun splitNote(failed: Set<String>) = if (failed.isEmpty()) "" else
        tr(". Splits nicht prüfbar: {0}. Vorhandene Positionen bleiben unverändert, später unter Buchungen neu berechnen.", failed.sorted().joinToString())

    // ---- Dividend center ----
    data class DividendState(val loading: Boolean = false, val center: com.terminalwidget.core.Dividends.Center? = null, val loadedAt: Long = 0, val failed: Boolean = false)

    private val _dividends = MutableStateFlow(DividendState())
    val dividends: StateFlow<DividendState> = _dividends.asStateFlow()

    fun loadDividends(force: Boolean = false) {
        val cur = _dividends.value
        if (cur.loading) return
        if (!force && cur.center != null && System.currentTimeMillis() - cur.loadedAt < 60 * 60_000) return
        _dividends.update { it.copy(loading = true) }
        val s = store
        viewModelScope.launch {
            val c = runCatching { com.terminalwidget.app.data.DividendData.center(s) }.getOrNull()
            if (s !== store) return@launch
            _dividends.value = if (c != null) DividendState(false, c, System.currentTimeMillis()) else cur.copy(loading = false, failed = true)
        }
    }

    // ---- Analysis ----
    data class AnalysisData(
        val loading: Boolean = false,
        val prices: Map<String, DailyHistory> = emptyMap(),
        val fx: FxHistory? = null,
        val bench: DailyHistory? = null,
        val benchSymbol: String = "",
        /** true when there are no buy bookings: today's shares are shown over the last year */
        val synthetic: Boolean = false,
        val transactions: List<Transaction> = emptyList(),
        val loadedAt: Long = 0,
        val source: AnalysisSource? = null,
    )

    data class AnalysisSource(val transactions: List<Transaction>, val positions: List<Position>, val base: String)

    private val _analysis = MutableStateFlow(AnalysisData())
    val analysis: StateFlow<AnalysisData> = _analysis.asStateFlow()
    private var analysisJob: Job? = null

    /** Loads daily histories for all booked and held tickers, FX histories and the benchmark. */
    fun loadAnalysis(benchSymbol: String = _analysis.value.benchSymbol, force: Boolean = false) {
        val cur = _analysis.value
        val source = AnalysisSource(store.transactions, store.positions, store.baseCurrency)
        if (!force && cur.source == source && cur.benchSymbol == benchSymbol &&
            (cur.loading || System.currentTimeMillis() - cur.loadedAt in 0L until 1_800_000L)) return
        analysisJob?.cancel()
        _analysis.value = AnalysisData(loading = true, benchSymbol = benchSymbol, source = source)
        analysisJob = viewModelScope.launch(Dispatchers.Default) {
            val (tx, positions, base) = source
            // positions the bookings don't explain (e.g. taken over from IBKR) count as held since the start
            val gaps = com.terminalwidget.core.Analysis.unexplained(positions, tx)
            val synthetic = gaps.isNotEmpty()
            val today = java.time.LocalDate.now()
            val firstTx = tx.filter { it.type in Transaction.TYPES }.minOfOrNull { it.date }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            val startDate = when {
                firstTx == null -> today.minusYears(1)
                synthetic -> minOf(firstTx, today.minusYears(1))
                else -> firstTx
            }
            val p1 = startDate.minusDays(10).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val syms = (tx.filter { it.type != Transaction.DIVIDEND }.map { it.ticker } + positions.map { it.ticker }).distinct()
            val sem = kotlinx.coroutines.sync.Semaphore(6)
            suspend fun hist(sym: String): DailyHistory? = sem.withPermit {
                runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(sym, p1, p2))) }.getOrNull()
            }
            val prices = kotlinx.coroutines.coroutineScope {
                syms.map { s -> async { s to hist(s) } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
            val bench = if (benchSymbol.isNotEmpty()) hist(benchSymbol) else null
            val curs = (prices.values.map { it.currency } + tx.map { it.currency } + listOfNotNull(bench?.currency) + base)
                .map { it.uppercase() }.filter { it != "EUR" && it.length == 3 }.distinct()
            val fxh = kotlinx.coroutines.coroutineScope {
                curs.map { c -> async { c to hist(FxRates.yahooSymbol(c)) } }.awaitAll()
            }.mapNotNull { (c, h) -> h?.let { c to it } }.toMap()
            val bookings = if (synthetic) {
                val d = prices.values.asSequence().flatMap { it.dates }.filter { it >= startDate.toString() }.minOrNull() ?: startDate.toString()
                com.terminalwidget.core.Analysis.openingBookings(gaps, prices, d) + tx
            } else tx
            val complete = prices.size == syms.size && fxh.size == curs.size && (benchSymbol.isEmpty() || bench != null)
            withContext(Dispatchers.Main.immediate) {
                _analysis.value = AnalysisData(false, prices, FxHistory(fxh, store.fx), bench, benchSymbol, synthetic, bookings,
                    if (complete) System.currentTimeMillis() else 0L, source)
            }
        }
    }

    // ---- Risiko / Rückblick (desktop Labor > Risiko, 28.3 Rückblick) ----
    data class RiskData(
        val loading: Boolean = false,
        val years: Int = 3,
        val benchSymbol: String = "URTH",
        val prices: Map<String, DailyHistory> = emptyMap(),
        val bench: DailyHistory? = null,
        val loadedAt: Long = 0,
        val symbols: List<String> = emptyList(),
    )

    private val _risk = MutableStateFlow(RiskData())
    val risk: StateFlow<RiskData> = _risk.asStateFlow()
    private var riskJob: Job? = null

    /** Daily histories of today's positions (and the benchmark) over [years]: the risk view works on today's weights. */
    fun loadRisk(years: Int = _risk.value.years, benchSymbol: String = _risk.value.benchSymbol, force: Boolean = false) {
        val cur = _risk.value
        val syms = store.positions.filter { it.shares > 0 }.map { it.ticker }.distinct().sorted()
        val fresh = cur.loadedAt > 0 && cur.years == years && cur.benchSymbol == benchSymbol && cur.symbols == syms &&
            System.currentTimeMillis() - cur.loadedAt < 30 * 60_000
        if (!force && (fresh || (cur.loading && cur.years == years && cur.benchSymbol == benchSymbol))) return
        riskJob?.cancel()
        _risk.update { it.copy(loading = true, years = years, benchSymbol = benchSymbol) }
        riskJob = viewModelScope.launch {
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val p1 = java.time.LocalDate.now().minusYears(years.toLong()).minusDays(10).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
            val sem = kotlinx.coroutines.sync.Semaphore(6)
            suspend fun hist(sym: String): DailyHistory? = sem.withPermit {
                runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(sym, p1, p2))) }.getOrNull()
            }
            val all = kotlinx.coroutines.coroutineScope {
                (syms + listOf(benchSymbol).filter { it.isNotEmpty() && it !in syms }).distinct().map { s -> async { s to hist(s) } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
            _risk.value = RiskData(false, years, benchSymbol, all.filterKeys { it in syms }, all[benchSymbol], System.currentTimeMillis(), syms)
        }
    }

    // ---- CSV import ----
    data class CsvReview(val table: CsvImport.Table, val columns: Map<String, Int>, val rows: List<CsvImport.Row>, val symbols: Map<String, String>)

    private val _csv = MutableStateFlow<CsvReview?>(null)
    val csv: StateFlow<CsvReview?> = _csv.asStateFlow()

    private suspend fun prepareCsv(t: CsvImport.Table) {
        val cols = CsvImport.guessColumns(t.headers)
        val rows = CsvImport.rows(t, cols, _state.value.base)
        // ISIN -> Yahoo symbol through the search (Get-YahooSymbolFromSearch)
        val isins = rows.map { it.ident }.filter(CsvImport::isIsin).distinct()
        val map = HashMap<String, String>()
        for (i in isins) {
            runCatching { YahooClient.search(i) }.getOrNull()?.firstOrNull()?.let { map[i] = it.symbol }
        }
        _csv.value = CsvReview(t, cols, rows, map)
    }

    fun cancelCsv() { _csv.value = null }

    /** Books the reviewed rows; duplicates are skipped. Positions are rebuilt for the tickers touched. */
    fun importCsv(review: CsvReview, updatePositions: Boolean, withCash: Boolean = false) {
        val old = store.transactions
        val add = ArrayList<Transaction>()
        review.rows.filter { it.ok && !it.cash }.forEach { r ->
            val sym = review.symbols[r.ident] ?: r.ident
            val t = Transaction(java.util.UUID.randomUUID().toString(), r.date, Yahoo.cleanSymbol(sym), r.type, r.shares, r.price, r.fee, r.currency,
                note = r.name.take(60), broker = r.broker)
            if (!Bookings.isDuplicate(old + add, t)) add.add(t)
        }
        // cash rows go to the cash account (switched on when chosen); bookings that exist now stay out of its balance
        val cashRows = review.rows.filter { it.ok && it.cash }
        var nCash = 0
        if (withCash && cashRows.isNotEmpty()) {
            var c = store.cash
            if (!c.enabled) c = c.switchOn(old, 0.0, today(), ::newId)
            val entries = c.entries.toMutableList()
            cashRows.forEach { r ->
                if (entries.none { it.date == r.date && it.kind == r.type && kotlin.math.abs(it.amount - r.amount) < 0.005 }) {
                    entries.add(CashEntry(newId(), r.date, r.type, r.amount, r.currency, r.name.take(60))); nCash++
                }
            }
            setCash(c.copy(entries = entries))
        }
        var all = old
        add.sortedBy { it.date }.forEach { all = all + Bookings.withRealized(all, it) }
        setTransactions(all)
        _csv.value = null
        val okTrades = review.rows.count { it.ok && !it.cash }
        val message = tr("{0} Buchungen übernommen", add.size) + (if (add.size < okTrades) tr(", Doppelte übersprungen") else "") +
            (if (nCash > 0) tr(", {0} Cash-Einträge", nCash) else "")
        _state.value = loadState().copy(message = message)
        val touched = add.filter { it.isTrade }.map { it.ticker.uppercase() }.toSet()
        if (!updatePositions || touched.isEmpty()) { refresh(); return }
        val previous = positionJob
        val depot = store
        positionJob = viewModelScope.launch {
            previous?.join()
            val note = rebuildPositions(depot, touched, add.map { it.id }.toSet())
            _state.update { it.copy(message = message + note) }
            refresh()
        }
    }

    // ---- Alerts ----
    private fun setAlerts(list: List<Alert>) {
        store.alerts = list
        _state.update { it.copy(alerts = list) }
        viewModelScope.launch { runCatching { com.terminalwidget.app.widget.AlertsWidget().updateAll(getApplication()) } }
    }

    /** Sets (or with [pct] <= 0 removes) the target weight of a position. */
    fun setRebalanceTarget(symbol: String, pct: Double) {
        val m = store.rebalanceTargets.toMutableMap()
        if (pct > 0 && pct <= 100) m[symbol] = pct else m.remove(symbol)
        store.rebalanceTargets = m
        _state.update { it.copy(rebalance = m) }
    }

    // ---- Chart lines (desktop drawings.json) ----
    /** A horizontal line at [price] in the chart currency [currency]. */
    fun addLine(symbol: String, price: Double, currency: String, text: String = "") {
        if (!price.isFinite() || price <= 0) return
        store.drawings = com.terminalwidget.core.Drawings.put(store.drawings, symbol,
            com.terminalwidget.core.Drawings.horizontal(price, currency, System.currentTimeMillis(), text.trim()))
        _state.update { it.copy(drawings = store.drawings) }
    }

    fun addDrawing(symbol: String, drawing: com.terminalwidget.core.Drawing) {
        store.drawings = com.terminalwidget.core.Drawings.put(store.drawings, symbol, drawing)
        _state.update { it.copy(drawings = store.drawings) }
    }

    fun removeDrawing(symbol: String, id: String) {
        val before = store.drawings
        store.drawings = com.terminalwidget.core.Drawings.remove(before, symbol, id)
        _state.update { it.copy(drawings = store.drawings) }
        _undo.value = Undo(tr("Linie gelöscht")) { store.drawings = before; _state.update { it.copy(drawings = before) } }
    }

    /** Desktop "Alarm auf diese Linie": a price alert on a horizontal line, a trend alert on a trend line. */
    fun alertFromLine(symbol: String, d: com.terminalwidget.core.Drawing) {
        val q = _state.value.quotes[symbol] ?: run { _state.update { it.copy(message = tr("Erst Kurs laden, dann Alarm anlegen")) }; return }
        val cur = d.currency.ifBlank { q.currency }
        val price = _state.value.fx.convert(q.price, q.currency, cur)
            ?: run { _state.update { it.copy(message = tr("Kein Wechselkurs für {0} – bitte aktualisieren", cur)) }; return }
        val a = com.terminalwidget.core.Alerts.fromLine(java.util.UUID.randomUUID().toString(), symbol, d, price, cur)
            ?: run { _state.update { it.copy(message = tr("Für diese Zeichnung gibt es keinen Alarm")) }; return }
        saveAlert(a)
        _state.update { it.copy(message = tr("Alarm angelegt: ") + com.terminalwidget.core.Alerts.describe(a)) }
    }

    /** Adds or replaces an alert. A trailing stop starts at today's price. */
    fun saveAlert(a: Alert) {
        val st = _state.value.evaluate(a)
        val withPeak = if (a.kind == com.terminalwidget.core.AlertKind.TRAIL && !st.peak.isNaN() && a.peak <= 0) a.copy(peak = st.peak) else a
        val list = store.alerts
        val i = list.indexOfFirst { it.id == a.id }
        setAlerts(if (i < 0) list + withPeak else list.toMutableList().also { it[i] = withPeak })
        if (a.ticker !in _state.value.quotes && !a.kind.portfolio) refresh()
    }

    fun deleteAlert(id: String) {
        val before = store.alerts
        val index = before.indexOfFirst { it.id == id }
        if (index < 0) return
        val removed = before[index]
        _undo.value = Undo(tr("Alarm gelöscht")) {
            val current = store.alerts
            if (current.none { it.id == id }) setAlerts(current.toMutableList().apply { add(minOf(index, size), removed) })
        }
        setAlerts(before.filterNot { it.id == id })
    }

    fun rearmAlert(id: String) = setAlerts(store.alerts.map { if (it.id == id) it.copy(triggered = false, snoozeUntil = 0, peak = if (it.kind == com.terminalwidget.core.AlertKind.TRAIL) 0.0 else it.peak) else it })

    fun snoozeAlert(id: String, kind: String) {
        val until = Alerts.snoozeUntil(kind, System.currentTimeMillis())
        setAlerts(store.alerts.map { if (it.id == id) it.copy(snoozeUntil = until) else it })
    }

    fun clearAlertLog() {
        store.alertLog = emptyList()
        _state.update { it.copy(alertLog = emptyList()) }
    }

    // ---- Chart ----
    fun setChartOptions(o: ChartOptions) {
        val reload = o.showExtended != _chart.value.options.showExtended
        store.chartOptions = o
        _chart.update { it.copy(options = o) }
        if (reload && _chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol)
    }

    private var chartLive: Job? = null

    /**
     * Keeps the open chart current: intraday charts reload every minute, longer ranges every 5 minutes,
     * without the loading bar and without losing the zoom. Stops with [stopChartLive] or the next [openChart].
     */
    fun startChartLive() {
        chartLive?.cancel()
        chartLive = viewModelScope.launch {
            while (isActive) {
                val c = _chart.value
                delay(com.terminalwidget.core.Freshness.chartReloadSeconds(c.timeframe) * 1000L)
                val now = _chart.value
                if (now.symbol.isEmpty() || now.loading || now.symbol != c.symbol || now.timeframe != c.timeframe) continue
                val r = runCatching { YahooClient.chart(now.symbol, now.timeframe, now.options.showExtended) }.getOrNull() ?: continue
                _chart.update { cur -> if (cur.symbol == now.symbol && cur.timeframe == now.timeframe && !cur.loading && cur.options.showExtended == now.options.showExtended) cur.copy(series = r, error = null) else cur }
            }
        }
    }

    fun stopChartLive() { chartLive?.cancel(); chartLive = null }

    fun openChart(symbol: String, tf: Timeframe = _chart.value.timeframe) {
        chartJob?.cancel()
        store.timeframe = tf
        val keep = if (_chart.value.symbol == symbol && _chart.value.timeframe == tf) _chart.value.series else null
        val opts = _chart.value.options
        val cmpList = store.compare
        val keepCmp = if (_chart.value.timeframe == tf) _chart.value.compare.filterKeys { it in cmpList && it != symbol } else emptyMap()
        _chart.value = ChartState(symbol, tf, keep, loading = true, options = opts, compareList = cmpList, compare = keepCmp)
        chartJob = viewModelScope.launch {
            val main = async { runCatching { YahooClient.chart(symbol, tf, opts.showExtended) } }
            val cmp = cmpList.filter { it != symbol }.map { c -> async { c to runCatching { YahooClient.chart(c, tf, false) }.getOrNull() } }
            val r = main.await()
            val got = cmp.awaitAll().mapNotNull { (c, s) -> s?.let { c to it } }.toMap()
            _chart.update {
                it.copy(
                    series = r.getOrNull() ?: it.series,
                    loading = false,
                    error = if (r.getOrNull() == null) tr("Chart konnte nicht geladen werden") else null,
                    compare = it.compare + got,
                )
            }
        }
    }

    /** Adds or removes a comparison ticker (at most 3); "" removes all. */
    fun toggleCompare(symbol: String) {
        val list = if (symbol.isBlank()) emptyList() else Charts.toggleCompare(store.compare, symbol)
        if (list.size == store.compare.size && symbol.isNotBlank() && Yahoo.cleanSymbol(symbol) !in store.compare) {
            _state.update { it.copy(message = tr("Höchstens 3 Vergleichswerte")) }
            return
        }
        store.compare = list
        _chart.update { it.copy(compareList = list) }
        if (_chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol)
    }


    // ---- Cash account (desktop v5.0) ----
    private fun setCash(c: CashAccount) { store.cash = c; _state.update { it.copy(cash = c) } }
    private fun newId() = java.util.UUID.randomUUID().toString().replace("-", "")
    private fun today() = java.time.LocalDate.now().toString()

    fun cashSwitch(on: Boolean, startBalance: Double = 0.0) {
        val c = store.cash
        setCash(if (on) c.switchOn(store.transactions, startBalance, today(), ::newId) else c.copy(enabled = false))
    }

    fun cashSetCurrency(cur: String) = setCash(store.cash.copy(currency = cur))
    fun cashSetFromTrades(on: Boolean) = setCash(store.cash.copy(fromTrades = on))

    /** [amount] is positive; the kind decides the sign. */
    fun cashAdd(kind: String, amount: Double, note: String, date: String) {
        val sign = CashAccount.MANUAL.firstOrNull { it.first == kind }?.second ?: 1
        val c = store.cash
        setCash(c.copy(entries = c.entries + CashEntry(newId(), date.ifBlank { today() }, kind, sign * kotlin.math.abs(amount), c.currency, note.trim())))
    }

    /** Balance as the bank shows it; the difference is booked as a correction. */
    fun cashSetBalance(target: Double) {
        val info = _state.value.cashInfo ?: return
        val diff = target - info.balance
        if (kotlin.math.abs(diff) < 0.005) return
        val c = store.cash
        setCash(c.copy(entries = c.entries + CashEntry(newId(), today(), CashAccount.CORRECTION, diff, c.currency, tr("gesetzt auf ") + com.terminalwidget.core.Fmt.number(target, 2))))
    }

    fun cashDelete(id: String) {
        val c = store.cash
        setCash(c.copy(entries = c.entries.filterNot { it.id == id }))
    }

    // ---- Backup of all app data ----
    /** Format and password chosen for the next export. Kept in memory only, never saved. */
    private var exportPlan: Pair<BackupFile.Form, String>? = null

    /** Remembers what to write and returns the suggested file name. */
    fun planExport(form: BackupFile.Form, pass: String): String {
        exportPlan = form to pass
        return "TerminalWidget-${com.terminalwidget.core.SyncLog.fileSafe(store.deviceName)}-${java.time.LocalDate.now()}.${form.extension}"
    }

    /** Writes everything the app stores (no Flex token) into the file the person just created, or drops the plan. */
    fun exportBackup(uri: Uri?) {
        val plan = exportPlan
        exportPlan = null
        if (uri == null) return
        val resolver = getApplication<Application>().contentResolver
        fun discard() = runCatching { android.provider.DocumentsContract.deleteDocument(resolver, uri) }
        viewModelScope.launch {
            if (plan == null) {
                // Android ended the app while the file dialog was open: the password is gone, so nothing is written unencrypted
                withContext(Dispatchers.IO) { discard() }
                _state.update { it.copy(message = tr("Die Sicherung wurde unterbrochen. Bitte noch einmal starten.")) }
                return@launch
            }
            val (form, pass) = plan
            val ok = withContext(Dispatchers.Default) {
                runCatching {
                    val names = store.everyDepot().map { d -> (store.depots.firstOrNull { it.id == d.depot }?.name ?: store.homeName) to d }
                    val tables = if (form == BackupFile.Form.ZIP && pass.isEmpty()) mapOf(
                        tr("Buchungen") + ".csv" to BackupFile.transactions(names.map { (n, d) -> n to d.transactions }),
                        tr("Positionen") + ".csv" to BackupFile.positions(names.map { (n, d) -> n to d.positions })) else emptyMap()
                    val bytes = BackupFile.build(Backup.encode(store), form, pass, tables)
                    withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null }
                }.getOrDefault(false).also { if (!it) discard() }
            }
            _state.update { it.copy(message = if (ok) tr("Sicherung gespeichert") else tr("Sicherung konnte nicht geschrieben werden")) }
        }
    }

    private val _pendingBackup = MutableStateFlow<String?>(null)
    /** A backup file waiting for the person's confirmation (it replaces all data). */
    val pendingBackup: StateFlow<String?> = _pendingBackup.asStateFlow()

    fun confirmBackup(ok: Boolean) {
        val text = _pendingBackup.value ?: return
        _pendingBackup.value = null
        if (!ok) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = getApplication<Application>().filesDir
                    val tmp = java.io.File(dir, "vor-wiederherstellung.tmp")
                    tmp.writeText(Backup.encode(store))
                    tmp.renameTo(java.io.File(dir, "vor-wiederherstellung.json"))
                }.getOrDefault(false)
            }
            // StateFlow.update can retry its lambda. Restore exactly once outside it.
            val message = if (saved) restoreBackup(text) else tr("Keine Sicherheitskopie möglich – Wiederherstellung abgebrochen")
            _state.update { it.copy(message = message) }
        }
    }

    private fun restoreBackup(text: String): String {
        val n = Backup.restore(store, text) ?: return tr("Sicherung konnte nicht gelesen werden")
        store = store.of(store.activeDepot)
        resetDepotViews()
        CloudManager.observe(getApplication())
        _state.value = loadState()
        _undo.value = null
        _chart.update { it.copy(options = store.chartOptions, timeframe = store.timeframe, series = null, compare = emptyMap()) }
        if (_chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol)
        refresh()
        return n
    }

    // ---- IBKR Flex import (read-only) ----
    data class IbkrUi(
        val status: String = "",
        val problem: Boolean = false,
        val busy: Boolean = false,
        val report: FlexReport? = null,
        val symbols: Map<String, String> = emptyMap(),
        val plan: List<PlanRow> = emptyList(),
        /** plan index -> chosen; rows that are not new start unchecked */
        val use: Set<Int> = emptySet(),
        val checks: List<PositionCheck>? = null,
        val result: String = "",
        val withCash: Boolean = false,
        val cashPlan: List<CashPlanRow> = emptyList(),
        val cashUse: Set<Int> = emptySet(),
    )

    private val _ibkr = MutableStateFlow(IbkrUi())
    val ibkr: StateFlow<IbkrUi> = _ibkr.asStateFlow()
    private var ibkrJob: Job? = null

    /** Connection card: is a token stored, last sync, auto sync, a report waiting for review. */
    data class IbkrConn(
        val connected: Boolean = false, val query: String = "", val account: String = "", val lastSync: Long = 0,
        val lastNew: Int = 0, val error: String = "", val auto: Boolean = false, val pending: Boolean = false,
        val depot: String = Store.HOME,
    )
    private val _conn = MutableStateFlow(IbkrConn())
    val ibkrConn: StateFlow<IbkrConn> = _conn.asStateFlow()

    fun ibkrConnRefresh() {
        _conn.value = IbkrConn(
            connected = store.ibkrToken.isNotEmpty() && store.ibkrQuery.isNotEmpty(), query = store.ibkrQuery,
            account = store.ibkrAccount, lastSync = store.ibkrLastSync, lastNew = store.ibkrLastNew, error = store.ibkrLastError,
            auto = store.ibkrAuto, pending = com.terminalwidget.app.data.IbkrSync.pendingFile(getApplication()).exists(),
            depot = store.ibkrDepot,
        )
    }

    /** Market tab: quotes of indices, sectors, FX, commodities and crypto (local display cache). */
    data class MarketData(val loading: Boolean = false, val quotes: Map<String, Quote> = emptyMap(), val loadedAt: Long = 0)
    private val _market = MutableStateFlow(MarketData())
    val market: StateFlow<MarketData> = _market.asStateFlow()
    private var marketJob: Job? = null

    private val marketTimes = mutableMapOf<String, Long>()
    private var loadingOverview = false
    fun loadMarket(force: Boolean = false, overview: Boolean = false, sectors: Boolean = false) {
        val cur = _market.value
        if (cur.loading && (overview || !loadingOverview)) return
        loadingOverview = overview
        val markets = com.terminalwidget.app.ui.Markets
        val now = System.currentTimeMillis()
        val requested = when {
            !overview -> markets.symbols
            sectors -> markets.overview + markets.sectors
            else -> markets.overview
        }
        val symbols = requested.filter {
            force || now - (marketTimes[it] ?: 0L) >= 3 * 60_000
        }
        if (symbols.isEmpty()) return
        marketJob?.cancel()
        _market.update { it.copy(loading = true) }
        marketJob = viewModelScope.launch {
            val got = com.terminalwidget.app.data.MarketGateway.load(getApplication(), symbols, force = force)
            val cache = if (cur.quotes.isEmpty()) withContext(Dispatchers.IO) {
                StateCodec.decodeQuotes(store.prefs.getString("market.cache", null)).associateBy { it.symbol }
            } else cur.quotes
            val quotes = cache + got
            for (symbol in got.keys) marketTimes[symbol] = now
            val time = if (got.size == symbols.size) now else 0L
            withContext(Dispatchers.IO) {
                if (got.isNotEmpty()) store.prefs.edit().putString("market.cache", StateCodec.encodeQuotes(quotes.values)).apply()
            }
            _market.value = MarketData(false, quotes, if (overview) cur.loadedAt else time)
        }
    }

    /** Chart over the whole screen (landscape, system bars hidden). */
    private val _chartFull = MutableStateFlow(false)
    val chartFull: StateFlow<Boolean> = _chartFull.asStateFlow()
    fun setChartFull(on: Boolean) { _chartFull.value = on }

    /** Set once the app lock was passed in this process. */
    var unlocked = false

    /** Morning / evening report switches. */
    private val _report = MutableStateFlow(store.reportMorning to store.reportEvening)
    val report: StateFlow<Pair<Boolean, Boolean>> = _report.asStateFlow()
    fun setReport(morning: Boolean, evening: Boolean) {
        store.reportMorning = morning; store.reportEvening = evening
        _report.value = morning to evening
        com.terminalwidget.app.data.ReportWorker.schedule(getApplication())
    }
    private val _exDays = MutableStateFlow(store.dividendReminder)
    val exDays: StateFlow<Boolean> = _exDays.asStateFlow()
    fun setExDays(on: Boolean) { store.dividendReminder = on; _exDays.value = on }
    private val _backupPassSet = MutableStateFlow(store.backupEncrypted)
    val backupPassSet: StateFlow<Boolean> = _backupPassSet.asStateFlow()
    fun setBackupPass(p: String) {
        val saved = store.saveBackupPass(p)
        _backupPassSet.value = store.backupEncrypted
        _state.update { it.copy(message = if (!saved) tr("Passwort konnte nicht sicher gespeichert werden. Die bisherige Einstellung bleibt.") else if (p.isEmpty()) tr("Sicherungen werden nicht mehr verschlüsselt") else tr("Neue automatische Sicherungen sind verschlüsselt. Passwort gut merken: ohne es sind sie nicht lesbar.")) }
    }
    private val _quiet = MutableStateFlow(store.quietHours)
    val quiet: StateFlow<String> = _quiet.asStateFlow()
    fun setQuiet(spec: String) { store.quietHours = spec; _quiet.value = spec }
    fun testReport() { viewModelScope.launch { com.terminalwidget.app.data.ReportWorker.test(getApplication()) } }

    private val _appLock = MutableStateFlow(store.appLock)
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    /** Turns the app lock on only when the phone has a fingerprint, face or screen lock set up. */
    fun setAppLock(on: Boolean) {
        if (on) {
            val bm = androidx.biometric.BiometricManager.from(getApplication())
            val r = bm.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            if (r != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                _state.update { it.copy(message = tr("Auf dem Handy ist keine Displaysperre oder kein Fingerabdruck eingerichtet")) }
                return
            }
        }
        store.appLock = on
        _appLock.value = on
        unlocked = true // the person is in the app right now
    }

    /** Automatic daily backup: folder label ("" = off), last run, last error. */
    data class BackupConn(val folder: String = "", val last: Long = 0, val error: String = "")
    private val _backupConn = MutableStateFlow(BackupConn())
    val backupConn: StateFlow<BackupConn> = _backupConn.asStateFlow()

    fun backupConnRefresh() {
        val d = store.autoBackupDir
        _backupConn.value = BackupConn(if (d.isEmpty()) "" else com.terminalwidget.app.data.AutoBackup.folderLabel(d), store.autoBackupLast, store.autoBackupError)
    }

    fun autoBackupFolder(uri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        store.autoBackupDir = uri.toString()
        com.terminalwidget.app.data.AutoBackup.schedule(app, true)
        autoBackupNow()
    }

    fun autoBackupNow() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { com.terminalwidget.app.data.AutoBackup.run(getApplication()) }
            backupConnRefresh()
            _state.update { it.copy(message = if (ok) tr("Sicherung gespeichert") else tr("Sicherung fehlgeschlagen: {0}", store.autoBackupError)) }
        }
    }

    fun autoBackupOff() {
        val app = getApplication<Application>()
        store.autoBackupDir.takeIf { it.isNotEmpty() }?.let { d ->
            runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(d), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
        store.autoBackupDir = ""; store.autoBackupError = ""
        com.terminalwidget.app.data.AutoBackup.schedule(app, false)
        backupConnRefresh()
    }

    // ---- Desktop sync (folder with the desktop's mirror ZIP) ----
    data class SyncConn(val folder: String = "", val seen: String = "", val last: Long = 0, val error: String = "", val auto: Boolean = true, val busy: Boolean = false)
    data class SyncReview(val bundle: com.terminalwidget.core.DesktopSync.Bundle, val parts: List<com.terminalwidget.core.DesktopSync.Part>, val use: Set<String>, val before: com.terminalwidget.core.DesktopSync.Current? = null)

    private val _syncConn = MutableStateFlow(SyncConn())
    val syncConn: StateFlow<SyncConn> = _syncConn.asStateFlow()
    private val _syncReview = MutableStateFlow<SyncReview?>(null)
    val syncReview: StateFlow<SyncReview?> = _syncReview.asStateFlow()
    private var syncStartChecked = false

    fun syncConnRefresh(busy: Boolean = false) {
        val d = store.syncDir
        _syncConn.value = SyncConn(if (d.isEmpty()) "" else com.terminalwidget.app.data.DesktopSyncData.folderLabel(d), store.syncSeen, store.syncLast, store.syncError, store.syncAuto, busy)
    }

    fun syncFolder(uri: Uri) {
        runCatching { getApplication<Application>().contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { getApplication<Application>().contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        store.syncDir = uri.toString(); store.syncSeen = ""; store.syncError = ""
        syncCheck(true)
    }

    fun syncOff() {
        val d = store.syncDir
        if (d.isNotEmpty() && d != store.autoBackupDir) runCatching {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(d), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        store.syncDir = ""; store.syncError = ""
        syncConnRefresh()
    }

    /** Phone -> folder: a copy of the phone's data as a new file. Opt-in by tapping; nothing in the folder is overwritten. */
    fun syncExport() {
        if (store.syncDir.isEmpty() || _syncConn.value.busy) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { com.terminalwidget.app.data.DesktopSyncData.writeExport(getApplication(), store.syncDir, com.terminalwidget.app.data.Backup.encode(store)) }
            }
            val msg = r.fold({ tr("Handy-Daten geschrieben: {0}", it) }, { tr("Export fehlgeschlagen: ") + (com.terminalwidget.core.DesktopSync.errorText(it)) })
            _state.update { it.copy(message = msg) }
        }
    }

    fun syncSetAuto(on: Boolean) { store.syncAuto = on; syncConnRefresh() }

    /** Once per app start: a newer desktop state in the folder opens the review. */
    fun syncOnStart() {
        if (syncStartChecked) return
        syncStartChecked = true
        syncConnRefresh()
        if (store.syncDir.isNotEmpty() && store.syncAuto) syncCheck(false)
    }

    fun syncCheck(manual: Boolean) {
        if (store.syncDir.isEmpty() || _syncConn.value.busy) return
        syncConnRefresh(busy = true)
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { com.terminalwidget.app.data.DesktopSyncData.find(getApplication(), store.syncDir) }
            }
            found.exceptionOrNull()?.let { e ->
                store.syncError = com.terminalwidget.core.DesktopSync.errorText(e)
                syncConnRefresh()
                if (manual) _state.update { it.copy(message = tr("Desktop-Sync: {0}", store.syncError)) }
                return@launch
            }
            store.syncError = ""
            val f = found.getOrNull()
            if (f == null) {
                syncConnRefresh()
                if (manual) _state.update { it.copy(message = tr("Im Ordner liegt keine Desktop-Sicherung (TerminalWidget_Sicherung_….zip)")) }
                return@launch
            }
            if (!manual && f.stamp <= store.syncSeen) { syncConnRefresh(); return@launch }
            openSyncReview(f.files, f.name, f.stamp, manual)
            syncConnRefresh()
        }
    }

    /** The desktop's folder copy only holds its main depot, so it is compared with the main depot whatever is shown. */
    private fun syncSnapshot() = store.of(Store.HOME).let { home -> com.terminalwidget.core.DesktopSync.Current(
        home.watchlist, home.positions, home.transactions, home.alerts, home.cash, home.savingsPlans, home.notes, home.targets, home.drawings) }

    private fun openSyncReview(files: Map<String, String>, name: String, stamp: String, manual: Boolean) {
        val b = com.terminalwidget.core.DesktopSync.read(files, name, stamp, store.baseCurrency)
        if (b.empty) { if (manual) _state.update { it.copy(message = tr("In {0} sind keine Desktop-Daten", name)) }; return }
        val before = syncSnapshot()
        val parts = com.terminalwidget.core.DesktopSync.parts(b, before)
        if (parts.none { it.changed && it.key != "events" }) {
            b.events?.let { ev -> store.events = store.events + ev; _state.update { it.copy(events = store.events) } }
            store.syncSeen = maxOf(store.syncSeen, stamp)
            if (manual) _state.update { it.copy(message = tr("Schon auf dem Stand vom Desktop (") + com.terminalwidget.core.DesktopSync.stampLabel(stamp) + ")") }
            return
        }
        _syncReview.value = SyncReview(b, parts, com.terminalwidget.core.DesktopSync.defaultSelection(parts), before)
    }

    fun syncToggle(key: String) {
        _syncReview.update { r -> r?.copy(use = if (key in r.use) r.use - key else r.use + key) }
    }

    /** [ok] false: skip this desktop state (asks again only for a newer one). */
    fun syncApply(ok: Boolean) {
        val r = _syncReview.value ?: return
        _syncReview.value = null
        val b = r.bundle
        if (!ok || r.use.isEmpty()) {
            store.syncSeen = maxOf(store.syncSeen, b.stamp)
            syncConnRefresh()
            return
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val file = android.util.AtomicFile(java.io.File(getApplication<Application>().filesDir, "vor-desktop-sync.json"))
                runCatching {
                    val bytes = Backup.encode(store).toByteArray()
                    val stream = file.startWrite()
                    try {
                        stream.write(bytes)
                        file.finishWrite(stream)
                    } catch (e: Exception) {
                        file.failWrite(stream)
                        throw e
                    }
                    file.readFully().contentEquals(bytes)
                }.getOrDefault(false)
            }
            if (!saved || syncSnapshot() != r.before) {
                _state.update { it.copy(message = if (!saved) tr("Sicherung fehlgeschlagen – keine Daten übernommen.")
                    else tr("Daten geändert – Desktop-Sync bitte erneut prüfen.")) }
                syncConnRefresh()
                return@launch
            }
            val done = ArrayList<String>()
            fun on(k: String) = k in r.use
            val positions = b.positions?.takeIf { on("positions") }?.also { done += tr("Depot") }
            val trades = b.transactions?.takeIf { on("transactions") }?.also { done += tr("Buchungen") }
            val plans = b.plans?.takeIf { on("plans") }?.also { done += tr("Sparpläne") }
            val home = store.of(Store.HOME)
            if (done.isNotEmpty() && !home.savePortfolioSnapshot(
                    trades?.sortedWith(compareBy({ it.date }, { it.id })) ?: home.transactions,
                    positions ?: home.positions, plans ?: home.savingsPlans)) {
                _state.update { it.copy(message = tr("Desktop-Sync konnte nicht gespeichert werden.")) }
                return@launch
            }
            if (on("cash")) b.cash?.let { home.cash = it; done += "Cash" }
            if (on("alerts")) b.alerts?.let { list ->
                // keep the phone's trigger state for alerts that are the same
                val mine = store.alerts.associateBy { it.id }
                store.alerts = list.map { a -> mine[a.id]?.takeIf { it.condition == a.condition && it.target == a.target }
                    ?.let { m -> a.copy(triggered = m.triggered, triggeredAt = m.triggeredAt, snoozeUntil = m.snoozeUntil, peak = maxOf(m.peak, a.peak)) } ?: a }
                done += tr("Alarme")
            }
            if (on("watchlist")) b.watchlist?.let { store.watchlist = it; done += "Watchlist" }
            if (on("targets")) b.targets?.let { store.targets = it; done += tr("Zielkurse") }
            if (on("notes")) b.notes?.let { store.notes = it; done += tr("Notizen") }
            if (on("drawings")) b.drawings?.let { store.drawings = it; done += tr("Chart-Linien") }
            if (on("events")) b.events?.let { store.events = store.events + it }
            store.syncSeen = maxOf(store.syncSeen, b.stamp)
            store.syncLast = System.currentTimeMillis()
            _state.value = loadState().copy(message = tr("Vom Desktop übernommen: ") + done.joinToString(", ").ifEmpty { tr("Termine") })
            syncConnRefresh()
            refresh()
        }
    }

    fun ibkrSetAuto(on: Boolean) {
        store.ibkrAuto = on
        com.terminalwidget.app.data.IbkrSync.schedule(getApplication(), on)
        ibkrConnRefresh()
    }

    fun ibkrDisconnect() {
        store.ibkrToken = ""; store.ibkrQuery = ""; store.ibkrAuto = false
        store.ibkrAccount = ""; store.ibkrLastSync = 0; store.ibkrLastError = ""; store.ibkrLastNew = 0
        com.terminalwidget.app.data.IbkrSync.schedule(getApplication(), false)
        com.terminalwidget.app.data.IbkrSync.pendingFile(getApplication()).delete()
        _ibkr.value = IbkrUi()
        ibkrConnRefresh()
    }

    /** Opens the report the background sync kept for review. */
    fun ibkrOpenPending() {
        val f = com.terminalwidget.app.data.IbkrSync.pendingFile(getApplication())
        if (!f.exists()) return
        _ibkr.update { IbkrUi(status = tr("Bericht wird geladen …"), busy = true) }
        viewModelScope.launch {
            val xml = runCatching { f.readText() }.getOrNull()
            f.delete()
            if (xml != null) ibkrLoad(xml) else _ibkr.update { it.copy(busy = false) }
            ibkrConnRefresh()
        }
    }

    val ibkrQuery: String get() = store.ibkrQuery
    val ibkrHasToken: Boolean get() = store.ibkrToken.isNotEmpty()

    fun ibkrFetch(tokenInput: String, query: String, remember: Boolean) {
        if (ibkrJob?.isActive == true) { ibkrJob?.cancel(); _ibkr.update { it.copy(busy = false, status = tr("Abruf abgebrochen.")) }; return }
        val token = tokenInput.trim().ifEmpty { store.ibkrToken }
        if (!Ibkr.validToken(token)) { _ibkr.update { it.copy(status = tr("Bitte den Flex-Token eintragen (nur Ziffern und Buchstaben)."), problem = true) }; return }
        if (!Ibkr.validQuery(query)) { _ibkr.update { it.copy(status = tr("Bitte die Query-ID eintragen (eine Zahl)."), problem = true) }; return }
        store.ibkrQuery = query.trim()
        store.ibkrToken = if (remember) token else ""
        _ibkr.update { IbkrUi(status = tr("Bericht wird bei IBKR angefordert …"), busy = true) }
        ibkrJob = viewModelScope.launch {
            try {
                val xml = IbkrClient.fetch(token, query.trim()) { msg -> _ibkr.update { it.copy(status = msg) } }
                showIbkrDepot()
                val r = Ibkr.parseReport(xml, Ibkr.knownIds(store.transactions, store.cash.entries))
                com.terminalwidget.app.data.IbkrSync.record(store, r.takeIf { it.ok }, if (r.ok) "" else r.error)
                com.terminalwidget.app.data.IbkrSync.pendingFile(getApplication()).delete()
                ibkrLoad(xml)
            } catch (e: IbkrClient.FlexException) {
                com.terminalwidget.app.data.IbkrSync.record(store, null, e.message.orEmpty())
                _ibkr.update { it.copy(busy = false, problem = true, status = tr("Abruf fehlgeschlagen: {0}", e.message)) }
            }
            ibkrConnRefresh()
        }
    }

    /** XML text (fetched or from a file) -> preview. */
    private suspend fun ibkrLoad(xml: String) {
        showIbkrDepot()
        val r = Ibkr.parseReport(xml, Ibkr.knownIds(store.transactions, store.cash.entries))
        if (!r.ok) { _ibkr.update { it.copy(busy = false, problem = true, status = r.error) }; return }
        val symbols = HashMap(store.ibkrSymbols)
        // unknown exchanges: look the ISIN up once
        val need = HashMap<String, String>()
        // no exchange and no ISIN (e.g. EUR without "Listing Exchange"): search the ticker itself
        r.trades.forEach { t -> val k = Ibkr.key(t); if (k !in symbols && Ibkr.symbol(t.ident, t.exchange, t.currency).isEmpty()) need[k] = if (CsvImport.isIsin(t.isin)) t.isin else t.ident }
        r.positions.forEach { p -> val k = Ibkr.key(p); if (k !in symbols && Ibkr.symbol(p.ident, p.exchange, p.currency).isEmpty()) need[k] = if (CsvImport.isIsin(p.isin)) p.isin else p.ident }
        for ((k, isin) in need) runCatching { YahooClient.search(isin) }.getOrNull()?.firstOrNull()?.let { symbols[k] = it.symbol }
        val plan = Ibkr.plan(r, store.transactions, symbols)
        val withCash = store.cash.enabled
        val cashPlan = Ibkr.cashPlan(r, store.cash.entries, withCash)
        _ibkr.value = IbkrUi(
            status = ibkrSummary(r, plan), problem = r.warnings.isNotEmpty(), report = r, symbols = symbols,
            plan = plan, use = plan.indices.filter { plan[it].use }.toSet(),
            withCash = withCash, cashPlan = cashPlan, cashUse = cashPlan.indices.filter { cashPlan[it].use }.toSet(),
        )
    }

    private fun ibkrSummary(r: FlexReport, plan: List<PlanRow>): String {
        val lines = ArrayList<String>()
        lines += tr("Konto {0}", r.accounts.joinToString(", ")) + (if (r.from.isNotEmpty() && r.to.isNotEmpty()) tr(", {0} bis {1}", com.terminalwidget.app.ui.shortDate(r.from), com.terminalwidget.app.ui.shortDate(r.to)) else "") + tr(": {0} neue Buchungen", plan.count { it.state == PlanState.NEW }) +
            (if (r.known > 0) tr(", {0} schon importiert", r.known) else "") + (if (plan.any { it.state == PlanState.NOSYM }) tr(", {0} ohne Symbol", plan.count { it.state == PlanState.NOSYM }) else "")
        val cash = r.cash.count { !it.known }
        if (cash > 0) lines += tr("{0} Cash-Bewegungen (Einzahlungen, Zinsen, Gebühren)", cash) + if (store.cash.enabled) tr(" für das Cash-Konto.") else tr(": mit dem Haken unten ins Cash-Konto übernehmen.")
        if (r.skipped.isNotEmpty()) lines += tr("Übersprungen: ") + r.skipped.entries.joinToString(", ") { "${it.key} ${it.value}×" }
        lines += r.warnings.take(3)
        return lines.joinToString("\n")
    }

    fun ibkrToggle(i: Int) = _ibkr.update { u -> u.copy(use = if (i in u.use) u.use - i else u.use + i) }
    fun ibkrToggleCash(i: Int) = _ibkr.update { u -> u.copy(cashUse = if (i in u.cashUse) u.cashUse - i else u.cashUse + i) }

    fun ibkrSetWithCash(on: Boolean) = _ibkr.update { u ->
        val r = u.report ?: return@update u
        val plan = Ibkr.cashPlan(r, store.cash.entries, on)
        u.copy(withCash = on, cashPlan = plan, cashUse = plan.indices.filter { plan[it].use }.toSet())
    }

    fun ibkrSetSymbol(key: String, symbol: String) {
        val u = _ibkr.value
        val r = u.report ?: return
        val symbols = u.symbols + (key to Yahoo.cleanSymbol(symbol))
        val plan = Ibkr.plan(r, store.transactions, symbols)
        val use = u.use.filter { plan[it].state != PlanState.NOSYM }.toSet() + plan.indices.filter { u.plan[it].state == PlanState.NOSYM && plan[it].use }
        _ibkr.value = u.copy(symbols = symbols, plan = plan, use = use)
    }

    fun ibkrClose() { ibkrJob?.cancel(); _ibkr.value = IbkrUi() }

    /** Books the chosen rows, rebuilds their positions, compares with IBKR and optionally takes over IBKR's positions. */
    fun ibkrImport(applyPositions: Boolean) {
        val ui = _ibkr.value
        val report = ui.report ?: return
        if (ui.busy) return // a second tap while the splits are loading
        val chosen = ui.use.mapNotNull { ui.plan.getOrNull(it) }.filter { it.symbol.isNotEmpty() }
            .map { Ibkr.toTransaction(it.item, it.symbol, "") }
        val bookings = store.transactions + chosen
        val tickers = (if (report.hasPositions) bookings else chosen).filter { it.isTrade }.map { it.ticker.uppercase() }.toSet()
        _ibkr.value = ui.copy(busy = true, status = tr("Splits werden geprüft …"), problem = false)
        ibkrJob = viewModelScope.launch {
            val splits = SplitData.load(bookings, tickers)
            // closed or replaced while loading: nothing has been booked yet
            if (_ibkr.value.report !== report) return@launch
            _ibkr.update { it.copy(busy = false, status = "") }
            ibkrBook(applyPositions, splits)
        }
    }

    private fun ibkrBook(applyPositions: Boolean, splits: SplitData.Result) {
        store.ibkrLastNew = 0
        ibkrConnRefresh()
        val u = _ibkr.value
        val r = u.report ?: return
        val ids = Ibkr.ImportIds(store.transactions, store.cash.entries)
        val rows = u.use.sorted().mapNotNull { u.plan.getOrNull(it) }.filter {
            it.state != PlanState.KNOWN && it.symbol.isNotEmpty() && ids.accept(it.item.ids)
        }
        val withPos = r.hasPositions && applyPositions
        val cashRows = if (u.withCash) u.cashUse.sorted().mapNotNull { u.cashPlan.getOrNull(it) }.filter { it.state == CashPlanState.NEW && ids.accept(it.item.ids) } else emptyList()
        if (rows.isEmpty() && !withPos && cashRows.isEmpty()) { _ibkr.update { it.copy(status = tr("Nichts ausgewählt."), problem = true) }; return }
        if (cashRows.isNotEmpty()) {
            // kept in its own currency; the account converts when it shows the balance
            var c = store.cash
            if (!c.enabled) c = c.switchOn(store.transactions, 0.0, today(), ::newId)
            setCash(c.copy(entries = c.entries + cashRows.map { Ibkr.toCashEntry(it.item, newId()) }))
        }
        var all = store.transactions
        val syms = HashSet<String>()
        rows.forEach { row ->
            val t = Ibkr.toTransaction(row.item, row.symbol, java.util.UUID.randomUUID().toString())
            all = all + Bookings.withRealized(all, t, splits.splits[t.ticker.uppercase()].orEmpty())
            if (t.isTrade) syms.add(t.ticker.uppercase())
        }
        setTransactions(all)
        // remember the symbols for the next import
        val map = HashMap(store.ibkrSymbols)
        u.plan.forEach { if (it.symbol.isNotEmpty()) map[Ibkr.key(it.item)] = it.symbol }
        u.symbols.forEach { (k, v) -> if (v.isNotEmpty()) map[k] = v }
        store.ibkrSymbols = map
        // positions of the touched tickers from the bookings
        // a row ticked while the splits were loading was not part of that download
        val unknown = syms - splits.splits.keys
        var list = Bookings.rebuild(store.positions, all, syms, splits.splits, unknown)
        val symbolOf: (FlexPosition) -> String = { p -> map[Ibkr.key(p)] ?: Ibkr.symbol(p.ident, p.exchange, p.currency) }
        val checks = if (r.hasPositions) Ibkr.compare(r.positions, all, splits.splits, symbolOf) else null
        val notes = ArrayList<String>()
        if (unknown.isNotEmpty()) notes += tr("Splits nicht prüfbar: {0}. Vorhandene Positionen bleiben unverändert.", unknown.sorted().joinToString())
        var applied = false
        if (withPos) {
            val newest = all.maxOfOrNull { it.date } ?: ""
            if (r.to.isEmpty() || r.to >= newest) {
                val target = Ibkr.targetPositions(r.positions, map)
                target.map.values.forEach { list = Portfolio.upsert(list, it) }
                if (target.skipped.isEmpty()) {
                    val fromIbkr = all.filter { it.note.contains("IBKR #") }.map { it.ticker.uppercase() }.toSet()
                    list = list.filterNot { it.ticker.uppercase() in fromIbkr && it.ticker.uppercase() !in target.map.keys }
                }
                target.skipped.forEach { notes += tr("Position nicht übernommen - {0}", it) }
                applied = true
            } else notes += tr("Positionen nicht übernommen: der Bericht ist älter als die neueste Buchung.")
        }
        store.positions = list
        val lines = ArrayList<String>()
        lines += tr("Importiert: {0} Buchungen, {1} Cash-Bewegungen.", rows.size, cashRows.size) + if (applied) tr(" Positionen wie bei IBKR gesetzt.") else ""
        if (checks != null) {
            val bad = checks.count { !it.ok }
            lines += tr("Abgleich der Buchungen mit IBKR: {0} von {1} Werten stimmen.", checks.size - bad, checks.size)
            if (bad > 0) lines += tr("Abweichungen kommen meist von Käufen vor dem Berichtszeitraum, Überträgen oder Kapitalmaßnahmen.")
        }
        lines += notes.take(3)
        _ibkr.value = u.copy(report = null, plan = emptyList(), use = emptySet(), cashPlan = emptyList(), cashUse = emptySet(), checks = checks, result = lines.joinToString("\n"), status = "", problem = notes.isNotEmpty())
        _state.value = loadState().copy(message = tr("IBKR: {0} Buchungen und {1} Cash-Bewegungen übernommen", rows.size, cashRows.size))
        refresh()
    }
    init {
        viewModelScope.launch {
            // a pause chosen on a notification while the app is open
            com.terminalwidget.app.data.AlertActionReceiver.changed.drop(1).collect { _state.update { it.copy(alerts = store.alerts) } }
        }
        viewModelScope.launch {
            CloudManager.installed.drop(1).collect {
                _undo.value = null
                _syncReview.value = null
                resetDepotViews()
                _state.value = loadState().copy(refreshing = _state.value.refreshing)
                refresh()
            }
        }
    }

    fun cloudSetup(step: CloudManager.Setup, url: String, key: String, email: String, code: String = "", password: String = "") {
        viewModelScope.launch { CloudManager.setup(getApplication(), step, url, key, email, code, password) }
    }
    fun cloudLogin(url: String, key: String, email: String, password: String, depot: String) {
        viewModelScope.launch { CloudManager.login(getApplication(), url, key, email, password, depot) }
    }
    fun cloudRecovery() {
        viewModelScope.launch {
            val text = CloudManager.recovery(getApplication())
            if (text == null) _state.update { it.copy(message = tr("Keine Cloud-Sicherheitskopie vorhanden")) }
            else _pendingBackup.value = text
        }
    }

    fun cloudLogout() { viewModelScope.launch { CloudManager.logout(getApplication()) } }
    fun cloudAuto(enabled: Boolean) { viewModelScope.launch { CloudManager.automatic(getApplication(), enabled) } }
    fun cloudCheck(approval: Approval? = null) {
        viewModelScope.launch { CloudManager.sync(getApplication(), approval = approval) }
    }

}
