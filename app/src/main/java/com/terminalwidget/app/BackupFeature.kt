package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.core.BackupFile
import android.app.Application
import com.terminalwidget.app.data.CloudManager
import android.net.Uri
import com.terminalwidget.app.data.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Backups made by hand and their restore. */
class BackupFeature(vm: AppViewModel) : Feature(vm) {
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

    internal val _pendingBackup = MutableStateFlow<String?>(null)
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
        vm.resetDepotViews()
        CloudManager.observe(getApplication())
        _state.value = loadState()
        _undo.value = null
        vm.charts._chart.update { it.copy(options = store.chartOptions, timeframe = store.timeframe, series = null, compare = emptyMap()) }
        if (vm.charts._chart.value.symbol.isNotEmpty()) vm.charts.openChart(vm.charts._chart.value.symbol)
        refresh()
        return n
    }
}
