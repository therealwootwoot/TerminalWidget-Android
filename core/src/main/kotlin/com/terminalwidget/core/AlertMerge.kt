package com.terminalwidget.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Three-way merge of the alert list. Phone and PC both check the same alerts, so both keep writing
 * the hit state and the high of a trailing stop. That alone must not stop the automatic sync.
 * A removed alert, or a rule edited differently on both sides, still needs the user's review.
 */
object AlertMerge {
    /** Written by the alert check, not by the user. */
    private val STATE = setOf("Triggered", "TriggeredAt", "Peak")

    private fun byId(rows: JsonArray): Map<String, JsonObject>? {
        val out = LinkedHashMap<String, JsonObject>()
        for (row in rows) {
            val o = row as? JsonObject ?: return null
            val id = (o["Id"] as? JsonPrimitive)?.contentOrNull ?: return null
            if (out.put(id, o) != null) return null
        }
        return out
    }

    private fun rule(o: JsonObject): Map<String, JsonElement> = o - STATE
    private fun triggered(o: JsonObject) = (o["Triggered"] as? JsonPrimitive)?.booleanOrNull == true
    private fun peak(o: JsonObject) = (o["Peak"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
    private fun hitAt(o: JsonObject) = StateCodec.parseTime((o["TriggeredAt"] as? JsonPrimitive)?.contentOrNull)

    /** The merged list in cloud order with new phone alerts at the end, or null when a review is needed. */
    fun merge(base: JsonArray, local: JsonArray, cloud: JsonArray): JsonArray? {
        val b = byId(base) ?: return null
        val l = byId(local) ?: return null
        val c = byId(cloud) ?: return null
        if (!l.keys.containsAll(b.keys) || !c.keys.containsAll(b.keys)) return null
        return JsonArray((c.keys + l.keys).map { id ->
            val mine = l[id]
            val theirs = c[id]
            when {
                mine == null -> theirs!!
                theirs == null || mine == theirs -> mine
                else -> one(b[id] ?: return null, mine, theirs) ?: return null
            }
        })
    }

    private fun one(base: JsonObject, mine: JsonObject, theirs: JsonObject): JsonObject? {
        if (mine == base) return theirs
        if (theirs == base) return mine
        if (rule(mine) != rule(theirs)) return when (rule(base)) {
            rule(mine) -> theirs // an edited rule brings its own state along
            rule(theirs) -> mine
            else -> null
        }
        // Hit or re-armed on one side only: that side is the newer one.
        if (triggered(mine) != triggered(theirs)) return if (triggered(mine) != triggered(base)) mine else theirs
        val latest = if (hitAt(mine) >= hitAt(theirs)) mine else theirs
        val pm = peak(mine)
        val pt = peak(theirs)
        val pb = peak(base)
        // Below the common high means the trailing stop was started over.
        val high = if (pm < pb || pt < pb) minOf(pm, pt) else maxOf(pm, pt)
        return JsonObject(latest + ("Peak" to JsonPrimitive(high)))
    }
}
