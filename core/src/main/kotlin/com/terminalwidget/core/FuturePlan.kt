package com.terminalwidget.core

import java.util.Random
import kotlin.math.ceil
import kotlin.math.pow

/**
 * What a depot could become with savings or withdrawals (desktop core\25-Planner.ps1): random months of the past, drawn
 * as blocks of 21 trading days, are chained many times. A look at what was possible, not a forecast. With an inflation
 * rate all amounts are in today's purchasing power.
 */
object FuturePlan {
    data class Input(
        val start: Double, val monthly: Double, val years: Int,
        /** from this year on nothing is saved and [withdraw] is taken out every month; 0 = never */
        val withdrawFrom: Int = 0, val withdraw: Double = 0.0, val goal: Double = 0.0,
    )

    data class Result(
        val years: Int, val p10: DoubleArray, val p50: DoubleArray, val p90: DoubleArray,
        /** start plus savings minus withdrawals at the end of each year */
        val paid: DoubleArray,
        /** chance in %; null without a goal */
        val goalChance: Double?,
        /** share of the runs in % in which the money lasted */
        val lasts: Double,
    )

    /** Overlapping blocks of [block] days as one return each; empty with less than half a year. */
    fun blocks(daily: DoubleArray, block: Int = 21): DoubleArray = if (daily.size < block * 6) DoubleArray(0)
        else DoubleArray(daily.size - block + 1) { i -> var p = 1.0; for (k in 0 until block) p *= 1 + daily[i + k]; p - 1 }

    /** Months around an assumed yearly return and fluctuation, both in %. */
    fun assumed(annualReturn: Double, annualVol: Double, count: Int = 6000): DoubleArray = Random(4711).let { r ->
        DoubleArray(count) { (annualReturn / 1200 + annualVol / 100 / Math.sqrt(12.0) * r.nextGaussian()).coerceAtLeast(-0.9) }
    }

    /** [haircut] in points per year is taken off the past, [inflation] in % turns the result into today's money. */
    fun adjust(pool: DoubleArray, haircut: Double, inflation: Double): DoubleArray {
        val f = (1 + inflation / 100).pow(1 / 12.0)
        return DoubleArray(pool.size) { (1 + pool[it] - haircut / 1200) / f - 1 }
    }

    fun problem(pool: DoubleArray, i: Input): String? = when {
        pool.size < 20 -> tr("Zu wenig Kursverlauf für die Rechnung.")
        i.years !in 1..60 -> tr("Dauer: 1 bis 60 Jahre.")
        i.start < 0 || i.monthly < 0 || i.withdraw < 0 || i.goal < 0 -> tr("Beträge dürfen nicht negativ sein.")
        i.start + i.monthly <= 0 -> tr("Bitte einen Startbetrag oder eine Sparrate eingeben.")
        else -> null
    }

    fun run(pool: DoubleArray, i: Input, runs: Int = 1000, seed: Long = 12345): Result? {
        if (problem(pool, i) != null) return null
        val months = i.years * 12
        val out = if (i.withdrawFrom in 1..i.years) (i.withdrawFrom - 1) * 12 else months
        val rnd = Random(seed)
        val at = Array(i.years + 1) { DoubleArray(runs) }
        var broke = 0
        for (r in 0 until runs) {
            var v = i.start; var empty = false
            at[0][r] = v
            for (m in 0 until months) {
                v *= 1 + pool[rnd.nextInt(pool.size)]
                if (m >= out) { v -= i.withdraw; if (v <= 0) { v = 0.0; empty = true } } else v += i.monthly
                if ((m + 1) % 12 == 0) at[(m + 1) / 12][r] = v
            }
            if (empty) broke++
        }
        at.forEach { it.sort() }
        fun q(p: Double) = DoubleArray(i.years + 1) { y ->
            val pos = p * (runs - 1); val lo = pos.toInt(); val hi = minOf(lo + 1, runs - 1)
            at[y][lo] + (at[y][hi] - at[y][lo]) * (pos - lo)
        }
        return Result(i.years, q(0.1), q(0.5), q(0.9),
            DoubleArray(i.years + 1) { y -> i.start + minOf(y * 12, out) * i.monthly - maxOf(0, y * 12 - out) * i.withdraw },
            if (i.goal > 0) at[i.years].count { it >= i.goal } * 100.0 / runs else null, 100 - broke * 100.0 / runs)
    }

    /** The monthly saving that reaches the goal with a chance of [chance] %, 0 when none is needed, null when out of reach. */
    fun neededMonthly(pool: DoubleArray, i: Input, chance: Double = 80.0, runs: Int = 400): Double? {
        if (i.goal <= 0 || problem(pool, i.copy(monthly = 1.0)) != null) return null
        // the same random numbers every time, so a higher rate never gives a lower chance
        fun reached(monthly: Double) = run(pool, i.copy(monthly = maxOf(monthly, 1e-9)), runs)!!.goalChance!! >= chance
        if (reached(0.0)) return 0.0
        var lo = 0.0; var hi = maxOf(10.0, i.goal / (i.years * 12))
        repeat(8) { if (!reached(hi)) { lo = hi; hi *= 2 } }
        if (!reached(hi)) return null
        repeat(12) { val mid = (lo + hi) / 2; if (reached(mid)) hi = mid else lo = mid }
        return ceil(hi)
    }
}
