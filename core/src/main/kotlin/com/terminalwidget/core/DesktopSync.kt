package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Desktop -> Android sync through a shared folder (e.g. OneDrive). The desktop writes its second backup
 * copy "TerminalWidget_Sicherung_<PC>_yyyyMMdd_HHmmss.zip" there (KOPIE, v13.2); the root of the ZIP is the
 * data folder of the main depot: config.json (without access data), portfolio.json, transactions.json,
 * alerts.json, cash.json, savingsplans.json, notes.json, events.json. Loose files of the same names work too.
 * The desktop is the source: a chosen part replaces the phone's data after a review.
 */
object DesktopSync {
    private val ZIP_RX = Regex("^TerminalWidget_Sicherung_(.*)_(\\d{8})_(\\d{6})\\.zip$", RegexOption.IGNORE_CASE)
    val FILES = listOf("config.json", "portfolio.json", "transactions.json", "alerts.json", "cash.json", "savingsplans.json", "notes.json", "events.json", "drawings.json")
    private const val MAX_ENTRY = 8L * 1024 * 1024

    private val EXPORT_RX = Regex("^TerminalWidget_Handy_\\d{8}_\\d{6}\\.json$")

    /** File the phone writes into the sync folder. Always a new name, so nothing of the desktop is ever overwritten. */
    fun exportName(stamp: String) = "TerminalWidget_Handy_$stamp.json"

    fun isPhoneExport(name: String) = EXPORT_RX.matches(name)

    /** Own phone exports beyond the newest [keep]; only these are ever deleted. */
    fun exportsToPrune(names: Collection<String>, keep: Int = 5): List<String> =
        names.filter(::isPhoneExport).sortedDescending().drop(keep)

    /** "yyyyMMdd_HHmmss" of a mirror file name, or null. */
    fun stampOf(name: String): String? = ZIP_RX.find(name)?.let { it.groupValues[2] + "_" + it.groupValues[3] }

    fun pcOf(name: String): String = ZIP_RX.find(name)?.groupValues?.get(1).orEmpty()

    /** The newest mirror ZIP among the names (by the time in the name, whichever PC wrote it). */
    fun newestZip(names: Collection<String>): String? = names.filter { stampOf(it) != null }.maxByOrNull { stampOf(it)!! }

    /** Mirror ZIPs newest first, at most [max] (an older one is the fallback for a broken newest one). */
    fun zipsNewestFirst(names: Collection<String>, max: Int = 3): List<String> =
        names.filter { stampOf(it) != null }.sortedByDescending { stampOf(it)!! }.take(max)

    /**
     * True when the bytes end with a ZIP central directory. A file that OneDrive is still uploading or
     * downloading has none: it is skipped instead of being reviewed with only some of its parts.
     */
    fun looksComplete(bytes: ByteArray): Boolean {
        if (bytes.size < 22 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) return false
        // end-of-central-directory record: PK 05 06, within the last 22 + 65535 (comment) bytes
        val from = maxOf(0, bytes.size - 22 - 65_535)
        for (i in bytes.size - 22 downTo from) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() && bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()) return true
        }
        return false
    }

    /** A German message for a folder or file that cannot be read. */
    fun errorText(e: Throwable): String = when (e) {
        is SecurityException -> tr("Kein Zugriff mehr auf den Ordner – bitte unter Desktop-Sync neu wählen")
        is java.io.FileNotFoundException -> tr("Ordner oder Datei nicht gefunden – ist OneDrive angemeldet?")
        is java.util.zip.ZipException, is java.io.EOFException -> tr("Die Sicherung ist beschädigt oder noch nicht fertig synchronisiert")
        is java.io.IOException -> tr("Ordner nicht lesbar (Verbindung?) – später erneut versuchen")
        else -> e.message?.takeIf { it.isNotBlank() } ?: tr("Ordner nicht lesbar")
    }

    /** "09.12.2026 08:15" for a stamp. */
    fun stampLabel(stamp: String): String =
        if (stamp.length >= 15) I18n.date("${stamp.substring(0, 4)}-${stamp.substring(4, 6)}-${stamp.substring(6, 8)}") + " ${stamp.substring(9, 11)}:${stamp.substring(11, 13)}" else stamp

    /** The known data files at the root of the ZIP (Windows paths with backslashes included), as text. */
    fun unzip(bytes: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.replace('\\', '/').removePrefix("./").removePrefix("data/")
                if (!e.isDirectory && name.lowercase() in FILES && !name.contains('/')) {
                    val buf = java.io.ByteArrayOutputStream()
                    val b = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = z.read(b); if (n < 0) break
                        total += n; if (total > MAX_ENTRY) error(tr("{0} ist zu groß", name))
                        buf.write(b, 0, n)
                    }
                    out[name.lowercase()] = buf.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF")
                }
                z.closeEntry()
            }
        }
        return out
    }

    data class Bundle(
        val source: String,
        val stamp: String,
        val watchlist: List<String>?,
        val positions: List<Position>?,
        val transactions: List<Transaction>?,
        val alerts: List<Alert>?,
        val cash: CashAccount?,
        val plans: List<SavingsPlan>?,
        val notes: Map<String, TickerNote>?,
        val targets: Map<String, OwnTarget>?,
        val events: Map<String, TickerEvents>?,
        val drawings: Map<String, List<Drawing>>? = null,
    ) {
        val empty: Boolean get() = listOf(watchlist, positions, transactions, alerts, cash, plans, notes, targets, events, drawings).all { it == null }
    }

    // A replacement must not silently lose rows skipped by the desktop import codecs.
    private fun <T> complete(text: String?, rows: List<T>?, key: (T) -> String): List<T>? {
        if (text == null || rows == null) return null
        val root = runCatching { Json.parseToJsonElement(text.removePrefix("\uFEFF").trim()) }.getOrNull()
        val count = when (root) {
            is JsonArray -> root.size
            is JsonObject -> root.size
            else -> return null
        }
        return rows.takeIf { it.size == count && it.map(key).toSet().size == count && it.none { row -> key(row).isBlank() } }
    }

    fun read(files: Map<String, String>, source: String, stamp: String, base: String = "EUR"): Bundle {
        val cfg = files["config.json"]
        return Bundle(
            source, stamp,
            watchlist = cfg?.let { StateCodec.watchlistFromDesktopConfig(it) },
            positions = complete(files["portfolio.json"], StateCodec.decodePositions(files["portfolio.json"])) { it.ticker },
            transactions = complete(files["transactions.json"], StateCodec.decodeTransactions(files["transactions.json"])) { it.id },
            alerts = StateCodec.decodeAlerts(files["alerts.json"]),
            cash = StateCodec.decodeCash(files["cash.json"], base),
            plans = SavingsPlans.decode(files["savingsplans.json"]),
            notes = TickerMeta.decodeNotes(files["notes.json"]),
            targets = cfg?.let { TickerMeta.decodeTargets(it) },
            events = Events.decode(files["events.json"]),
            drawings = Drawings.decode(files["drawings.json"]),
        )
    }

    /** What the phone has now, for the comparison. */
    data class Current(
        val watchlist: List<String>, val positions: List<Position>, val transactions: List<Transaction>, val alerts: List<Alert>,
        val cash: CashAccount, val plans: List<SavingsPlan>, val notes: Map<String, TickerNote>, val targets: Map<String, OwnTarget>,
        val drawings: Map<String, List<Drawing>> = emptyMap(),
    )

    data class Part(val key: String, val label: String, val detail: String, val changed: Boolean)

    private fun n(i: Int, one: String, many: String) = "$i " + if (i == 1) one else many

    /** One line per part found in the bundle; [Part.changed] = differs from the phone. */
    fun parts(b: Bundle, c: Current): List<Part> {
        val out = ArrayList<Part>()
        b.positions?.let { p ->
            val add = p.count { x -> c.positions.none { it.ticker == x.ticker } }
            val gone = c.positions.count { x -> p.none { it.ticker == x.ticker } }
            out += Part("positions", tr("Depot"), n(p.size, "Position", tr("Positionen")) + delta(add, gone),
                StateCodec.encodePositions(p.sortedBy { it.ticker }) != StateCodec.encodePositions(c.positions.sortedBy { it.ticker }))
        }
        b.transactions?.let { t ->
            val ids = c.transactions.map { it.id }.toSet()
            val add = t.count { it.id !in ids }
            out += Part("transactions", tr("Buchungen"), n(t.size, tr("Buchung"), tr("Buchungen")) + (if (add > 0) tr(", {0} neu", add) else ""),
                StateCodec.encodeTransactions(t.sortedBy { it.id }) != StateCodec.encodeTransactions(c.transactions.sortedBy { it.id }))
        }
        b.cash?.let { k ->
            out += Part("cash", tr("Cash-Konto"), n(k.entries.size, tr("Eintrag"), tr("Einträge")) + if (k.enabled) "" else tr(" (aus)"),
                StateCodec.encodeCash(k) != StateCodec.encodeCash(c.cash))
        }
        b.plans?.let { p -> out += Part("plans", tr("Sparpläne"), n(p.size, tr("Sparplan"), tr("Sparpläne")), SavingsPlans.encode(p) != SavingsPlans.encode(c.plans)) }
        b.alerts?.let { a ->
            out += Part("alerts", tr("Alarme"), n(a.size, tr("Alarm"), tr("Alarme")), sigAlerts(a) != sigAlerts(c.alerts))
        }
        b.watchlist?.let { w ->
            val add = w.count { it !in c.watchlist }; val gone = c.watchlist.count { it !in w }
            out += Part("watchlist", "Watchlist", n(w.size, if (I18n.english) "symbol" else "Wert", tr("Werte")) + delta(add, gone), w != c.watchlist)
        }
        b.targets?.let { t -> out += Part("targets", tr("Zielkurse"), n(t.size, tr("Zielkurs"), tr("Zielkurse")), TickerMeta.encodeTargets(t) != TickerMeta.encodeTargets(c.targets)) }
        b.notes?.let { t -> out += Part("notes", tr("Notizen"), n(t.size, tr("Notiz"), tr("Notizen")), TickerMeta.encodeNotes(t) != TickerMeta.encodeNotes(c.notes)) }
        b.drawings?.let { d ->
            out += Part("drawings", tr("Chart-Linien"), n(d.values.sumOf { it.size }, tr("Zeichnung"), tr("Zeichnungen")) + tr(" bei ") + n(d.size, tr("Wert"), tr("Werten")),
                Drawings.encode(d) != Drawings.encode(c.drawings))
        }
        b.events?.let { e -> out += Part("events", tr("Termine"), n(e.size, if (I18n.english) "symbol" else "Wert", tr("Werte")) + tr(" mit Zahlen- und Ex-Tagen"), true) }
        return out
    }

    /** alerts compared by what they watch, not by their trigger state */
    private fun sigAlerts(a: List<Alert>) = a.map { "${it.ticker}|${it.condition}|${it.target}|${it.condition2}|${it.target2}|${it.note}|${it.expiresAt}" }.sorted()

    private fun delta(add: Int, gone: Int) = buildString {
        if (add > 0) append(tr(", {0} neu", add))
        if (gone > 0) append(tr(", {0} entfallen", gone))
    }

    /** The parts that are checked at first: everything that differs. */
    fun defaultSelection(parts: List<Part>): Set<String> = parts.filter { it.changed }.map { it.key }.toSet()
}
