package com.terminalwidget.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class I18nTest {
    private val before = I18n.language
    @AfterTest fun reset() { I18n.language = before }

    private fun unescape(s: String): String = Regex("""\\(u[0-9a-fA-F]{4}|.)""").replace(s) { m ->
        val c = m.groupValues[1]
        when {
            c.length == 5 -> c.drop(1).toInt(16).toChar().toString()
            c == "n" -> "\n"; c == "r" -> "\r"; c == "t" -> "\t"
            else -> c
        }
    }

    /** Every text the app shows goes through tr("…") with a plain literal; here each one must have an English side. */
    @Test fun everyTextHasAnEnglishSide() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/src/main").isDirectory }
        val en = englishTexts()
        val call = Regex("""\btr\("((?:[^"\\]|\\.)*)"(,?)""")
        val slot = Regex("""\{\d+}""")
        val problems = mutableListOf<String>()
        var found = 0
        for (dir in listOf("core/src/main", "app/src/main")) File(root, dir).walk().filter { it.extension == "kt" && it.name != "EnglishTexts.kt" }.forEach { f ->
            call.findAll(f.readText()).forEach { m ->
                found++
                val raw = m.groupValues[1]
                if (Regex("""(?<!\\)\$[A-Za-z{]""").containsMatchIn(raw)) { problems += "${f.name}: template in \"$raw\""; return@forEach }
                val key = unescape(raw)
                val text = en[key]
                if (text == null) problems += "${f.name}: no English for \"$key\""
                else if (slot.findAll(key).map { it.value }.toSortedSet() != slot.findAll(text).map { it.value }.toSortedSet()) problems += "${f.name}: placeholders of \"$key\""
                if (slot.containsMatchIn(key) != (m.groupValues[2] == ",")) problems += "${f.name}: arguments of \"$key\""
            }
        }
        assertTrue(found > 1000, "only $found texts found")
        assertEquals(emptyList(), problems)
    }

    @Test fun storedGermanValuesAreShownInEnglish() {
        val stored = Transaction.TYPES + CashAccount.MANUAL.map { it.first } + CashAccount.CORRECTION + listOf(Events.EARNINGS, Events.EX, Events.PAY)
        assertEquals(stored, stored.map { tr(it) })
        I18n.language = Language.EN
        assertEquals(listOf("Buy", "Sell", "Dividend"), listOf(Transaction.BUY, Transaction.SELL, Transaction.DIVIDEND).map { tr(it) })
        assertTrue(stored.none { tr(it) == it })
        assertEquals("Day% <=", tr("Tag% <="))
        // a name a person chose stays
        assertEquals("Mein Depot", tr("Mein Depot"))
    }

    @Test fun placeholders() {
        assertEquals("a 1 b 2 {2}", tr("a {0} b {1} {2}", 1, 2))
        assertEquals("{0} in {1}", tr("{0} in {1}", "{0}", "{1}"))
        assertEquals("offen {", tr("offen {"))
        assertEquals("null", tr("{0}", null as Any?))
    }

    @Test fun numbersAndDates() {
        assertEquals("1.234,50 €", Fmt.money(1234.5, "EUR"))
        assertEquals("1234,5", Fmt.editable(1234.5, 4, 0))
        assertEquals("1234", Fmt.editable(1234.0, 4, 0))
        assertEquals("100", Fmt.editable(100.0, 0))
        assertEquals(1.234, Fmt.input("1,234"))
        assertEquals("09.03.2026", I18n.date("2026-03-09"))
        assertEquals("09.12.2026 08:15", DesktopSync.stampLabel("20261209_081500"))
        I18n.language = Language.EN
        assertEquals("1,234.50 €", Fmt.money(1234.5, "EUR"))
        assertEquals("1.2 M", Fmt.compact(1_234_567.0))
        assertEquals("1234.5", Fmt.editable(1234.5, 4, 0))
        assertEquals("1234.50", Fmt.editable(1234.5, 2))
        assertEquals(1234.0, Fmt.input("1,234"))
        assertEquals(1234567.5, Fmt.input("1,234,567.5"))
        assertEquals(1.23, Fmt.input("1,23"))
        assertEquals(-12.5, Fmt.input("-12.5"))
        assertNull(Fmt.input("abc"))
        // files and stored values are read the same way in both languages
        assertEquals(1.234, Fmt.parseDecimal("1,234"))
        assertEquals(-1234.56, Fmt.formatted("−1,234.56 €"))
        assertEquals("09/03/26", I18n.date("2026-03-09", short = true))
        assertEquals("09/03/2026 14:05", java.time.LocalDateTime.of(2026, 3, 9, 14, 5).format(I18n.dates("dd.MM.yyyy HH:mm")))
        assertEquals("9/3", java.time.LocalDate.of(2026, 3, 9).format(I18n.dates("d.M.")))
        assertEquals("Mon 09/03", java.time.LocalDate.of(2026, 3, 9).format(I18n.dates("EE dd.MM.")))
        assertEquals("2026-03-09", Bookings.isoDate(I18n.date("2026-03-09")))
    }

    @Test fun setting() {
        assertEquals(Language.DE, I18n.resolve(null, "en"))
        assertEquals(Language.EN, I18n.resolve("en", "de"))
        assertEquals(Language.DE, I18n.resolve("system", "de"))
        assertEquals(Language.EN, I18n.resolve("system", "fr"))
    }
}
