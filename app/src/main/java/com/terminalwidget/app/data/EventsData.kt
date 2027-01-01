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

    private fun ensureCookies() {
        if (CookieHandler.getDefault() == null) CookieHandler.setDefault(CookieManager(null) { uri, cookie ->
            uri.host?.endsWith(".yahoo.com") == true && CookiePolicy.ACCEPT_ORIGINAL_SERVER.shouldAccept(uri, cookie)
        })
    }

    /** GET that keeps cookies and returns (code, body); never throws. */
    private suspend fun raw(url: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = URL(url)
            if (RateLimits.blocked(endpoint.host)) return@withContext 429 to ""
            val con = endpoint.openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 10_000; con.readTimeout = 15_000
                con.instanceFollowRedirects = true
                con.setRequestProperty("User-Agent", Yahoo.USER_AGENT)
                val code = con.responseCode
                RateLimits.record(endpoint.host, code, con.getHeaderField("Retry-After"))
                val body = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                code to body
            } finally { con.disconnect() }
        }.getOrDefault(0 to "")
    }

    internal suspend fun crumb(): String {
        if (crumb.isNotEmpty()) return crumb
        ensureCookies()
        raw("https://fc.yahoo.com")
        for (host in listOf("query1", "query2")) {
            val (code, body) = raw("https://$host.finance.yahoo.com/v1/test/getcrumb")
            if (code == 200 && Events.isCrumb(body)) { crumb = body.trim(); break }
        }
        return crumb
    }

    /** Symbols that can have earnings or dividends (no indices, currencies, futures or crypto). */
    fun relevant(symbols: Collection<String>): List<String> = symbols.map { it.uppercase() }.distinct()
        .filterNot { it.startsWith("^") || it.contains('=') || it.endsWith("-USD") || it.endsWith("-EUR") }

    /**
     * Refreshes stale entries (older than 20 h) of [symbols] and stores them. After a failed round
     * (no crumb, rate limit, no connection) Yahoo is asked again after 6 hours at the earliest.
     * Returns true when something changed.
     */
    suspend fun refresh(store: Store, symbols: Collection<String>, force: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val old = store.events
        val stale = relevant(symbols).filter { force || Events.isStale(old[it], now) }
        if (stale.isEmpty()) return false
        // store.eventsTry = time of the last failed round (0 after a good one)
        if (!force && !Events.mayFetch(store.eventsTry, now)) return false
        var c = crumb()
        if (c.isEmpty()) { store.eventsTry = now; return false }
        val today = java.time.LocalDate.now().toString()
        val got = HashMap<String, TickerEvents>()
        var failed = false
        var renewed = false
        val queue = ArrayDeque(stale.take(60))
        while (queue.isNotEmpty()) {
            val s = queue.first()
            val (code, body) = raw(Events.summaryUrl(s, c))
            when (Events.reply(code)) {
                Events.Reply.OK -> Events.parseSummary(body, today, now)?.let { got[s] = it }
                Events.Reply.NO_DATA -> got[s] = (old[s] ?: TickerEvents()).copy(fetchedAt = now)
                Events.Reply.BAD_CRUMB -> {
                    // the cookie expired: one new crumb per round, then give up
                    crumb = ""
                    if (!renewed) { renewed = true; c = crumb(); if (c.isNotEmpty()) continue }
                    failed = true
                }
                Events.Reply.STOP -> failed = true
                Events.Reply.SKIP -> Unit
            }
            if (failed) break
            queue.removeFirst()
        }
        store.eventsTry = if (failed) now else 0L
        if (got.isEmpty()) return false
        store.events = old + got
        return true
    }
}
