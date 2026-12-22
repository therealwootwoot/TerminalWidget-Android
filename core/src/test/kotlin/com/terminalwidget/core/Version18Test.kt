package com.terminalwidget.core

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Version18Test {
    private val plain = """{"TerminalWidgetBackup":1,"Portfolio":{}}"""
    private fun names(zip: ByteArray) = ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }

    @Test fun zipBackupComesBack() {
        val zip = BackupFile.build(plain, BackupFile.Form.ZIP, "", mapOf("Buchungen.csv" to "a;b\r\n"))
        assertTrue(DesktopSync.looksComplete(zip))
        assertEquals(listOf(BackupFile.ENTRY, "Buchungen.csv"), names(zip))
        assertEquals(plain, BackupFile.unzip(zip))
        // a ZIP of the desktop is something else, and this one holds nothing for the desktop review
        assertTrue(DesktopSync.unzip(zip).isEmpty())
    }

    @Test fun encryptedZipLeaksNothing() {
        val zip = BackupFile.build(plain, BackupFile.Form.ZIP, "geheim", mapOf("Buchungen.csv" to "NVDA"), rounds = 1000)
        assertEquals(listOf(BackupFile.ENTRY), names(zip))
        val inside = BackupFile.unzip(zip)!!
        assertTrue(BackupCrypto.isEncrypted(inside))
        assertFalse("Portfolio" in inside)
        assertEquals(plain, BackupCrypto.decrypt(inside, "geheim"))
        assertNull(BackupCrypto.decrypt(inside, "falsch"))
        val json = BackupFile.build(plain, BackupFile.Form.JSON, "geheim", rounds = 1000).toString(Charsets.UTF_8)
        assertEquals(plain, BackupCrypto.decrypt(json, "geheim"))
    }

    @Test fun otherZipIsNotABackup() {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { it.putNextEntry(java.util.zip.ZipEntry("portfolio.json")); it.write("{}".toByteArray()); it.closeEntry() }
        assertNull(BackupFile.unzip(out.toByteArray()))
    }

    @Test fun csvTablesCanBeImportedAgain() {
        val tx = listOf(
            Transaction("1", "2026-01-05", "NVDA", Transaction.BUY, 1.5, 1234.56, 1.0, "USD", note = "=1+1; Test"),
            Transaction("2", "2026-02-05", "NVDA", Transaction.SELL, 0.5, 1300.0, 0.0, "USD"),
        )
        val text = BackupFile.transactions(listOf("Haupt" to tx))
        assertTrue("\"'=1+1; Test\"" in text)
        val rows = CsvImport.parse(text)
        assertEquals("Datum", rows.headers.first())
        val back = CsvImport.rows(rows, CsvImport.guessColumns(rows.headers))
        assertEquals(listOf(Transaction.BUY, Transaction.SELL), back.map { it.type })
        assertEquals(listOf(1.5, 0.5), back.map { it.shares })
        assertEquals(1234.56, back[0].price, 1e-9)
        assertTrue(BackupFile.positions(listOf("Haupt" to listOf(Position("NVDA", 1.0, 1234.56, "USD")))).endsWith("NVDA;1;1234,56;USD;Haupt\r\n"))
    }

    @Test fun syncHistory() {
        fun idle(at: Long) = SyncEntry(at, "Pixel", auto = true, ok = true, revision = 7)
        var log = SyncLog.add(emptyList(), idle(1))
        log = SyncLog.add(log, idle(2))
        assertEquals(1, log.size); assertEquals(2, log[0].times); assertEquals(2L, log[0].at)
        log = SyncLog.add(log, SyncEntry(3, "Pixel", true, true, 8, up = listOf("ALERTS"), down = listOf("NOTES")))
        assertEquals(2, log.size)
        assertEquals("Gesendet: Alarme · Empfangen: Notizen", SyncLog.describe(log[0]))
        assertEquals("Keine Änderungen", SyncLog.describe(log[1]))
        assertEquals(log, SyncLog.decode(SyncLog.encode(log)))
        assertEquals(emptyList(), SyncLog.decode("kaputt"))
        repeat(100) { i -> log = SyncLog.add(log, SyncEntry(10L + i, "Pixel", false, false, 8, text = "Fehler $i")) }
        assertEquals(SyncLog.KEEP, log.size)
        assertEquals("Pixel 9", SyncLog.deviceName("  Pixel\n 9 ".replace("\n", ""), "x"))
        assertEquals("Galaxy", SyncLog.deviceName(" \n", "Galaxy"))
        assertEquals("Davids-Pixel-9", SyncLog.fileSafe("Davids Pixel/9"))
    }

    @Test fun deliveryCheck() {
        val good = NoteInput(true, NoteKind.entries.associateWith { ChannelState.ON }, emptySet(), false, false, false, true, false)
        assertTrue(NoteCheck.ok(NoteCheck.rows(good)))
        assertTrue(NoteCheck.rows(good).all { it.health == Health.OK })
        assertFalse(NoteCheck.ok(NoteCheck.rows(good.copy(allowed = false))))
        val blocked = good.copy(channels = good.channels + (NoteKind.IBKR to ChannelState.BLOCKED))
        assertFalse(NoteCheck.ok(NoteCheck.rows(blocked)))
        // a category that is off in the app anyway is no problem
        assertTrue(NoteCheck.ok(NoteCheck.rows(blocked.copy(off = setOf(NoteKind.IBKR)))))
        assertFalse(NoteCheck.ok(NoteCheck.rows(good.copy(backgroundRestricted = true))))
        assertTrue(NoteCheck.ok(NoteCheck.rows(good.copy(batteryLimited = true, doNotDisturb = true, quiet = true))))
        val log = NoteCheck.add(emptyList(), NoteEntry(5, "alerts", "Alarm: NVDA", NoteResult.SHOWN))
        assertEquals(log, NoteCheck.decode(NoteCheck.encode(log)))
        assertEquals("8:30", NoteCheck.clock(510))
        assertEquals(NoteCheck.MORNING.first, NoteCheck.shift(NoteCheck.MORNING.first, -1, NoteCheck.MORNING))
    }

    @Test fun searchOverEverything() {
        val items = listOf(
            SearchItem(SearchItem.Group.SYMBOL, "NVDA", "NVIDIA Corporation", "chart:NVDA"),
            SearchItem(SearchItem.Group.SYMBOL, "SAP.DE", "SAP SE", "chart:SAP.DE"),
            SearchItem(SearchItem.Group.SETTING, "Ruhezeit für Alarme", "Hinweise & Schutz", "settings:3", "nachts lautlos quiet"),
            SearchItem(SearchItem.Group.PAGE, "Jahre & Steuer", "Depot", "page:years", "KESt tax"),
            SearchItem(SearchItem.Group.ALERT, "NVDA", "≥ 200,00 USD", "alerts"),
        )
        assertEquals(emptyList(), GlobalSearch.find("  ", items))
        assertEquals(listOf("chart:NVDA", "alerts"), GlobalSearch.find("nvd", items).flatMap { it.second }.map { it.target })
        assertEquals("chart:NVDA", GlobalSearch.find("nvidia corp", items).single().second.single().target)
        assertEquals("settings:3", GlobalSearch.find("fur alarme", items).first().second.single().target)
        assertEquals("page:years", GlobalSearch.find("kest", items).single().second.single().target)
        assertEquals("settings:3", GlobalSearch.find("Lautlos", items).single().second.single().target)
        assertEquals(emptyList(), GlobalSearch.find("nvda xyz", items))
    }
}
