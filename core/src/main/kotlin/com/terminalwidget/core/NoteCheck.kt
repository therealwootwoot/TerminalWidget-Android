package com.terminalwidget.core

import kotlinx.serialization.json.*

/** The kinds of notifications. Each has its own switch in the app and its own Android channel [channel]. */
enum class NoteKind(val channel: String, val label: String, val hint: String) {
    ALERTS("alerts", tr("Kursalarme"), tr("Wenn ein Alarm auslöst")),
    REPORT("report", tr("Tagesbericht"), tr("Depot am Morgen und nach US-Börsenschluss")),
    SAVINGS("info", tr("Sparpläne"), tr("Wenn ein Sparplan gebucht wurde")),
    IBKR("ibkr", "Interactive Brokers", tr("Wenn neue Buchungen zum Prüfen da sind")),
    BACKUP("backup", tr("Sicherung"), tr("Wenn die automatische Sicherung angehalten ist")),
    SYNC("sync", "Cloud-Sync", tr("Wenn der Abgleich auf deine Prüfung wartet")),
}

enum class ChannelState { ON, SILENT, BLOCKED }

/** SHOWN = Android listed it right after sending, MISSING = sent but not listed, BLOCKED = Android does not allow it, OFF = switched off in the app. */
enum class NoteResult { SHOWN, MISSING, BLOCKED, OFF }

/** One notification the app wanted to show. Titles only, so no amounts end up here. */
data class NoteEntry(val at: Long, val kind: String, val title: String, val result: NoteResult)

data class NoteInput(
    val allowed: Boolean,
    val channels: Map<NoteKind, ChannelState>,
    val off: Set<NoteKind>,
    val doNotDisturb: Boolean,
    /** Android may delay the app in the background to save battery */
    val batteryLimited: Boolean,
    val backgroundRestricted: Boolean,
    val refreshScheduled: Boolean,
    val quiet: Boolean,
)

object NoteCheck {
    const val KEEP = 30

    /** What stands in the way of a notification, worst first. */
    fun rows(i: NoteInput): List<HealthRow> = buildList {
        add(HealthRow(tr("Erlaubnis"), if (i.allowed) Health.OK else Health.PROBLEM,
            if (i.allowed) tr("Android erlaubt Benachrichtigungen") else tr("Android blockiert alle Benachrichtigungen der App")))
        val blocked = i.channels.filter { (k, s) -> s == ChannelState.BLOCKED && k !in i.off }.keys
        if (blocked.isNotEmpty()) add(HealthRow(tr("Kategorien"), Health.PROBLEM, tr("In Android abgeschaltet: {0}", blocked.joinToString(", ") { it.label })))
        if (i.channels[NoteKind.ALERTS] == ChannelState.SILENT && NoteKind.ALERTS !in i.off)
            add(HealthRow(tr("Ton"), Health.INFO, tr("Kursalarme erscheinen lautlos, so ist es in Android eingestellt")))
        if (i.off.isNotEmpty()) add(HealthRow(tr("In der App aus"), Health.INFO, i.off.sortedBy { it.ordinal }.joinToString(", ") { it.label }))
        if (i.backgroundRestricted) add(HealthRow(tr("Hintergrund"), Health.PROBLEM, tr("Android verbietet der App die Arbeit im Hintergrund. Alarme kommen dann nur bei geöffneter App.")))
        else if (!i.refreshScheduled) add(HealthRow(tr("Hintergrund"), Health.PROBLEM, tr("Keine Aktualisierung geplant. App neu öffnen.")))
        else add(HealthRow(tr("Hintergrund"), Health.OK, tr("Kurse und Alarme werden etwa alle 15 Min. geprüft")))
        if (i.batteryLimited && !i.backgroundRestricted) add(HealthRow(tr("Akku"), Health.INFO, tr("Der Akkusparmodus kann Alarme verzögern. Ausnahme in den App-Infos unter Akku möglich.")))
        if (i.doNotDisturb) add(HealthRow(tr("Nicht stören"), Health.INFO, tr("Ist gerade an. Benachrichtigungen kommen lautlos oder später.")))
        if (i.quiet) add(HealthRow(tr("Ruhezeit"), Health.INFO, tr("Ist gerade aktiv. Alarme kommen ohne Ton.")))
    }

    fun ok(rows: List<HealthRow>): Boolean = rows.none { it.health == Health.PROBLEM }

    fun add(log: List<NoteEntry>, e: NoteEntry): List<NoteEntry> = (listOf(e) + log).take(KEEP)

    fun encode(log: List<NoteEntry>): String = JsonArray(log.map { e ->
        buildJsonObject { put("t", e.at); put("k", e.kind); put("title", e.title); put("r", e.result.name) }
    }).toString()

    fun decode(text: String?): List<NoteEntry> = runCatching {
        Json.parseToJsonElement(text.orEmpty()).jsonArray.map { row ->
            val o = row.jsonObject
            fun s(k: String) = o.getValue(k).jsonPrimitive.content
            NoteEntry(s("t").toLong(), s("k"), s("title"), NoteResult.valueOf(s("r")))
        }
    }.getOrDefault(emptyList())

    fun label(r: NoteResult): String = when (r) {
        NoteResult.SHOWN -> tr("angekommen")
        NoteResult.MISSING -> tr("nicht angezeigt")
        NoteResult.BLOCKED -> tr("von Android blockiert")
        NoteResult.OFF -> tr("in der App aus")
    }

    /** "8:30" style minutes of the day in steps of 15, kept inside [range]. */
    fun shift(minutes: Int, steps: Int, range: IntRange): Int = (minutes + steps * 15).coerceIn(range)
    fun clock(minutes: Int): String = "%d:%02d".format(minutes / 60, minutes % 60)
    val MORNING = 5 * 60..12 * 60
    val EVENING = 16 * 60..23 * 60 + 45
}
