package com.terminalwidget.core

import java.time.Instant
import java.time.ZoneId

/** Quiet hours for alert notifications: the hit is still shown, but without sound or vibration. */
object QuietHours {
    /** "22-7" = from 22:00 to 07:00 (may wrap past midnight); "" = off. */
    val PRESETS = listOf("" to tr("Aus"), "22-7" to tr("22–7 Uhr"), "23-6" to tr("23–6 Uhr"), "20-8" to tr("20–8 Uhr"))

    fun parse(spec: String): Pair<Int, Int>? {
        val p = spec.split('-')
        if (p.size != 2) return null
        val a = p[0].trim().toIntOrNull() ?: return null
        val b = p[1].trim().toIntOrNull() ?: return null
        return if (a in 0..23 && b in 0..23 && a != b) a to b else null
    }

    fun isQuiet(spec: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val (from, to) = parse(spec) ?: return false
        val h = Instant.ofEpochMilli(nowMs).atZone(zone).hour
        return if (from < to) h in from until to else h >= from || h < to
    }
}
