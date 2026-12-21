package com.terminalwidget.app.data

import android.content.Context
import android.util.AtomicFile
import com.terminalwidget.core.*
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Same password/refresh grants, owner RLS and compare-and-append RPC as CloudRest.ps1. */
internal class Supabase private constructor(
    private val url: String, private val key: String, val depot: String, private val session: JsonObject,
) : RevisionStore {
    val account = session.getValue("account").jsonPrimitive.content + "/" + depot
    private fun rest(route: String, body: JsonObject? = null) =
        request(url, key, "/rest/v1/$route", body, session.getValue("access").jsonPrimitive.content)

    override fun head(): Revision? {
        val rows = rest("widget_revisions?select=revision,checksum&order=revision.desc&limit=1").jsonArray
        if (rows.isEmpty()) return null
        val row = rows.single().jsonObject
        return Revision(row.getValue("revision").jsonPrimitive.long, row.getValue("checksum").jsonPrimitive.content)
    }

    override fun read(revision: Revision): String =
        rest("widget_revisions?select=payload&revision=eq.${revision.number}&limit=1")
            .jsonArray.single().jsonObject.getValue("payload").jsonPrimitive.content

    override fun append(expected: Long, document: String): Long {
        require(expected > 0)
        return rest("rpc/widget_append", buildJsonObject {
            put("expected", expected)
            put("document", document)
        }).jsonPrimitive.long
    }

    companion object {
        private fun request(url: String, key: String, path: String, body: JsonObject?, token: String? = null): JsonElement {
            require(publicEndpoint(url, key))
            val http = URL(url + path).openConnection() as HttpURLConnection
            try {
                http.instanceFollowRedirects = false
                http.useCaches = false
                http.connectTimeout = 15_000
                http.readTimeout = 25_000
                http.setRequestProperty("apikey", key)
                http.setRequestProperty("Accept", "application/json")
                if (token != null) http.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    http.requestMethod = "POST"
                    http.doOutput = true
                    http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    val bytes = body.toString().toByteArray()
                    http.setFixedLengthStreamingMode(bytes.size)
                    http.outputStream.use { it.write(bytes) }
                }
                when (val code = http.responseCode) {
                    in 200..299 -> Unit
                    408, 429, in 500..599 -> throw IOException()
                    409 -> throw SyncFailure("Konflikt (409). Vorschau neu laden.")
                    400, 401, 403 -> throw SyncFailure("HTTP $code · Anmeldung und Zugriffsrechte prüfen.")
                    else -> throw SyncFailure("HTTP $code · Projekt und Schema prüfen.")
                }
                val out = ByteArrayOutputStream()
                http.inputStream.use { stream ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 64 * 1024 * 1024)
                        out.write(buffer, 0, n)
                    }
                }
                return Json.parseToJsonElement(out.toString("UTF-8"))
            } finally { http.disconnect() }
        }

        private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "widget-session"))
        fun forget(context: Context) = file(context).delete()

        private fun authorize(context: Context, url: String, key: String, depot: String, grant: String,
                              body: JsonObject, previous: String? = null): Supabase {
            if (!publicEndpoint(url, key)) throw SyncFailure("Projekt-URL oder öffentlicher Schlüssel ungültig.")
            require(depot.matches(Regex("[a-z0-9][a-z0-9_-]{0,63}")))
            val auth = request(url, key, "/auth/v1/token?grant_type=$grant", body).jsonObject
            fun token(name: String) = auth.getValue(name).jsonPrimitive.content.also { require(it.isNotBlank() && it != "null") }
            val id = auth.getValue("user").jsonObject.getValue("id").jsonPrimitive.content
            java.util.UUID.fromString(id)
            val account = cloudHash("$url/$id")
            require(previous == null || account == previous)
            val session = buildJsonObject {
                put("url", url)
                put("key", key)
                put("account", account)
                put("depot", depot)
                put("access", token("access_token"))
                put("refresh", token("refresh_token"))
                put("expires", System.currentTimeMillis() + auth.getValue("expires_in").jsonPrimitive.long * 1000)
            }
            val protected = Secret.protect(session.toString())
            if (protected.isBlank()) throw SyncFailure("Android Keystore nicht verfügbar.")
            val f = file(context)
            val stream = f.startWrite()
            try {
                stream.write(protected.toByteArray())
                f.finishWrite(stream)
            } catch (e: Exception) {
                f.failWrite(stream)
                throw e
            }
            return Supabase(url, key, depot, session)
        }

        fun login(context: Context, url: String, key: String, depot: String, email: String, password: String) =
            authorize(context, url, key, depot, "password", buildJsonObject {
                put("email", email)
                put("password", password)
            })

        fun resume(context: Context): Supabase {
            val text = runCatching { Secret.unprotect(String(file(context).readFully())) }.getOrNull()
            if (text.isNullOrBlank()) throw SyncFailure("Bitte erneut anmelden.")
            val session = Json.parseToJsonElement(text).jsonObject
            fun value(name: String) = session.getValue(name).jsonPrimitive.content
            val url = value("url")
            val key = value("key")
            val depot = value("depot")
            if (value("expires").toLong() > System.currentTimeMillis() + 120_000) return Supabase(url, key, depot, session)
            return authorize(context, url, key, depot, "refresh_token",
                buildJsonObject { put("refresh_token", value("refresh")) }, value("account"))
        }
    }
}
