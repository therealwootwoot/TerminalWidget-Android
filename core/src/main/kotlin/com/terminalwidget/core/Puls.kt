package com.terminalwidget.core

import kotlin.math.abs

/** How the mascot "Puls" feels. It only shows what the numbers already say and never gives advice. */
enum class PulsMood(val label: String) {
    DANCE(tr("Puls tanzt")), HAPPY(tr("Puls freut sich")), DOZE(tr("Puls döst")),
    NERVOUS(tr("Puls ist nervös")), SHIVER(tr("Puls zittert"));

    companion object {
        /** From this change of the day (in percent) on it is more than a quiet day. */
        private const val CALM = 0.15
        private const val STRONG = 1.0

        fun of(dayPct: Double?): PulsMood = when {
            dayPct == null || dayPct.isNaN() || abs(dayPct) < CALM -> DOZE
            dayPct >= STRONG -> DANCE
            dayPct > 0 -> HAPPY
            dayPct > -STRONG -> NERVOUS
            else -> SHIVER
        }

        /** The depot decides; without one it is the average of the watchlist. */
        fun of(depotPct: Double?, watchlist: List<Double?>): PulsMood =
            of(change(depotPct, watchlist))

        fun change(depotPct: Double?, watchlist: List<Double?>): Double? =
            depotPct ?: watchlist.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    }
}
