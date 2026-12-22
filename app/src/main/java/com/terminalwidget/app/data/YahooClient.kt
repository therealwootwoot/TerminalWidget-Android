package com.terminalwidget.app.data

import com.terminalwidget.core.ChartSeries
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
        val endpoint = URL(url)
        if (RateLimits.blocked(endpoint.host)) throw HttpException(429)
        val con = endpoint.openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 10_000
            con.readTimeout = 15_000
            con.setRequestProperty("User-Agent", Yahoo.USER_AGENT)
            con.setRequestProperty("Accept", "application/json")
            val code = con.responseCode
            RateLimits.record(endpoint.host, code, con.getHeaderField("Retry-After"))
            if (code !in 200..299) throw HttpException(code)
            con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    suspend fun quote(symbol: String, mirror: Boolean = false, onSeries: ((ChartSeries) -> Unit)? = null): Quote? = withContext(Dispatchers.Default) {
        val url = Yahoo.quoteUrl(symbol)
        val series = Yahoo.parseChart(get(if (mirror) url.replace("query1.", "query2.") else url)) ?: return@withContext null
        if (series.symbol == symbol) onSeries?.invoke(series)
        with(Yahoo) { series.toQuote() }
    }

    suspend fun chart(symbol: String, tf: Timeframe, extended: Boolean = true): ChartSeries? =
        withContext(Dispatchers.Default) { Yahoo.parseChart(get(Yahoo.chartUrl(symbol, tf, extended))) }

    suspend fun search(query: String): List<SearchHit> = Yahoo.parseSearch(get(Yahoo.searchUrl(query)))

}
