package com.terminalwidget.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs

/** Number formatting of the app language: 1.234,56 as in the desktop widget, or 1,234.56 in English. */
object Fmt {
    private val symbols = Language.entries.associateWith { DecimalFormatSymbols(it.locale) }

    val decimalSeparator: Char get() = if (I18n.english) '.' else ','
    private val groupSeparator: Char get() = if (I18n.english) ',' else '.'

    private fun pattern(decimals: Int): DecimalFormat =
        DecimalFormat(if (decimals > 0) "#,##0." + "0".repeat(decimals) else "#,##0", symbols.getValue(I18n.language))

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
            a >= 1e12 -> number(a / 1e12, 1) + tr(" Bio")
            a >= 1e9 -> number(a / 1e9, 1) + tr(" Mrd")
            a >= 1e6 -> number(a / 1e6, 1) + tr(" Mio")
            a >= 1e4 -> number(a / 1e3, 1) + tr(" Tsd")
            else -> number(a, 0)
        }
    }

    /** A number for an input field: no grouping, no trailing zeros, at least [minDecimals] decimals. */
    fun editable(value: Double, decimals: Int = 2, minDecimals: Int = decimals): String {
        val s = number(value, decimals).replace(groupSeparator.toString(), "")
        val at = s.indexOf(decimalSeparator)
        if (at < 0) return s
        var end = s.length
        while (end - 1 - at > minDecimals && s[end - 1] == '0') end--
        return if (end - 1 == at) s.substring(0, at) else s.substring(0, end)
    }

    /** What a person typed. In English "1,234" is a thousand, in German "1,234" is one and a bit. */
    fun input(text: String): Double? {
        if (!I18n.english) return parseDecimal(text)
        val s = text.trim()
        val grouped = Regex("[-+]?\\d{1,3}(,\\d{3})+(\\.\\d*)?").matches(s)
        return parseDecimal(if (grouped) s.replace(",", "") else s)
    }

    /** Reads a text made by [number], [pct] or [money] back, e.g. to see which way an animated value moved. */
    fun formatted(text: String): Double? = text
        .filter { it.isDigit() || it == decimalSeparator || it == '-' || it == '−' }
        .replace('−', '-').replace(decimalSeparator, '.').toDoubleOrNull()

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
