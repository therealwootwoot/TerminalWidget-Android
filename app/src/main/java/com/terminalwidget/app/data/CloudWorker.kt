package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import androidx.work.*
import com.terminalwidget.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

data class CloudStatus(
    val connected: Boolean = false, val auto: Boolean = false, val revision: Long = 0, val last: Long = 0,
    val pending: List<String> = emptyList(), val message: String = "", val busy: Boolean = false,
    val paused: Boolean = false, val review: SyncPlan? = null, val depot: String = "", val retries: Int = 0,
)

/** One coordinator per process. Workers never receive credentials or approvals in their input data. */
object CloudManager {
    private val lock = Mutex()
    val status = MutableStateFlow(CloudStatus())
    val installed = MutableStateFlow(0L)
    private const val PERIODIC = "widget-cloud-periodic"
    private const val EDIT = "widget-cloud-edit"
    private const val START = "widget-cloud-start"
    private val network by lazy { Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build() }

    fun observe(context: Context) {
        val p = Store(context).prefs
        if (!status.value.busy) status.value = CloudStatus(
            connected = p.getBoolean("cloud.connected", false), auto = p.getBoolean("cloud.auto", false),
            revision = p.getLong("cloud.revision", 0), last = p.getLong("cloud.last", 0),
            pending = Dataset.entries.filter { p.getBoolean("cloud.pending.$it", false) }.map { it.label } + Store(context).pendingDepots(),
            message = p.getString("cloud.message", "").orEmpty(), review = status.value.review,
            paused = p.getBoolean("cloud.review", false),
            depot = p.getString("cloud.account", "")!!.substringAfterLast('/'), retries = p.getInt("cloud.retries", 0),
        )
    }

    suspend fun recovery(context: Context): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                val file = android.util.AtomicFile(java.io.File(context.noBackupFilesDir, "before-cloud.json"))
                String(file.readFully()).takeIf(Backup::isBackup)
            }.getOrNull()
        }
    }

    private fun desktopFile(context: Context) = android.util.AtomicFile(java.io.File(context.noBackupFilesDir, "desktop-view"))

    /** The last desktop snapshot kept on this phone, verified against its checksum. */
    private fun savedDesktop(context: Context): Pair<Long, DesktopView>? = runCatching {
        val text = String(desktopFile(context).readFully())
        val (account, number, checksum, at) = text.substringBefore('\n').split(' ')
        if (account != Store(context).prefs.getString("cloud.account", null)) return null
        at.toLong() to DesktopView.read(text.substringAfter('\n'), Revision(number.toLong(), checksum))
    }.getOrNull()

    /** [error] is set when only the saved state could be shown. */
    data class Desktop(val view: DesktopView? = null, val at: Long = 0, val error: String = "")

    /** All desktop depots and simulators, read-only. Never touches the checkpoint, the queue or local data. */
    suspend fun desktop(context: Context, online: Boolean): Desktop = withContext(Dispatchers.IO) {
        lock.withLock {
            val saved = savedDesktop(context)
            val offline = Desktop(saved?.second, saved?.first ?: 0)
            if (!online || !Store(context).prefs.getBoolean("cloud.connected", false)) return@withLock offline
            try {
                val server = Supabase.resume(context)
                val head = server.head() ?: throw SyncFailure(tr("Kein Cloud-Stand. Erstimport am PC erforderlich."))
                val now = System.currentTimeMillis()
                val file = desktopFile(context)
                val document = if (saved?.second?.revision == head) String(file.readFully()).substringAfter('\n') else server.read(head)
                val view = DesktopView.read(document, head)
                saveDesktop(context, server.account, head, now, document)
                Desktop(view, now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncFailure) {
                offline.copy(error = e.reason)
            } catch (_: IOException) {
                offline.copy(error = tr("Cloud nicht erreichbar."))
            } catch (_: Exception) {
                offline.copy(error = tr("Desktop-Stand nicht lesbar. Prüfsumme oder Schema 43 passt nicht."))
            }
        }
    }

    private fun saveDesktop(context: Context, account: String, head: Revision, now: Long, document: String) {
        check(Store(context).prefs.getString("cloud.account", null) == account)
        val file = desktopFile(context)
        val stream = file.startWrite()
        try {
            stream.write("${account} ${head.number} ${head.checksum} $now\n$document".toByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun startup(context: Context) {
        observe(context)
        if (Store(context).prefs.getBoolean("cloud.auto", false)) schedule(context)
    }

    private fun schedule(context: Context) {
        val manager = WorkManager.getInstance(context)
        val periodic = PeriodicWorkRequestBuilder<CloudWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInitialDelay(15, TimeUnit.MINUTES).build()
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
        val once = OneTimeWorkRequestBuilder<CloudWorker>().setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        manager.enqueueUniqueWork(START, ExistingWorkPolicy.KEEP, once)
    }

    /** Coalesce a burst of local changes. Offline work remains constrained until connected.
     * Periodic work is still the fallback for a process exit or an edit during a sync. */
    fun afterEdit(context: Context) {
        val work = OneTimeWorkRequestBuilder<CloudWorker>().setConstraints(network)
            .addTag(EDIT).setInitialDelay(20, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniqueWork(EDIT, ExistingWorkPolicy.KEEP, work)
    }

    fun pendingEdit(context: Context, tags: Set<String>): Boolean {
        if (EDIT !in tags) return true
        val store = Store(context)
        return Dataset.entries.any { store.prefs.getBoolean("cloud.pending.$it", false) } ||
            store.pendingDepots().isNotEmpty()
    }

    private fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(PERIODIC)
        manager.cancelUniqueWork(START)
        manager.cancelUniqueWork(EDIT)
    }

    suspend fun automatic(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val p = Store(context).prefs
            if (enabled && (!p.getBoolean("cloud.connected", false) || p.getLong("cloud.revision", 0) == 0L || p.getBoolean("cloud.review", false))) return@withLock
            p.edit().putBoolean("cloud.auto", enabled).apply()
            if (enabled) schedule(context) else cancel(context)
            observe(context)
        }
    }

    suspend fun logout(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            cancel(context)
            Supabase.forget(context)
            desktopFile(context).delete()
            Store(context).prefs.edit().putBoolean("cloud.connected", false).putBoolean("cloud.auto", false)
                .remove("cloud.message").apply()
            status.value = CloudStatus()
            observe(context)
        }
    }

    enum class Setup(val progress: String, val success: String) {
        TEST(tr("Verbindung wird geprüft …"), tr("Projekt und Schlüssel erreichbar. Konto und Datenzugriff werden beim Anmelden geprüft.")),
        SEND(tr("Code wird angefordert …"), tr("Falls das Konto existiert, bitte die E-Mail prüfen.")),
        RESET(tr("Code wird geprüft …"), tr("Passwort geändert. Bitte neu anmelden.")),
    }

    suspend fun setup(context: Context, step: Setup, project: String, key: String, email: String,
                      code: String = "", password: String = "") {
        execute(context, false, step.progress, step.success) {
            val url = projectOrigin(project)
            when (step) {
                Setup.TEST -> Supabase.test(url, key.trim())
                Setup.SEND -> Supabase.sendCode(url, key.trim(), email.trim())
                Setup.RESET -> Supabase.reset(url, key.trim(), email.trim(), code.trim(), password)
            }
            null
        }
    }

    suspend fun login(context: Context, url: String, key: String, email: String, password: String, depot: String) =
        execute(context, false, tr("Konto wird angemeldet …")) {
            val server = Supabase.login(context, projectOrigin(url), key.trim(), depot.trim().ifEmpty { "main" }, email.trim(), password)
            val p = Store(context).prefs
            synchronized(Store.dataLock) {
                val edit = p.edit()
                if (p.getString("cloud.account", null) != server.account) {
                    p.all.keys.filter { it.startsWith("cloud.") }.forEach { edit.remove(it) }
                    Dataset.entries.forEach { edit.putBoolean("cloud.pending.$it", true) }
                    // depots of another account or main depot stay on the phone, but no longer belong to a depot of the PC
                    Store(context).let { s -> edit.putString("depots", s.encodeDepots(s.depots.map { it.copy(cloudId = null) })) }
                }
                check(edit.putString("cloud.account", server.account).putBoolean("cloud.connected", true)
                    .putBoolean("cloud.auto", false).commit())
            }
            reconcile(context, server, true, null)
        }

    suspend fun sync(context: Context, background: Boolean = false, approval: Approval? = null) =
        execute(context, background, if (approval == null) tr("Revision wird geprüft …") else tr("Auswahl wird geprüft und angewendet …")) {
            reconcile(context, Supabase.resume(context), !background && approval == null, approval, Store(context).prefs.getBoolean("cloud.auto", false))
        }

    /** What the last cycle has to say about single depots, shown after "Synchronisiert". */
    private var depotNote = ""
    private var sent = emptyList<String>()
    private var received = emptyList<String>()

    private fun remember(context: Context, auto: Boolean, ok: Boolean, text: String) {
        val store = Store(context)
        store.syncLog = SyncLog.add(store.syncLog, SyncEntry(System.currentTimeMillis(), store.deviceName, auto, ok,
            store.prefs.getLong("cloud.revision", 0), sent, received, text))
    }

    private suspend fun reconcile(context: Context, server: Supabase, preview: Boolean, approval: Approval?, auto: Boolean = false): SyncPlan? {
        if (preview) status.value = status.value.copy(message = tr("Cloud und lokale Bereiche werden verglichen …"))
        val run = DepotSync(context, server, server.account, server.depot)
        try {
            val plan = run.run(preview, approval, auto)
            // Desktop-only simulator results may have changed even if the mobile datasets did not.
            // Verify before replacing the offline view. Cache failures never roll back a completed sync.
            if (plan == null) run.desktopSnapshot()?.let { (revision, document) ->
                runCatching {
                    DesktopView.read(document, revision)
                    saveDesktop(context, server.account, revision, System.currentTimeMillis(), document)
                }
            }
            return plan
        } finally {
            depotNote = run.problems.joinToString(" ")
            sent = run.up.toList(); received = run.down.toList()
            if (run.changed) {
                installed.value++
                com.terminalwidget.app.widget.TickerWidget.updateAll(context)
            }
        }
    }

    /** True only for a transient failure that WorkManager should retry. */
    private suspend fun execute(context: Context, background: Boolean, progress: String, setupMessage: String? = null, operation: suspend () -> SyncPlan?): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val p = Store(context).prefs
                if (background && (!p.getBoolean("cloud.auto", false) || status.value.review != null ||
                        p.getBoolean("cloud.review", false))) return@withLock false
                status.value = status.value.copy(busy = true, review = null, message = progress)
                var completed = false
                var retry = false
                sent = emptyList(); received = emptyList(); depotNote = ""
                var plan: SyncPlan? = null
                try {
                    val message = try {
                        plan = operation()
                        completed = true
                        if (plan == null) setupMessage ?: listOf(tr("Synchronisiert"), depotNote).filter { it.isNotEmpty() }.joinToString(". ") else tr("Bitte Vorschau prüfen")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Supabase.Companion.RateLimit) {
                        retry = true
                        e.hint
                    } catch (e: IOException) {
                        retry = true
                        tr("Netzwerk, Server oder Speicher nicht verfügbar. Änderungen bleiben lokal.")
                    } catch (e: SyncFailure) {
                        e.reason
                    } catch (_: Exception) {
                        tr("Daten, Sitzung oder Prüfsumme ungültig. Schema 43 und lokale Daten prüfen.")
                    }
                    val edit = p.edit().putString("cloud.message", message)
                        .putInt("cloud.retries", if (retry) p.getInt("cloud.retries", 0) + 1 else 0)
                    if (completed && setupMessage == null) edit.putBoolean("cloud.review", plan != null)
                    edit.apply()
                    if (setupMessage == null) remember(context, background, completed, if (completed && plan == null) depotNote else message)
                    if (background && plan != null) Notifier.info(context, NoteKind.SYNC, tr("Cloud-Abgleich wartet"),
                        tr("Beide Seiten haben sich geändert. Bitte die Vorschau prüfen."), id = 9300, tab = "sync", button = tr("Vorschau prüfen"))
                } finally {
                    status.value = status.value.copy(busy = false, review = plan)
                    observe(context)
                }
                retry
            }
        }
}

class CloudWorker(context: Context, params: WorkerParameters) : MeasuredWorker(context, params) {
    override suspend fun work(): Result {
        if (!CloudManager.pendingEdit(applicationContext, tags)) return Result.success()
        val retry = CloudManager.sync(applicationContext, background = true)
        return if (retry && runAttemptCount < 5) Result.retry() else Result.success()
    }
}
