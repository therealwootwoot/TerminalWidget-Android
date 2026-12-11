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
}
