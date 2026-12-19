package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupCryptoTest {
    private val plain = """{"terminalwidget-backup":1,"positions":[{"ticker":"NVDA","shares":3}],"umlaut":"Größe €"}"""

    @Test fun roundTrip() {
        val enc = BackupCrypto.encrypt(plain, "geheim", rounds = 2000)
        assertTrue(BackupCrypto.isEncrypted(enc))
        assertFalse(enc.contains("NVDA"))
        assertEquals(plain, BackupCrypto.decrypt(enc, "geheim"))
    }

    @Test fun wrongPasswordOrDamage() {
        val enc = BackupCrypto.encrypt(plain, "geheim", rounds = 2000)
        assertNull(BackupCrypto.decrypt(enc, "falsch"))
        val i = enc.indexOf("\"data\":\"") + 10
        val bad = enc.substring(0, i) + (if (enc[i] == 'A') 'B' else 'A') + enc.substring(i + 1)
        assertNull(BackupCrypto.decrypt(bad, "geheim"))
        assertNull(BackupCrypto.decrypt("{\"x\":1}", "geheim"))
        assertFalse(BackupCrypto.isEncrypted(plain))
    }

    @Test fun eachEncryptionDiffers() {
        assertNotEquals(BackupCrypto.encrypt(plain, "p", 1000), BackupCrypto.encrypt(plain, "p", 1000))
    }
}
