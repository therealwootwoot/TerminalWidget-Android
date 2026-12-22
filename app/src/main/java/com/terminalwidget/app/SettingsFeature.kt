package com.terminalwidget.app

import com.terminalwidget.core.tr
import android.app.Application
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reports, quiet hours, app lock and the automatic backup. */
class SettingsFeature(vm: AppViewModel) : Feature(vm) {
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
}
