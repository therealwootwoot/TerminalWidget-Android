package com.terminalwidget.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Trading hours of one exchange from Yahoo's meta.currentTradingPeriod
 * (Get-TradingPeriodInfo / Get-BarSession / Get-MarketState in core\01-Market.ps1).
 * Times are epoch seconds.
 */
data class TradingPeriod(
    val regStart: Long,
    val regEnd: Long,
    val preStart: Long,
    val postEnd: Long,
    val gmtOffset: Int,
    val is247: Boolean,
    val tzName: String = "",
) {
    val hasPre: Boolean get() = preStart < regStart
    val hasPost: Boolean get() = postEnd > regEnd

    private val zone: ZoneId by lazy {
        runCatching { ZoneId.of(tzName) }.getOrElse { ZoneOffset.ofTotalSeconds(gmtOffset) }
    }

    fun offsetAt(tsSec: Long): Int = zone.rules.getOffset(Instant.ofEpochSecond(tsSec)).totalSeconds

    private fun tod(tsSec: Long): Long = Math.floorMod(tsSec + offsetAt(tsSec), 86_400L)

    /** "R" regular, "PRE" / "POST" extended hours. */
    fun session(tsSec: Long): String {
        if (is247 || !(hasPre || hasPost)) return "R"
        val s = tod(regStart)
        val e = tod(regEnd)
        if (s >= e) return "R"
        val t = tod(tsSec)
        return when {
            t < s -> "PRE"
            t >= e -> "POST"
            else -> "R"
        }
    }

    /** Exchange-local day number. */
    fun day(tsSec: Long): Long = Math.floorDiv(tsSec + offsetAt(tsSec), 86_400L)

    /** REGULAR / PRE / POST / CLOSED / OPEN24 (holiday calendars are not ported). */
    fun state(nowSec: Long): MarketState = when {
        is247 -> MarketState.OPEN24
        nowSec in regStart until regEnd -> MarketState.REGULAR
        hasPre && nowSec in preStart until regStart -> MarketState.PRE
        hasPost && nowSec in regEnd until postEnd -> MarketState.POST
        else -> MarketState.CLOSED
    }
}

enum class MarketState(val short: String) { REGULAR(tr("Offen")), PRE("Pre"), POST("Post"), CLOSED(tr("Zu")), OPEN24("24/7") }
