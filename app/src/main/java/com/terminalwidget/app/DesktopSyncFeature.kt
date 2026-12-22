package com.terminalwidget.app

import com.terminalwidget.core.tr
import android.app.Application
import android.net.Uri
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.data.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Desktop sync: a folder with the mirror ZIP of the desktop. */
class DesktopSyncFeature(vm: AppViewModel) : Feature(vm) {
    data class SyncConn(val folder: String = "", val seen: String = "", val last: Long = 0, val error: String = "", val auto: Boolean = true, val busy: Boolean = false)
    data class SyncReview(val bundle: com.terminalwidget.core.DesktopSync.Bundle, val parts: List<com.terminalwidget.core.DesktopSync.Part>, val use: Set<String>, val before: com.terminalwidget.core.DesktopSync.Current? = null)

    private val _syncConn = MutableStateFlow(SyncConn())
    val syncConn: StateFlow<SyncConn> = _syncConn.asStateFlow()
    internal val _syncReview = MutableStateFlow<SyncReview?>(null)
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

    internal fun openSyncReview(files: Map<String, String>, name: String, stamp: String, manual: Boolean) {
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
}
