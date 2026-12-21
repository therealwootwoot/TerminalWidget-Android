package com.terminalwidget.app.data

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
        val zip = DesktopSync.newestZip(kids.map { it.name })
        if (zip != null) {
            val c = kids.first { it.name == zip }
            if (c.size > 64L * 1024 * 1024) error("Die Sicherung ist zu groß")
            val bytes = context.contentResolver.openInputStream(c.uri)?.use { it.readBytes() } ?: error("Sicherung nicht lesbar")
            return Found(zip, DesktopSync.stampOf(zip)!!, DesktopSync.unzip(bytes))
        }
        val loose = kids.filter { it.name.lowercase() in DesktopSync.FILES }
        if (loose.isEmpty()) return null
        val files = loose.associate { k ->
            k.name.lowercase() to (context.contentResolver.openInputStream(k.uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }?.removePrefix("\uFEFF") ?: "")
        }.filterValues { it.isNotBlank() }
        val newest = loose.maxOf { it.modified }.takeIf { it > 0 } ?: System.currentTimeMillis()
        return Found("Desktop-Dateien", STAMP.format(Instant.ofEpochMilli(newest).atZone(ZoneId.systemDefault())), files)
    }

    fun folderLabel(uri: String): String = AutoBackup.folderLabel(uri)
}
