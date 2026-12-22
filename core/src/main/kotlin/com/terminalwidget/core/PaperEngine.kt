package com.terminalwidget.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Pure rules of the shared paper engine, ported from the desktop's core/45-Paper.ps1 and held to
 * engine-contract-v1.json, which the desktop functions themselves produce. No state, clock, network
 * or broker. The phone never creates or sends orders; the desktop stays the only writer.
 */
object PaperEngine {
    const val CONTRACT = 1
    val SIDES = setOf("BUY", "SELL", "SHORT", "COVER")

    data class Position(val symbol: String, val shares: Double, val avg: Double)
    data class Book(
        val start: Double, val cash: Double, val positions: List<Position>,
        val fees: Double = 0.0, val financing: Double = 0.0,
    )
    data class Balance(
        val equity: Double, val gross: Double, val net: Double, val collateral: Double, val available: Double,
        val marginViolation: Boolean, val missing: List<String>, val realized: Double, val unrealized: Double, val netPnl: Double,
    )

    /** Values a book (Get-PaperBalance). A position without a price counts at its average and is listed in missing. */
    fun balance(book: Book, prices: Map<String, Double>, marginPct: Double = 50.0): Balance {
        var net = 0.0
        var gross = 0.0
        var open = 0.0
        var borrowed = 0.0
        val missing = ArrayList<String>()
        for (p in book.positions) {
            val price = prices[p.symbol]?.takeIf { it.isFinite() && it > 0 } ?: p.avg.also { missing += p.symbol }
            val value = price * p.shares
            net += value
            gross += abs(value)
            open += (price - p.avg) * p.shares
            if (value < 0) borrowed -= value
        }
        val equity = book.cash + net
        val profit = equity - book.start
        val collateral = borrowed * (1 + marginPct / 100)
        return Balance(equity, gross, net, collateral, book.cash - collateral, book.cash < collateral, missing,
            profit - open, open, profit)
    }

    /** Null when the price may be used, else the desktop's reason (Get-PaperQuoteError). Times in the same unit. */
    fun quoteError(price: Double, asOf: Long, now: Long, maxAge: Long, tradable: Boolean = true): String? = when {
        !tradable -> tr("Markt nicht handelbar")
        !price.isFinite() || price <= 0 -> tr("Kein gültiger Kurs")
        asOf <= 0 || asOf > now -> tr("Kurszeit fehlt oder liegt in der Zukunft")
        now - asOf > maxAge -> tr("Kurs veraltet")
        else -> null
    }

    data class Execution(val qty: Double, val price: Double)

    /** Simulated fill with slippage and half the spread (Get-PaperExecution), null when it is refused. */
    fun execution(
        side: String, qty: Double, reference: Double, capacity: Double, slipPct: Double,
        spreadPct: Double = 0.0, limit: Double = 0.0, priceDigits: Int = 8, qtyDigits: Int = 4,
    ): Execution? {
        if (side !in SIDES) return null
        if (listOf(qty, reference, capacity, slipPct, spreadPct, limit).any { !it.isFinite() || it < 0 }) return null
        val scale = 10.0.pow(qtyDigits)
        val filled = floor(min(qty, capacity) * scale + 1e-9) / scale
        if (filled <= 0) return null
        val buy = side == "BUY" || side == "COVER"
        val adjust = (slipPct + spreadPct / 2) / 100 * if (buy) 1 else -1
        val digits = 10.0.pow(priceDigits)
        val price = round(reference * (1 + adjust) * digits) / digits
        if (price <= 0 || !price.isFinite()) return null
        if (limit > 0 && (if (buy) price > limit else price < limit)) return null
        return Execution(filled, price)
    }

    /** Get-PaperFee: minimum or percentage commission, fixed part, and a transaction tax on the value. */
    fun fee(value: Double, feeMin: Double, feePct: Double, fixedFee: Double = 0.0, transactionPct: Double = 0.0, multiplier: Double = 1.0): Double {
        require(listOf(value, feeMin, feePct, fixedFee, transactionPct, multiplier).all { it.isFinite() && it >= 0 })
        return multiplier * (max(feeMin, value * feePct / 100) + fixedFee) + value * transactionPct / 100
    }

    // ---- option model ----
    private const val DENSITY = 0.3989422804

    private fun cdf(x: Double): Double {
        val z = abs(x)
        val k = 1 / (1 + 0.2316419 * z)
        val tail = DENSITY * exp(-0.5 * z * z) * k *
            (0.319381530 + k * (-0.356563782 + k * (1.781477937 + k * (-1.821255978 + k * 1.330274429))))
        return if (x < 0) tail else 1 - tail
    }

    /** [vega] per volatility point, [theta] per calendar day, both per share. */
    data class ModelLeg(val price: Double, val delta: Double, val gamma: Double, val vega: Double, val theta: Double)

    /** European option without interest and dividends (Get-ModelLeg). Null for invalid input. */
    fun modelLeg(spot: Double, strike: Double, iv: Double, days: Int, put: Boolean): ModelLeg? {
        if (!(spot > 0 && strike > 0 && iv > 0 && days > 0) || !(spot + strike + iv).isFinite()) return null
        val root = sqrt(days / 365.0)
        val v = iv * root
        val d1 = ln(spot / strike) / v + v / 2
        val density = DENSITY * exp(-0.5 * d1 * d1)
        val flip = if (put) 1 else 0
        val delta = cdf(d1) - flip
        return ModelLeg(spot * delta - strike * (cdf(d1 - v) - flip), delta, density / (spot * v),
            spot * density * root / 100, -spot * density * iv / (730 * root))
    }

    /** Volatility at which the model gives [price], null when no value between 1 % and 500 % does. */
    fun impliedVolatility(price: Double, spot: Double, strike: Double, days: Int, put: Boolean): Double? {
        var low = 0.01
        var high = 5.0
        val min = modelLeg(spot, strike, low, days, put)?.price ?: return null
        val max = modelLeg(spot, strike, high, days, put)?.price ?: return null
        if (!price.isFinite() || price <= min || price >= max) return null
        repeat(60) {
            val mid = (low + high) / 2
            if (modelLeg(spot, strike, mid, days, put)!!.price < price) low = mid else high = mid
        }
        return (low + high) / 2
    }
}
