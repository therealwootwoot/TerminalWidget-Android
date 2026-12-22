package com.terminalwidget.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class DesktopSyncTest {
    @Test fun partialPortfolioOrRepeatedTradeCannotReplaceLocalData() {
        val t = Transaction("a", "2026-01-02", "SAP.DE", Transaction.BUY, 2.0, 100.0)
        val b = DesktopSync.read(mapOf(
            "portfolio.json" to """{"SAP.DE":{"Shares":1},"NVDA":{}}""",
            "transactions.json" to StateCodec.encodeTransactions(listOf(t, t)),
        ), "fixture", "")
        assertNull(b.positions)
        assertNull(b.transactions)
        assertTrue(b.empty)
    }

    @Test fun names() {
        val n = listOf("TerminalWidget_Sicherung_PC-A_20261201_080000.zip", "TerminalWidget_Sicherung_LAPTOP_20261208_221500.zip", "urlaub.zip",
            "TerminalWidget-Sicherung-2026-12-09.json")
        assertEquals("TerminalWidget_Sicherung_LAPTOP_20261208_221500.zip", DesktopSync.newestZip(n))
        assertEquals("08.12.2026 22:15", DesktopSync.stampLabel(DesktopSync.stampOf(n[1])!!))
        assertEquals("LAPTOP", DesktopSync.pcOf(n[1]))
        assertNull(DesktopSync.stampOf("urlaub.zip"))
    }

    @Test fun zipAndParts() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(n: String, t: String) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
            put("config.json", """{"Watchlist":["AAPL","SAP.DE"],"OwnTargets":{"AAPL":{"Price":250,"Currency":"USD"}},"PushTokenEnc":""}""")
            put("portfolio.json", "﻿" + """{"AAPL":{"Shares":10,"AvgPrice":150,"Currency":"USD"},"SAP.DE":{"Shares":5,"AvgPrice":120,"Currency":"EUR"}}""")
            put("depots\\x\\portfolio.json", """{"MSFT":{"Shares":1,"AvgPrice":1,"Currency":"USD"}}""")
            put("quote_cache.json", "[]")
        }
        val files = DesktopSync.unzip(bos.toByteArray())
        assertEquals(setOf("config.json", "portfolio.json"), files.keys)
        val b = DesktopSync.read(files, "x.zip", "20261208_221500")
        assertFalse(b.empty)
        assertEquals(2, b.positions!!.size)
        assertEquals(250.0, b.targets!!["AAPL"]!!.price)
        val cur = DesktopSync.Current(listOf("AAPL"), listOf(Position("AAPL", 10.0, 150.0, "USD")), emptyList(), emptyList(), CashAccount(),
            emptyList(), emptyMap(), emptyMap())
        val parts = DesktopSync.parts(b, cur)
        val pos = parts.first { it.key == "positions" }
        assertTrue(pos.changed); assertTrue(pos.detail.contains("1 neu"))
        assertNotNull(parts.firstOrNull { it.key == "watchlist" })
        assertTrue("positions" in DesktopSync.defaultSelection(parts))
        val same = DesktopSync.parts(b, cur.copy(positions = b.positions!!.reversed()))
        assertFalse(same.first { it.key == "positions" }.changed)
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return bos.toByteArray()
    }

    @Test fun halfSyncedZipIsNotComplete() {
        val full = zip("portfolio.json" to """{"AAPL":{"Shares":1,"AvgPrice":1,"Currency":"USD"}}""", "config.json" to """{"Watchlist":["AAPL"]}""")
        assertTrue(DesktopSync.looksComplete(full))
        // OneDrive placeholder / partial download: the central directory at the end is missing
        assertFalse(DesktopSync.looksComplete(full.copyOf(full.size / 2)))
        assertFalse(DesktopSync.looksComplete(ByteArray(0)))
        assertFalse(DesktopSync.looksComplete("{\"not\":\"zip\"}".toByteArray()))
    }

    @Test fun newestZipsFirstAcrossPcs() {
        val names = listOf("TerminalWidget_Sicherung_PC_20261201_080000.zip", "notes.txt", "TerminalWidget_Sicherung_LAPTOP_20261209_070000.zip",
            "TerminalWidget_Sicherung_PC_20261208_220000.zip", "TerminalWidget_Sicherung_PC_20261101_080000.zip")
        assertEquals(listOf("TerminalWidget_Sicherung_LAPTOP_20261209_070000.zip", "TerminalWidget_Sicherung_PC_20261208_220000.zip",
            "TerminalWidget_Sicherung_PC_20261201_080000.zip"), DesktopSync.zipsNewestFirst(names))
        assertEquals(DesktopSync.newestZip(names), DesktopSync.zipsNewestFirst(names).first())
        assertTrue(DesktopSync.zipsNewestFirst(listOf("a.zip")).isEmpty())
    }

    @Test fun oversizedEntryIsRejected() {
        val big = zip("transactions.json" to "[" + " ".repeat(9 * 1024 * 1024) + "]")
        assertTrue(runCatching { DesktopSync.unzip(big) }.isFailure)
    }

    @Test fun readableErrorTexts() {
        assertTrue(DesktopSync.errorText(SecurityException("Permission Denial: ...")).contains("neu wählen"))
        assertTrue(DesktopSync.errorText(java.io.FileNotFoundException("x")).contains("nicht gefunden"))
        assertTrue(DesktopSync.errorText(java.util.zip.ZipException("x")).contains("beschädigt"))
        assertTrue(DesktopSync.errorText(java.io.IOException("reset")).contains("später"))
        assertEquals("Die Sicherung ist zu groß", DesktopSync.errorText(IllegalStateException("Die Sicherung ist zu groß")))
    }

    @Test fun brokenPartsAreLeftOutNotReplaced() {
        val b = DesktopSync.read(mapOf("portfolio.json" to "kaputt", "alerts.json" to "[]", "config.json" to "{}"), "x", "20261209_000000")
        assertNull(b.positions)
        val parts = DesktopSync.parts(b, DesktopSync.Current(emptyList(), listOf(Position("SAP.DE", 1.0, 1.0, "EUR")), emptyList(), emptyList(),
            CashAccount(), emptyList(), emptyMap(), emptyMap()))
        assertNull(parts.firstOrNull { it.key == "positions" })
        assertFalse("positions" in DesktopSync.defaultSelection(parts))
    }

    @Test fun drawingsArePartOfTheSync() {
        val files = DesktopSync.unzip(zip("drawings.json" to """{"AAPL":[{"Id":"a","Kind":"H","T1":1,"P1":180,"Cur":"USD"}]}"""))
        val b = DesktopSync.read(files, "x", "20261218_080000")
        assertFalse(b.empty)
        val cur = DesktopSync.Current(emptyList(), emptyList(), emptyList(), emptyList(), CashAccount(), emptyList(), emptyMap(), emptyMap())
        val p = DesktopSync.parts(b, cur).single { it.key == "drawings" }
        assertTrue(p.changed)
        assertEquals("1 Zeichnung bei 1 Wert", p.detail)
        assertFalse(DesktopSync.parts(b, cur.copy(drawings = b.drawings!!)).single { it.key == "drawings" }.changed)
    }

    @Test fun phoneExportNamesAndPruning() {
        assertEquals("TerminalWidget_Handy_20261219_101500.json", DesktopSync.exportName("20261219_101500"))
        assertTrue(DesktopSync.isPhoneExport("TerminalWidget_Handy_20261219_101500.json"))
        assertTrue(!DesktopSync.isPhoneExport("portfolio.json"))
        assertTrue(!DesktopSync.isPhoneExport("TerminalWidget_Sicherung_PC_20261219_101500.zip"))
        val names = (1..7).map { "TerminalWidget_Handy_2026121${it}_000000.json" } + listOf("portfolio.json", "TerminalWidget_Sicherung_PC_20261201_000000.zip")
        assertEquals(listOf("TerminalWidget_Handy_20261212_000000.json", "TerminalWidget_Handy_20261211_000000.json"), DesktopSync.exportsToPrune(names, 5))
    }
}
