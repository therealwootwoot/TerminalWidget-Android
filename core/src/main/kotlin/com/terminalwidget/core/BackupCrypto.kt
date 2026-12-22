package com.terminalwidget.core

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password encryption for backup files: PBKDF2-HMAC-SHA256 (200k rounds) -> AES-256-GCM. The file is a small
 * JSON object {"twenc":1,"salt":..,"iv":..,"data":..} (Base64), so a wrong password or a changed file is
 * detected (GCM tag) instead of producing garbage.
 */
object BackupCrypto {
    private const val ROUNDS = 200_000
    private val rnd = SecureRandom()

    fun isEncrypted(text: String): Boolean = text.trimStart().startsWith("{") && text.contains("\"twenc\"") && text.contains("\"data\"")

    private fun key(pass: CharArray, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, rounds, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    fun encrypt(plain: String, pass: String, rounds: Int = ROUNDS): String {
        require(pass.isNotEmpty()) { tr("Passwort fehlt") }
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pass.toCharArray(), salt, rounds), GCMParameterSpec(128, iv))
        val data = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b = Base64.getEncoder()
        return """{"twenc":1,"rounds":$rounds,"salt":"${b.encodeToString(salt)}","iv":"${b.encodeToString(iv)}","data":"${b.encodeToString(data)}"}"""
    }

    /** The plain text, or null for a wrong password, a damaged file or something that is not an encrypted backup. */
    fun decrypt(text: String, pass: String): String? = runCatching {
        fun field(k: String) = Regex("\"$k\"\\s*:\\s*\"([^\"]*)\"").find(text)!!.groupValues[1]
        val rounds = Regex("\"rounds\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: ROUNDS
        if (rounds !in 1000..2_000_000) return null
        val d = Base64.getDecoder()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(pass.toCharArray(), d.decode(field("salt")), rounds), GCMParameterSpec(128, d.decode(field("iv"))))
        String(c.doFinal(d.decode(field("data"))), Charsets.UTF_8)
    }.getOrNull()
}
