package com.terminalwidget.core

import kotlinx.serialization.json.*

/**
 * One finished cloud sync on this phone. [up] and [down] are dataset names, [device] the name the phone had then.
 * It stays on the phone: the shared document of the PC has a closed schema without a field for it.
 */
data class SyncEntry(
    val at: Long, val device: String, val auto: Boolean, val ok: Boolean, val revision: Long,
    val up: List<String> = emptyList(), val down: List<String> = emptyList(), val text: String = "",
    /** how often the same result came in a row; an idle automatic sync must not push everything else out */
    val times: Int = 1,
)

object SyncLog {
    const val KEEP = 60

    /** Newest first. Repeated runs without a change, or with the same error, are counted on one line. */
    fun add(log: List<SyncEntry>, e: SyncEntry): List<SyncEntry> {
        val last = log.firstOrNull()
        val same = last != null && e.up.isEmpty() && e.down.isEmpty() && last.up.isEmpty() && last.down.isEmpty() &&
            last.ok == e.ok && last.auto == e.auto && last.device == e.device && last.text == e.text && last.revision == e.revision
        return if (same) listOf(e.copy(times = last!!.times + 1)) + log.drop(1) else (listOf(e) + log).take(KEEP)
    }

    fun encode(log: List<SyncEntry>): String = JsonArray(log.map { e ->
        buildJsonObject {
            put("t", e.at); put("dev", e.device); put("auto", e.auto); put("ok", e.ok); put("rev", e.revision)
            put("up", JsonArray(e.up.map(::JsonPrimitive))); put("down", JsonArray(e.down.map(::JsonPrimitive)))
            put("text", e.text); put("n", e.times)
        }
    }).toString()

    fun decode(text: String?): List<SyncEntry> = runCatching {
        Json.parseToJsonElement(text.orEmpty()).jsonArray.map { row ->
            val o = row.jsonObject
            fun names(k: String) = o.getValue(k).jsonArray.map { it.jsonPrimitive.content }
            SyncEntry(o.getValue("t").jsonPrimitive.long, o.getValue("dev").jsonPrimitive.content, o.getValue("auto").jsonPrimitive.boolean,
                o.getValue("ok").jsonPrimitive.boolean, o.getValue("rev").jsonPrimitive.long, names("up"), names("down"),
                o.getValue("text").jsonPrimitive.content, o.getValue("n").jsonPrimitive.int)
        }
    }.getOrDefault(emptyList())

    /** What the history shows for one entry. [up]/[down] hold [Dataset] names, translated here. */
    fun describe(e: SyncEntry): String {
        fun labels(names: List<String>) = names.distinct().joinToString(", ") { n -> Dataset.entries.firstOrNull { it.name == n }?.label ?: n }
        return when {
            !e.ok -> e.text.ifEmpty { tr("Fehlgeschlagen") }
            e.up.isEmpty() && e.down.isEmpty() -> e.text.ifEmpty { tr("Keine Änderungen") }
            else -> listOfNotNull(
                e.up.takeIf { it.isNotEmpty() }?.let { tr("Gesendet: {0}", labels(it)) },
                e.down.takeIf { it.isNotEmpty() }?.let { tr("Empfangen: {0}", labels(it)) },
                e.text.takeIf { it.isNotEmpty() },
            ).joinToString(" · ")
        }
    }

    /** A device name without line breaks and odd characters, at most 30 long; [fallback] when nothing is left. */
    fun deviceName(raw: String, fallback: String): String =
        raw.filter { !it.isISOControl() }.trim().take(30).trim().ifEmpty { fallback.trim().take(30).ifEmpty { "Android" } }

    /** The part of a file name that names the device. */
    fun fileSafe(name: String): String = name.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(30).ifEmpty { "Handy" }
}
