package com.terminalwidget.app.data

import android.content.Context
import android.util.AtomicFile
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import com.terminalwidget.core.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Independent of Store and all backup/sync paths. Changing provider discards the old credential. */
internal object AiClient {
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "analysis-provider"))
    private data class Saved(val config: AiConfig, val cipher: String)

    @Synchronized private fun read(context: Context): Saved {
        val bytes = try { file(context).readFully() } catch (_: java.io.FileNotFoundException) {
            return Saved(AiConfig(), "")
        }
        val data = Json.parseToJsonElement(String(bytes)).jsonObject
        fun field(name: String) = data.getValue(name).jsonPrimitive.content
        return Saved(AiConfig(AiProvider.valueOf(field("provider")), field("model"), field("origin")), field("key"))
    }

    suspend fun config(context: Context) = withContext(Dispatchers.IO) {
        runCatching { read(context).config }.getOrDefault(AiConfig())
    }

    private fun key(saved: Saved): String = Secret.unprotect(saved.cipher).ifEmpty {
        throw Problem(tr("Gemini-Schlüssel erneut eingeben."))
    }

    suspend fun save(context: Context, config: AiConfig, token: String) = withContext(Dispatchers.IO) {
        require(config.validModel() && config.validOrigin())
        require(config.provider != AiProvider.GEMINI || token.isBlank() || token.trim().all { it.code in 33..126 })
        val encrypted = if (config.provider == AiProvider.GEMINI) {
            if (token.isBlank()) read(context).also { key(it) }.cipher
            else Secret.protect(token.trim()).ifEmpty { throw Problem(tr("Schlüsselspeicher nicht verfügbar.")) }
        } else ""
        val bytes = buildJsonObject {
            put("provider", config.provider.name)
            put("model", config.model)
            put("origin", config.origin)
            put("key", encrypted)
        }.toString().toByteArray()
        synchronized(this@AiClient) {
            val file = file(context)
            val out = file.startWrite()
            try {
                out.write(bytes)
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }

    class Problem(val description: String) : Exception()

    suspend fun models(context: Context, config: AiConfig, token: String): List<String> = withContext(Dispatchers.IO) {
        val auth = if (config.provider == AiProvider.GEMINI) token.trim().ifEmpty { key(read(context)) } else ""
        config.models(exchange(config, auth, null)).ifEmpty { throw Problem(tr("Keine passenden Modelle gefunden.")) }
    }

    suspend fun nanoStatus(download: Boolean): Int = withContext(Dispatchers.IO) {
        val client = Generation.getClient()
        try {
            val status = client.checkStatus()
            if (download && status == FeatureStatus.DOWNLOADABLE) {
                client.download().collect {
                    if (it is DownloadStatus.DownloadFailed) throw Problem(tr("Modelldownload fehlgeschlagen."))
                }
                client.checkStatus()
            } else status
        } finally { client.close() }
    }

    suspend fun analyze(context: Context, selected: AiConfig, analysis: AiAnalysis): String = withContext(Dispatchers.IO) {
        val saved = read(context)
        if (saved.config != selected || selected.provider == AiProvider.OFF) throw Problem(tr("KI-Einstellungen prüfen."))
        val prompt = analysis.prompt(I18n.english)
        val output = if (selected.provider == AiProvider.NANO) {
            val client = Generation.getClient()
            try {
                if (client.checkStatus() != FeatureStatus.AVAILABLE) throw Problem(tr("Gemini Nano ist nicht bereit. Verfügbarkeit in den KI-Einstellungen prüfen."))
                val answer = client.generateContent(prompt).candidates.firstOrNull()
                AiConfig.displayable(answer?.takeIf { it.finishReason == null || it.finishReason == Candidate.FinishReason.STOP }?.text)
            } finally { client.close() }
        } else {
            val auth = if (selected.provider == AiProvider.GEMINI) key(saved) else ""
            selected.answer(exchange(selected, auth, selected.body(prompt, analysis.extractive)))
                ?.takeUnless { auth.isNotEmpty() && it.contains(auth) }
        }
        if (output == null) throw Problem(tr("Keine vollständige KI-Antwort erhalten."))
        analysis.checkedAnswer(output) ?: throw Problem(tr("Antwort verworfen. Belege oder Zahlen passen nicht zu den Eingabedaten."))
    }

    /** No redirects, retries, model fallback, logging or raw error bodies. */
    private suspend fun exchange(config: AiConfig, token: String, body: String?): String =
        suspendCancellableCoroutine { continuation ->
            val connection = URL(config.url(list = body == null)).openConnection() as HttpURLConnection
            continuation.invokeOnCancellation { connection.disconnect() }
            val result = runCatching {
                if (!continuation.isActive) throw CancellationException()
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 75_000
                connection.setRequestProperty("Accept", "application/json")
                if (config.provider == AiProvider.GEMINI) connection.setRequestProperty("x-goog-api-key", token)
                if (body != null) {
                    val bytes = body.toByteArray()
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(bytes) }
                }
                when (connection.responseCode) {
                    in 200..299 -> Unit
                    400, 404 -> throw Problem(tr("Modell, Adresse und Anfrage prüfen."))
                    401, 403 -> throw Problem(tr("Zugriff verweigert. Schlüssel oder Server prüfen."))
                    429 -> throw Problem(tr("KI-Limit erreicht. Später erneut versuchen."))
                    else -> throw Problem(tr("KI-Dienst nicht verfügbar."))
                }
                connection.inputStream.bufferedReader().use { reader ->
                    val buffer = CharArray(4096)
                    buildString {
                        while (continuation.isActive) {
                            val size = reader.read(buffer)
                            if (size == -1) break
                            require(length + size <= 512_000)
                            append(buffer, 0, size)
                        }
                    }
                }
            }
            connection.disconnect()
            continuation.resumeWith(result)
        }
}
