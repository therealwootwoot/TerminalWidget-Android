package com.terminalwidget.core

import kotlinx.serialization.json.*
import java.net.URI

enum class AiProvider(val label: String) {
    OFF(tr("Aus")), NANO("Gemini Nano"), GEMINI("Gemini API"), OLLAMA("Ollama")
}

/** A remote API key is accepted only by the fixed Google origin. Ollama never receives it. */
data class AiConfig(val provider: AiProvider = AiProvider.OFF, val model: String = "", val origin: String = "") {
    val endpoint: String get() = when (provider) {
        AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
        AiProvider.OLLAMA -> origin.trimEnd('/')
        else -> ""
    }
    val remote get() = provider == AiProvider.GEMINI || provider == AiProvider.OLLAMA

    fun validOrigin(): Boolean {
        if (provider != AiProvider.OLLAMA) return true
        return runCatching {
            val uri = URI(origin)
            uri.host != null && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
                uri.rawPath in listOf("", "/") && (uri.port == -1 || uri.port in 1..65535) &&
                (uri.scheme == "https" || uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port > 0)
        }.getOrDefault(false)
    }

    fun validModel() = when (provider) {
        AiProvider.GEMINI -> Regex("gemini-[a-zA-Z0-9._-]{1,100}").matches(model)
        AiProvider.OLLAMA -> Regex("[a-zA-Z0-9][a-zA-Z0-9_.:/-]{0,150}").matches(model)
        else -> true
    }

    fun url(list: Boolean): String {
        require(remote && validOrigin() && (list || validModel()))
        return endpoint + when (provider) {
            AiProvider.GEMINI -> if (list) "/models?pageSize=100" else "/models/$model:generateContent"
            else -> if (list) "/api/tags" else "/api/chat"
        }
    }

    fun body(prompt: String, extractive: Boolean = false): String = buildJsonObject {
        require(remote && validModel())
        if (provider == AiProvider.GEMINI) {
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") { addJsonObject { put("text", prompt) } }
                }
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.1)
                put("maxOutputTokens", 2048)
                if (extractive) {
                    put("responseMimeType", "application/json")
                    put("responseJsonSchema", highlights)
                }
            }
        } else {
            put("model", model)
            put("stream", false)
            if (extractive) put("format", highlights)
            putJsonArray("messages") { addJsonObject { put("role", "user"); put("content", prompt) } }
            putJsonObject("options") { put("temperature", 0.1); put("num_predict", 1024) }
        }
    }.toString()

    fun models(response: String): List<String> {
        val rows = Json.parseToJsonElement(response).jsonObject["models"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val name = obj.string("name") ?: return@mapNotNull null
            if (provider == AiProvider.GEMINI) {
                val methods = obj["supportedGenerationMethods"] as? JsonArray ?: return@mapNotNull null
                if (JsonPrimitive("generateContent") !in methods) return@mapNotNull null
                name.removePrefix("models/")
            } else name
        }.filter { copy(model = it).validModel() }.distinct()
    }

    /** Do not display blocked, truncated or hidden reasoning parts, raw errors or partial streams. */
    fun answer(response: String): String? {
        val obj = Json.parseToJsonElement(response).jsonObject
        if ("error" in obj) return null
        val text = when (provider) {
            AiProvider.GEMINI -> {
                val candidate = (obj["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
                if (candidate.string("finishReason") != "STOP") return null
                val parts = (candidate["content"] as? JsonObject)?.get("parts") as? JsonArray ?: return null
                parts.filterIsInstance<JsonObject>().filter { it["thought"] == null || it["thought"] == JsonPrimitive(false) }
                    .mapNotNull { it.string("text") }.joinToString("\n")
            }
            AiProvider.OLLAMA -> {
                if (obj["done"] != JsonPrimitive(true) || obj.string("done_reason") !in listOf(null, "stop")) return null
                val message = obj["message"] as? JsonObject ?: return null
                if (message.string("role") != "assistant") return null
                message.string("content")
            }
            else -> null
        }
        return displayable(text)
    }

    companion object {
        private val highlights = Json.parseToJsonElement("""
            {"type":"object","properties":{"highlights":{"type":"array","minItems":1,"maxItems":3,
             "items":{"type":"integer","minimum":1,"maximum":6}}},"required":["highlights"],"additionalProperties":false}
        """.trimIndent())

        private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun displayable(text: String?) = text?.trim()?.takeIf {
            it.length in 1..6000 && !it.contains("<think", true) && !it.contains("</think", true)
        }
    }
}
