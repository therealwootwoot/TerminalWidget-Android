package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.app.data.SplitData
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.app.data.IbkrClient
import com.terminalwidget.core.FlexPosition
import com.terminalwidget.core.FlexReport
import com.terminalwidget.core.Ibkr
import com.terminalwidget.core.PlanRow
import com.terminalwidget.core.PlanState
import com.terminalwidget.core.PositionCheck
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Position
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.CashPlanRow
import com.terminalwidget.core.CashPlanState
import com.terminalwidget.core.CsvImport
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** IBKR Flex import, read-only. */
class IbkrFeature(vm: AppViewModel) : Feature(vm) {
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

    internal val _ibkr = MutableStateFlow(IbkrUi())
    val ibkr: StateFlow<IbkrUi> = _ibkr.asStateFlow()
    internal var ibkrJob: Job? = null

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
                vm.showIbkrDepot()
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
    internal suspend fun ibkrLoad(xml: String) {
        vm.showIbkrDepot()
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
}
