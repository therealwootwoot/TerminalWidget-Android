package com.terminalwidget.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max

/** A contract with the figures the model derives from its price. Missing values stay null. */
data class OptionRow(
    val contract: Contract, val mid: Double?, val iv: Double?, val greeks: PaperEngine.ModelLeg?,
    /** underlying price at expiry where buying one contract at [mid] ends without gain or loss */
    val breakEven: Double?,
)

data class OptionSummary(
    val spot: Double, val days: Int, val atmStrike: Double?, val atmIv: Double?,
    /** price of the call and put at the money, and as a share of the underlying */
    val expectedMove: Double?, val expectedMovePct: Double?,
    val putCallOpenInterest: Double?, val putCallVolume: Double?, val maxPain: Double?,
)

/** Figures for one expiry of a chain. European model without interest and dividends, so approximate for US stocks. */
object OptionAnalytics {
    /** Calendar days until the expiry date; Yahoo dates an expiry at 00:00 UTC. */
    fun daysTo(expiry: Long, now: Instant, zone: ZoneId = ZoneId.of("America/New_York")): Int =
        ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), Instant.ofEpochSecond(expiry).atOffset(ZoneOffset.UTC).toLocalDate()).toInt()

    /** Middle of bid and ask; without both a trade counts only when it is less than a day old. */
    fun mid(c: Contract, now: Instant): Double? {
        val bid = c.bid?.takeIf { it > 0 }
        val ask = c.ask?.takeIf { it > 0 }
        if (bid != null && ask != null) return if (ask >= bid) (bid + ask) / 2 else null
        return c.last?.takeIf { it > 0 && c.time != null && now.epochSecond - c.time in 0..86_400 }
    }

    fun row(c: Contract, spot: Double, now: Instant): OptionRow {
        val put = c.side == "Put"
        val days = daysTo(c.expiry, now)
        val mid = mid(c, now)
        val iv = mid?.let { PaperEngine.impliedVolatility(it, spot, c.strike, days, put) }
        return OptionRow(c, mid, iv, iv?.let { PaperEngine.modelLeg(spot, c.strike, it, days, put) },
            mid?.let { if (put) c.strike - it else c.strike + it }?.takeIf { it > 0 })
    }

    /** Null without a price of the underlying or without contracts. Only contracts of the first expiry count. */
    fun summary(contracts: List<Contract>, spot: Double, now: Instant): OptionSummary? {
        val expiry = contracts.minOfOrNull { it.expiry } ?: return null
        if (!spot.isFinite() || spot <= 0) return null
        val chain = contracts.filter { it.expiry == expiry }
        val calls = chain.filter { it.side == "Call" }.associateBy { it.strike }
        val puts = chain.filter { it.side == "Put" }.associateBy { it.strike }
        // the strike next to the price that has a usable price on both sides, at most 10 % away
        val atm = calls.keys.intersect(puts.keys).filter { abs(it / spot - 1) <= 0.1 }.sortedBy { abs(it - spot) }
            .firstOrNull { mid(calls.getValue(it), now) != null && mid(puts.getValue(it), now) != null }
        val pair = atm?.let { listOf(row(calls.getValue(it), spot, now), row(puts.getValue(it), spot, now)) }
        val move = pair?.sumOf { it.mid!! }
        return OptionSummary(
            spot, daysTo(expiry, now), atm, pair?.mapNotNull { it.iv }?.takeIf { it.size == 2 }?.average(),
            move, move?.let { it / spot * 100 },
            ratio(chain) { it.openInterest }, ratio(chain) { it.volume }, maxPain(chain),
        )
    }

    private fun ratio(chain: List<Contract>, value: (Contract) -> Double?): Double? {
        val calls = chain.filter { it.side == "Call" }.sumOf { value(it) ?: 0.0 }
        return if (calls > 0) chain.filter { it.side == "Put" }.sumOf { value(it) ?: 0.0 } / calls else null
    }

    /** Strike at which the open contracts would be worth least at expiry. */
    private fun maxPain(chain: List<Contract>): Double? {
        val open = chain.filter { (it.openInterest ?: 0.0) > 0 }
        if (open.none { it.side == "Call" } || open.none { it.side == "Put" }) return null
        return chain.map { it.strike }.distinct().sorted().minByOrNull { at ->
            open.sumOf { max(0.0, if (it.side == "Put") it.strike - at else at - it.strike) * it.openInterest!! }
        }
    }
}
