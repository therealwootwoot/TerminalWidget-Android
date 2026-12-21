package com.terminalwidget.app.data

import com.terminalwidget.core.ChartSeries
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Quote
import com.terminalwidget.core.SearchHit
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Plain HTTP access to Yahoo Finance; parsing lives in :core. */
object YahooClient {
    class HttpException(val code: Int) : IOException("HTTP $code")

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 10_000
            con.readTimeout = 15_000
            con.setRequestProperty("User-Agent", Yahoo.USER_AGENT)
            con.setRequestProperty("Accept", "application/json")
            val code = con.responseCode
            if (code !in 200..299) throw HttpException(code)
            con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    suspend fun quote(symbol: String): Quote? = withContext(Dispatchers.Default) {
        Yahoo.parseQuote(get(Yahoo.quoteUrl(symbol)))
    }

    suspend fun chart(symbol: String, tf: Timeframe, extended: Boolean = true): ChartSeries? =
        withContext(Dispatchers.Default) { Yahoo.parseChart(get(Yahoo.chartUrl(symbol, tf, extended))) }

    suspend fun search(query: String): List<SearchHit> = Yahoo.parseSearch(get(Yahoo.searchUrl(query)))

    /** Units of [currency] per 1 EUR, or null. */
    suspend fun fxPerEur(currency: String): Double? =
        Yahoo.parseChart(get(Yahoo.quoteUrl(FxRates.yahooSymbol(currency))))?.price
}
