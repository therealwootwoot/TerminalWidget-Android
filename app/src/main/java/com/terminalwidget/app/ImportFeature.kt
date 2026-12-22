package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.core.BackupFile
import android.app.Application
import android.net.Uri
import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.app.data.Backup
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.StateCodec
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.CashEntry
import com.terminalwidget.core.CsvImport
import com.terminalwidget.core.Transaction
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Files brought in by hand: desktop files, broker CSV, encrypted backups. */
class ImportFeature(vm: AppViewModel) : Feature(vm) {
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
                vm.desktopSync.openSyncReview(files, name, com.terminalwidget.core.DesktopSync.stampOf(name) ?: "", manual = true)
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
                vm.backups._pendingBackup.value = text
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
                vm.broker._ibkr.update { IbkrFeature.IbkrUi(status = tr("Bericht wird gelesen …"), busy = true) }
                vm.broker.ibkrLoad(text)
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

    data class CsvReview(val table: CsvImport.Table, val columns: Map<String, Int>, val rows: List<CsvImport.Row>, val symbols: Map<String, String>)

    internal val _csv = MutableStateFlow<CsvReview?>(null)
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
        val previous = vm.positionJob
        val depot = store
        vm.positionJob = viewModelScope.launch {
            previous?.join()
            val note = vm.rebuildPositions(depot, touched, add.map { it.id }.toSet())
            _state.update { it.copy(message = message + note) }
            refresh()
        }
    }
}
