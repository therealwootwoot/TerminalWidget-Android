package com.terminalwidget.core

import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Language(val code: String, val locale: Locale) {
    DE("de", Locale.GERMANY), EN("en", Locale.UK)
}

/**
 * The app language. German texts are the keys, so a text without a translation stays readable.
 * Set once at process start: enum labels and file-level constants keep the language they were created in,
 * which is why the app restarts its process after a change.
 */
object I18n {
    @Volatile
    var language: Language = Language.DE

    val english: Boolean get() = language == Language.EN
    val locale: Locale get() = language.locale

    private val en: Map<String, String> by lazy { englishTexts() }

    /** Setting "de" / "en" / "system"; anything else counts as German, the language of all earlier versions. */
    fun resolve(setting: String?, systemLanguage: String): Language = when (setting) {
        "en" -> Language.EN
        "system" -> if (systemLanguage.startsWith("de")) Language.DE else Language.EN
        else -> Language.DE
    }

    internal fun text(german: String): String = if (english) en[german] ?: german else german

    /** A German date pattern in the order of the app language (dd.MM. becomes dd/MM). */
    fun pattern(german: String): String = if (!english) german else german
        .replace("dd.MM.yyyy", "dd/MM/yyyy").replace("dd.MM.yy", "dd/MM/yy").replace("dd.MM.", "dd/MM")
        .replace("d. MMMM", "d MMMM").replace("d.M.", "d/M").replace(" 'Uhr'", "")

    /** "2026-03-09" as 09.03.2026 / 09/03/2026, with [short] as 09.03.26 / 09/03/26. Other texts stay as they are. */
    fun date(iso: String, short: Boolean = false): String {
        if (iso.length < 10) return iso
        val s = if (english) "/" else "."
        return iso.substring(8, 10) + s + iso.substring(5, 7) + s + iso.substring(if (short) 2 else 0, 4)
    }

    fun dates(germanPattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern(germanPattern), locale)
}

/** [german] in the app language, with {0}, {1} … replaced by [args]. Also takes stored German values such as "Kauf". */
fun tr(german: String, vararg args: Any?): String {
    val t = I18n.text(german)
    if (args.isEmpty()) return t
    val out = StringBuilder(t.length + 16 * args.size)
    var i = 0
    while (i < t.length) {
        if (t[i] == '{') {
            val end = t.indexOf('}', i)
            val n = if (end > i) t.substring(i + 1, end).toIntOrNull() else null
            if (n != null && n in args.indices) { out.append(args[n]); i = end + 1; continue }
        }
        out.append(t[i++])
    }
    return out.toString()
}
