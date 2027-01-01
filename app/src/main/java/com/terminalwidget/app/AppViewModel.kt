package com.terminalwidget.app

import com.terminalwidget.core.tr
import android.app.Application
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.core.Approval
import kotlinx.coroutines.flow.drop
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.terminalwidget.app.data.Repository
import com.terminalwidget.app.data.SplitData
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.data.YahooClient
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
    internal var store = Store(app).let { it.of(it.activeDepot) }
    internal val _state = MutableStateFlow(loadState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    // ---- Feature areas. They share the store and the state of this view model. ----
    val charts = ChartFeature(this)
    val imports = ImportFeature(this)
    val research = AnalysisFeature(this)
    val lab = LabFeature(this)
    val backups = BackupFeature(this)
    val markets = MarketFeature(this)
    val settings = SettingsFeature(this)
    val desktopSync = DesktopSyncFeature(this)
    val broker = IbkrFeature(this)

    init {
        store.database?.takeRecovery()?.let { at ->
            val from = if (at > 0) tr("der Kopie {0}", com.terminalwidget.core.Diagnostics.age(System.currentTimeMillis() - at)) else tr("dem Stand vor Version 1.7")
            _state.update { it.copy(message = tr("Datenbank war beschädigt und wurde aus {0} wiederhergestellt. Bitte letzte Buchungen prüfen.", from)) }
        }
    }

    private val _search = MutableStateFlow<List<SearchHit>>(emptyList())
    val search: StateFlow<List<SearchHit>> = _search.asStateFlow()

    private var autoJob: Job? = null
    private var searchJob: Job? = null

    internal fun loadState(): AppState {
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
        broker.ibkrJob?.cancel()
        broker._ibkr.value = IbkrFeature.IbkrUi()
        imports._csv.value = null
        useDepot(id)
    }

    private fun useDepot(id: String) {
        store.activeDepot = id
        store = store.of(store.activeDepot)
        _undo.value = null
        resetDepotViews()
        _state.value = loadState().copy(refreshing = _state.value.refreshing, offline = _state.value.offline)
    }

    internal fun resetDepotViews() {
        research._dividends.value = AnalysisFeature.DividendState()
        research.riskJob?.cancel()
        research._risk.update { AnalysisFeature.RiskData(years = it.years, benchSymbol = it.benchSymbol) }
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
    internal fun showIbkrDepot() {
        if (store.depot == store.ibkrDepot) return
        useDepot(store.ibkrDepot)
        _state.update { it.copy(message = tr("IBKR-Import in „{0}“", it.depotName)) }
    }

    fun setIbkrDepot(id: String) {
        store.ibkrDepot = id
        broker.ibkrConnRefresh()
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

    /** A short note at the bottom of the screen. */
    fun say(text: String) = _state.update { it.copy(message = text) }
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
    internal val _undo = MutableStateFlow<Undo?>(null)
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
        val term = query.trim()
        if (term.isEmpty()) { _search.value = emptyList(); return }
        val local = _state.value.quotes.values.filter {
            it.symbol.contains(term, true) || it.name.contains(term, true)
        }.sortedByDescending { it.symbol.startsWith(term, true) }.take(10)
            .map { SearchHit(it.symbol, it.name, it.exchange, it.source) }
        _search.value = local
        searchJob = viewModelScope.launch {
            delay(300)
            val remote = runCatching { YahooClient.search(term) }.getOrDefault(emptyList())
            if (isActive) _search.value = (local + remote).distinctBy { it.symbol }
                .sortedByDescending { it.symbol.equals(term, true) }
        }
    }

    /** Price for a new booking: the quote for today, otherwise the last close up to [day] (daily bars of about two years). */
    suspend fun priceOn(symbol: String, day: java.time.LocalDate): Pair<Double, String>? = runCatching {
        if (day == java.time.LocalDate.now()) return@runCatching YahooClient.quote(symbol)?.let { it.price to it.currency }
        val s = YahooClient.chart(symbol, com.terminalwidget.core.Timeframe.Y1, false) ?: return@runCatching null
        com.terminalwidget.core.Bookings.closeOn(s, day)?.let { it to s.currency }
    }.getOrNull()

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

    // ---- Bookings ----
    internal fun setTransactions(list: List<Transaction>) {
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

    internal var positionJob: Job? = null

    /** Rebuilds [tickers] on the data as it is after the split download. Returns a note about unknown splits. */
    internal suspend fun rebuildPositions(s: Store, tickers: Set<String>, imported: Set<String> = emptySet()): String {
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

    // ---- Cash account (desktop v5.0) ----
    internal fun setCash(c: CashAccount) { store.cash = c; _state.update { it.copy(cash = c) } }
    internal fun newId() = java.util.UUID.randomUUID().toString().replace("-", "")
    internal fun today() = java.time.LocalDate.now().toString()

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

    init {
        viewModelScope.launch {
            // a pause chosen on a notification while the app is open
            com.terminalwidget.app.data.AlertActionReceiver.changed.drop(1).collect { _state.update { it.copy(alerts = store.alerts) } }
        }
        viewModelScope.launch {
            CloudManager.installed.drop(1).collect {
                _undo.value = null
                desktopSync._syncReview.value = null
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
            else backups._pendingBackup.value = text
        }
    }

    fun cloudLogout() { viewModelScope.launch { CloudManager.logout(getApplication()) } }
    fun cloudAuto(enabled: Boolean) { viewModelScope.launch { CloudManager.automatic(getApplication(), enabled) } }
    fun cloudCheck(approval: Approval? = null) {
        viewModelScope.launch { CloudManager.sync(getApplication(), approval = approval) }
    }

}
