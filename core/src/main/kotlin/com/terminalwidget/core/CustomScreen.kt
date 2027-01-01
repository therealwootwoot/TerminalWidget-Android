package com.terminalwidget.core

import kotlinx.serialization.json.*

data class CustomScreen(
    val minChange: Double? = null,
    val maxRsi: Double? = null,
    val minVolume: Double? = null,
    val minPrice: Double? = null,
    val sort: String = "",
    val descending: Boolean = true,
    val maxChange: Double? = null,
    val minRsi: Double? = null,
) {
    fun matches(q: Quote?) = q != null &&
        (minChange == null || q.changePct?.let { it >= minChange } == true) &&
        (maxRsi == null || q.rsi?.let { it <= maxRsi } == true) &&
        (minVolume == null || q.relVol?.let { it >= minVolume } == true) &&
        (minPrice == null || q.price >= minPrice) &&
        (maxChange == null || q.changePct?.let { it <= maxChange } == true) &&
        (minRsi == null || q.rsi?.let { it >= minRsi } == true)

    fun encode() = buildJsonObject {
        minChange?.let { put("change", it) }
        maxRsi?.let { put("rsi", it) }
        minVolume?.let { put("volume", it) }
        minPrice?.let { put("price", it) }
        maxChange?.let { put("maxChange", it) }
        minRsi?.let { put("minRsi", it) }
        put("sort", sort)
        put("desc", descending)
    }.toString()

    companion object {
        fun decode(text: String): CustomScreen? = runCatching {
            val obj = Json.parseToJsonElement(text).jsonObject
            fun n(key: String) = obj[key]?.jsonPrimitive?.double?.also { require(it.isFinite()) }
            CustomScreen(n("change"), n("rsi"), n("volume"), n("price"),
                obj.getValue("sort").jsonPrimitive.content, obj.getValue("desc").jsonPrimitive.boolean, n("maxChange"), n("minRsi"))
        }.getOrNull()
    }
}
