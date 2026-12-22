package com.terminalwidget.core

/** How current the shown quotes and charts are. */
object Freshness {
    /** A refresh this old counts as late while the app is open (quotes load every minute). */
    const val LATE_MS = 3 * 60_000L
    /** Older than this the data is stale: shown in the warning colour. */
    const val STALE_MS = 15 * 60_000L

    enum class Level { LIVE, LATE, STALE, NONE }

    fun level(lastUpdateMs: Long, nowMs: Long): Level = when {
        lastUpdateMs <= 0 -> Level.NONE
        nowMs - lastUpdateMs >= STALE_MS -> Level.STALE
        nowMs - lastUpdateMs >= LATE_MS -> Level.LATE
        else -> Level.LIVE
    }

    /** "vor 7 Min", "vor 3 Std", "vor 2 Tagen"; empty while the data is current (under a minute). */
    fun ago(lastUpdateMs: Long, nowMs: Long): String {
        if (lastUpdateMs <= 0) return ""
        val min = (nowMs - lastUpdateMs) / 60_000L
        return when {
            min < 1 -> ""
            min < 60 -> tr("vor {0} Min", min)
            min < 24 * 60 -> tr("vor {0} Std", min / 60)
            else -> (min / (24 * 60)).let { if (it == 1L) tr("vor 1 Tag") else tr("vor {0} Tagen", it) }
        }
    }

    /** "Stand 20:27" or "Stand 20:27 · vor 7 Min" (hour:minute of the last good refresh from [clock]). */
    fun label(lastUpdateMs: Long, nowMs: Long, clock: (Long) -> String): String {
        if (lastUpdateMs <= 0) return ""
        val a = ago(lastUpdateMs, nowMs)
        return tr("Stand ") + clock(lastUpdateMs) + if (level(lastUpdateMs, nowMs) == Level.LIVE || a.isEmpty()) "" else " · $a"
    }

    /** Seconds until a chart of [tf] is reloaded while it is open: intraday every minute, longer ranges every 5 minutes. */
    fun chartReloadSeconds(tf: Timeframe): Int = if (tf.intraday) 60 else 300
}
