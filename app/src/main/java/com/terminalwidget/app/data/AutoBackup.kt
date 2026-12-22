package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Daily backup into a folder the user chose once (Storage Access Framework, e.g. Google Drive or
 * Downloads). One file per day, "TerminalWidget-Sicherung-yyyy-MM-dd.json"; only the newest [KEEP] stay.
 */
object AutoBackup {
    private const val WORK = "auto-backup"
    private const val PREFIX = "TerminalWidget-Sicherung-"
    const val KEEP = 14

    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<Worker>(24, TimeUnit.HOURS, 6, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Writes today's backup (replacing one from earlier today) and prunes old ones. */
    fun run(context: Context): Boolean {
        val store = Store(context)
        val dir = store.autoBackupDir.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: return false
        return try {
            // built first: a failure here must not leave an emptied or plain file behind
            val bytes = payload(store).toByteArray(Charsets.UTF_8)
            val cr = context.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(dir, DocumentsContract.getTreeDocumentId(dir))
            val existing = children(context, dir)
            val name = PREFIX + LocalDate.now() + ".json"
            val target = existing.firstOrNull { it.first == name }?.second
                ?: DocumentsContract.createDocument(cr, parent, "application/json", name)
                ?: error(tr("Datei konnte nicht angelegt werden"))
            cr.openOutputStream(target, "wt")?.use { it.write(bytes) } ?: error(tr("Ordner nicht beschreibbar"))
            existing.filter { it.first.startsWith(PREFIX) && it.first != name }.sortedByDescending { it.first }.drop(KEEP - 1)
                .forEach { runCatching { DocumentsContract.deleteDocument(cr, it.second) } }
            store.autoBackupLast = System.currentTimeMillis()
            store.autoBackupError = ""
            true
        } catch (e: Exception) {
            store.autoBackupError = e.message ?: tr("Sicherung fehlgeschlagen")
            false
        }
    }

    class PasswordUnreadable : IllegalStateException(tr("Das Backup-Passwort ist nicht mehr lesbar. Bitte neu setzen. Bis dahin wird nichts unverschlüsselt gesichert."))

    /** The backup text; encrypted when a password was set. Throws rather than falling back to plain text. */
    fun payload(store: Store): String {
        val plain = Backup.encode(store)
        val pass = store.backupPass
        if (pass.isEmpty() && store.backupEncrypted) throw PasswordUnreadable()
        return if (pass.isEmpty()) plain else com.terminalwidget.core.BackupCrypto.encrypt(plain, pass)
    }

    private fun children(context: Context, tree: Uri): List<Pair<String, Uri>> {
        val q = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = mutableListOf<Pair<String, Uri>>()
        context.contentResolver.query(q, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) out += c.getString(1) to DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        return out
    }

    /** Readable folder name for the settings line. */
    fun folderLabel(uri: String): String =
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)).substringAfter(':').ifEmpty { tr("Hauptordner") } }.getOrDefault(tr("gewählter Ordner"))

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val store = Store(applicationContext)
            if (store.autoBackupDir.isEmpty()) return Result.success()
            if (run(applicationContext)) return Result.success()
            if (store.backupEncrypted && store.backupPass.isEmpty()) {
                // retrying cannot help: the password has to be entered again
                Notifier.info(applicationContext, com.terminalwidget.core.NoteKind.BACKUP, tr("Automatische Sicherung angehalten"), store.autoBackupError, tab = "backup", button = tr("Passwort eingeben"))
                return Result.success()
            }
            return Result.retry()
        }
    }
}
