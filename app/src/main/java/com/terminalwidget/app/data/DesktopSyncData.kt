package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.terminalwidget.core.DesktopSync
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Reads the desktop data from the sync folder (SAF tree, e.g. OneDrive): the newest
 * TerminalWidget_Sicherung_*.zip, otherwise loose portfolio.json / config.json / ... files.
 */
object DesktopSyncData {
    data class Found(val name: String, val stamp: String, val files: Map<String, String>)

    private data class Child(val name: String, val uri: Uri, val modified: Long, val size: Long)

    private fun children(context: Context, tree: Uri): List<Child> {
        val q = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = mutableListOf<Child>()
        context.contentResolver.query(q, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += Child(c.getString(1) ?: "", DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                    if (c.isNull(2)) 0 else c.getLong(2), if (c.isNull(3)) 0 else c.getLong(3))
            }
        }
        return out
    }

    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    /** null when the folder holds neither a mirror ZIP nor desktop data files. Throws when it cannot be read. */
    fun find(context: Context, dir: String): Found? {
        val tree = Uri.parse(dir)
        val kids = children(context, tree)
        val zips = DesktopSync.zipsNewestFirst(kids.map { it.name })
        var broken: Throwable? = null
        for (zip in zips) {
            val c = kids.first { it.name == zip }
            if (c.size > 64L * 1024 * 1024) { broken = IllegalStateException(tr("Die Sicherung ist zu groß")); continue }
            // a ZIP that is still being synced is skipped; the next older one is used instead
            val got = runCatching {
                val bytes = context.contentResolver.openInputStream(c.uri)?.use { it.readBytes() } ?: throw java.io.FileNotFoundException(zip)
                if (!DesktopSync.looksComplete(bytes)) throw java.util.zip.ZipException(tr("unvollständig"))
                DesktopSync.unzip(bytes)
            }
            val e = got.exceptionOrNull()
            if (e is SecurityException) throw e
            if (e != null) { broken = e; continue }
            val files = got.getOrNull() ?: continue
            if (files.isEmpty()) continue
            return Found(zip, DesktopSync.stampOf(zip)!!, files)
        }
        val loose = kids.filter { it.name.lowercase() in DesktopSync.FILES }
        if (loose.isEmpty()) { broken?.let { throw it }; return null }
        val files = loose.associate { k ->
            k.name.lowercase() to (context.contentResolver.openInputStream(k.uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }?.removePrefix("\uFEFF") ?: "")
        }.filterValues { it.isNotBlank() }
        val newest = loose.maxOf { it.modified }.takeIf { it > 0 } ?: System.currentTimeMillis()
        return Found(tr("Desktop-Dateien"), STAMP.format(Instant.ofEpochMilli(newest).atZone(ZoneId.systemDefault())), files)
    }

    /**
     * Writes [text] as a NEW file "TerminalWidget_Handy_<stamp>.json" into the sync folder. Existing files
     * are never touched; only older phone exports beyond the newest five are removed. Needs write access
     * to the folder (granted by the picker). Returns the file name; throws when the folder is read-only.
     */
    fun writeExport(context: Context, dir: String, text: String): String {
        val tree = Uri.parse(dir)
        val cr = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = DesktopSync.exportName(STAMP.format(Instant.now().atZone(ZoneId.systemDefault())))
        val target = DocumentsContract.createDocument(cr, parent, "application/json", name) ?: error(tr("Datei konnte nicht angelegt werden"))
        try {
            cr.openOutputStream(target, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error(tr("Ordner nicht beschreibbar"))
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(cr, target) }
            throw e
        }
        val kids = children(context, tree)
        DesktopSync.exportsToPrune(kids.map { it.name }).forEach { old ->
            kids.firstOrNull { it.name == old }?.let { runCatching { DocumentsContract.deleteDocument(cr, it.uri) } }
        }
        return name
    }

    fun folderLabel(uri: String): String = AutoBackup.folderLabel(uri)
}
