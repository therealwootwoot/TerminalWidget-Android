package com.terminalwidget.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** German number formatting, as in the desktop widget (1.234,56). */
object Fmt {
    private val symbols = DecimalFormatSymbols(Locale.GERMANY)

    private fun pattern(decimals: Int): DecimalFormat =
        DecimalFormat(if (decimals > 0) "#,##0." + "0".repeat(decimals) else "#,##0", symbols)

    /** Decimals that fit the size of a price (penny stocks and crypto need more). */
    fun priceDecimals(value: Double): Int = when {
        abs(value) >= 1000 -> 2
        abs(value) >= 1 -> 2
        abs(value) >= 0.01 -> 4
        value == 0.0 -> 2
        else -> 6
    }

    fun number(value: Double, decimals: Int = 2): String = pattern(decimals).format(value)

    fun price(value: Double): String = number(value, priceDecimals(value))

    fun money(value: Double, currency: String, decimals: Int = 2): String =
        number(value, decimals) + " " + Currency.symbol(currency)

    fun signedMoney(value: Double, currency: String): String =
        (if (value > 0) "+" else if (value < 0) "−" else "") + money(abs(value), currency)

    fun pct(value: Double, decimals: Int = 2): String =
        (if (value > 0) "+" else if (value < 0) "−" else "") + number(abs(value), decimals) + " %"

    /** 1,2 Tsd / 3,4 Mio / 5,6 Mrd for volumes and large values. */
    fun compact(value: Double): String {
        val a = abs(value)
        val sign = if (value < 0) "−" else ""
        return sign + when {
            a >= 1e12 -> number(a / 1e12, 1) + " Bio"
            a >= 1e9 -> number(a / 1e9, 1) + " Mrd"
            a >= 1e6 -> number(a / 1e6, 1) + " Mio"
            a >= 1e4 -> number(a / 1e3, 1) + " Tsd"
            else -> number(a, 0)
        }
    }

    /** Accepts "1.234,5", "1234.5" and "1234,5". Null when it is not a number. */
    fun parseDecimal(input: String): Double? {
        var s = input.trim().replace(" ", "").replace("'", "")
        if (s.isEmpty()) return null
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            lastComma >= 0 -> s.replace(',', '.')
            else -> s
        }
        return s.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
