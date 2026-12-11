package com.terminalwidget.app.data

import com.terminalwidget.core.Events
import com.terminalwidget.core.TickerEvents
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL

/**
 * Earnings and dividend dates from Yahoo quoteSummary (desktop Start-ProfileJob, events only).
 * quoteSummary needs a cookie from fc.yahoo.com and a crumb; both are fetched once per process.
 * Without a crumb nothing is loaded and the calendar falls back to expected ex-dates.
 */
object EventsData {
    @Volatile private var crumb: String = ""
    private const val RETRY_MS = 6 * 3_600_000L

    private fun ensureCookies() {
        if (CookieHandler.getDefault() == null) CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
    }

    /** GET that keeps cookies and returns (code, body); never throws. */
    private suspend fun raw(url: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        runCatching {
            val con = URL(url).openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 10_000; con.readTimeout = 15_000
                con.instanceFollowRedirects = true
                con.setRequestProperty("User-Agent", Yahoo.USER_AGENT)
                val code = con.responseCode
                val body = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                code to body
            } finally { con.disconnect() }
        }.getOrDefault(0 to "")
    }

    private suspend fun crumb(): String {
        if (crumb.isNotEmpty()) return crumb
        ensureCookies()
        raw("https://fc.yahoo.com")
        val (code, body) = raw("https://query1.finance.yahoo.com/v1/test/getcrumb")
        if (code == 200 && Events.isCrumb(body)) crumb = body.trim()
        return crumb
    }

    /** Symbols that can have earnings or dividends (no indices, currencies, futures or crypto). */
    fun relevant(symbols: Collection<String>): List<String> = symbols.map { it.uppercase() }.distinct()
        .filterNot { it.startsWith("^") || it.contains('=') || it.endsWith("-USD") || it.endsWith("-EUR") }

    /**
     * Refreshes stale entries (older than 20 h) of [symbols] and stores them. A failed crumb is
     * retried after 6 hours at the earliest. Returns true when something changed.
     */
    suspend fun refresh(store: Store, symbols: Collection<String>, force: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val old = store.events
        val stale = relevant(symbols).filter { force || Events.isStale(old[it], now) }
        if (stale.isEmpty()) return false
        if (!force && now - store.eventsTry < RETRY_MS && crumb.isEmpty()) return false
        store.eventsTry = now
        val c = crumb()
        if (c.isEmpty()) return false
        val today = java.time.LocalDate.now().toString()
        val got = HashMap<String, TickerEvents>()
        for (s in stale.take(60)) {
            val (code, body) = raw(Events.summaryUrl(s, c))
            if (code == 401) { crumb = ""; break }
            if (code == 200) Events.parseSummary(body, today, now)?.let { got[s] = it }
            // a symbol without data is not asked again today
            else if (code == 404) got[s] = (old[s] ?: TickerEvents()).copy(fetchedAt = now)
        }
        if (got.isEmpty()) return false
        store.events = old + got
        return true
    }
}
