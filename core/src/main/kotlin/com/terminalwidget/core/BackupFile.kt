package com.terminalwidget.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A backup made by hand: the JSON of the app, as it is or in a ZIP, optionally encrypted. An unencrypted ZIP also
 * holds the transactions and positions as CSV, so they open in any spreadsheet. An encrypted one never does.
 */
object BackupFile {
    const val ENTRY = "TerminalWidget-Backup.json"
    private const val MAX = 64L * 1024 * 1024

    enum class Form(val extension: String, val mime: String) { JSON("json", "application/json"), ZIP("zip", "application/zip") }

    fun build(plain: String, form: Form, pass: String, tables: Map<String, String> = emptyMap(), rounds: Int? = null): ByteArray {
        val text = if (pass.isEmpty()) plain else rounds?.let { BackupCrypto.encrypt(plain, pass, it) } ?: BackupCrypto.encrypt(plain, pass)
        if (form == Form.JSON) return text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry(ENTRY, text)
            // the byte order mark makes Excel read the umlauts correctly
            if (pass.isEmpty()) tables.forEach { (name, body) -> entry(name, "\uFEFF" + body) }
        }
        return out.toByteArray()
    }

    /** The backup text inside a ZIP of this app (still encrypted if it was), or null for any other ZIP. */
    fun unzip(bytes: ByteArray): String? = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val e = zip.nextEntry ?: break
            if (e.isDirectory || e.name.substringAfterLast('/') != ENTRY) continue
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = zip.read(buffer)
                if (n < 0) break
                if (out.size() + n > MAX) error(tr("{0} ist zu groß", ENTRY))
                out.write(buffer, 0, n)
            }
            return@use out.toString(Charsets.UTF_8.name())
        }
        null
    }

    private fun cell(v: String): String {
        // a leading = + - @ would run as a formula in a spreadsheet
        val s = if (v.isNotEmpty() && v[0] in "=+@\t\r" || v.startsWith("-") && v.drop(1).toDoubleOrNull() == null) "'$v" else v
        return if (s.any { it in ";\"\r\n" }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
    private fun num(v: Double) = java.math.BigDecimal(v.toString()).stripTrailingZeros().toPlainString().replace('.', Fmt.decimalSeparator)
    private fun table(head: List<String>, rows: List<List<String>>) =
        (listOf(head) + rows).joinToString("") { r -> r.joinToString(";", transform = ::cell) + "\r\n" }

    /** [depots]: depot name to its data. The columns are the ones the CSV import of the app understands. */
    fun transactions(depots: List<Pair<String, List<Transaction>>>): String =
        table(listOf(tr("Datum"), tr("Art"), "Symbol", tr("Stück"), tr("Kurs"), tr("Gebühr"), tr("Währung"), "Broker", tr("Notiz"), "Depot"),
            depots.flatMap { (depot, list) -> list.sortedBy { it.date }.map { t ->
                listOf(t.date, tr(t.type), t.ticker, num(t.shares), num(t.price), num(t.fee), t.currency, t.broker, t.note, depot)
            } })

    fun positions(depots: List<Pair<String, List<Position>>>): String =
        table(listOf("Symbol", tr("Stück"), tr("Ø Kaufkurs"), tr("Währung"), "Depot"),
            depots.flatMap { (depot, list) -> list.sortedBy { it.ticker }.map { listOf(it.ticker, num(it.shares), num(it.avgPrice), it.currency, depot) } })
}
