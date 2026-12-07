package com.terminalwidget.core

/**
 * Yahoo quotes some markets in minor units (London in pence, Johannesburg in cents,
 * Tel Aviv in agorot). Same rule as Normalize-CurrencyAndPrice in the desktop core:
 * case-sensitive on purpose ("GBp" is pence, "GBP" is pounds).
 */
object Currency {
    /** Returns (factor, ISO currency) for a raw Yahoo currency code. */
    fun normalize(raw: String?): Pair<Double, String> = when (raw) {
        "GBp", "GBX" -> 0.01 to "GBP"
        "ZAc" -> 0.01 to "ZAR"
        "ILA" -> 0.01 to "ILS"
        null, "" -> 1.0 to "USD"
        else -> 1.0 to raw.uppercase()
    }

    fun symbol(code: String): String = when (code.uppercase()) {
        "EUR" -> "€"
        "USD" -> "$"
        "GBP" -> "£"
        "CHF" -> "CHF"
        "JPY" -> "¥"
        else -> code.uppercase()
    }

    val BASE_CHOICES = listOf("EUR", "USD", "CHF", "GBP")
}

/**
 * Exchange rates as "units of X per 1 EUR" (what Yahoo's EURX=X returns).
 * EUR itself is always 1.
 */
class FxRates(rates: Map<String, Double> = emptyMap()) {
    private val fromEur: Map<String, Double> = rates.filterValues { it > 0 } + ("EUR" to 1.0)

    val known: Set<String> get() = fromEur.keys

    fun rate(code: String): Double? = fromEur[code.uppercase()]

    /** Converts [amount] from [from] to [to]; null when a rate is missing. */
    fun convert(amount: Double, from: String, to: String): Double? {
        val f = from.uppercase()
        val t = to.uppercase()
        if (f == t) return amount
        val rf = fromEur[f] ?: return null
        val rt = fromEur[t] ?: return null
        return amount / rf * rt
    }

    fun withRate(code: String, perEur: Double): FxRates = FxRates(fromEur + (code.uppercase() to perEur))

    fun asMap(): Map<String, Double> = fromEur

    companion object {
        /** Yahoo symbol for the rate of [code] per 1 EUR, e.g. EURUSD=X. */
        fun yahooSymbol(code: String): String = "EUR${code.uppercase()}=X"
    }
}
