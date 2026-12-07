package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.Alert
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec

/** Persists the app state in SharedPreferences (JSON via :core StateCodec). */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("terminalwidget", Context.MODE_PRIVATE)

    var watchlist: List<String>
        get() = StateCodec.decodeWatchlist(prefs.getString(K_WATCHLIST, null)) ?: DEFAULT_WATCHLIST
        set(v) = prefs.edit().putString(K_WATCHLIST, StateCodec.encodeWatchlist(v)).apply()

    var positions: List<Position>
        get() = StateCodec.decodePositions(prefs.getString(K_POSITIONS, null)) ?: emptyList()
        set(v) = prefs.edit().putString(K_POSITIONS, StateCodec.encodePositions(v)).apply()

    var quotes: Map<String, Quote>
        get() = StateCodec.decodeQuotes(prefs.getString(K_QUOTES, null)).associateBy { it.symbol }
        set(v) = prefs.edit().putString(K_QUOTES, StateCodec.encodeQuotes(v.values)).apply()

    var fx: FxRates
        get() = StateCodec.decodeFx(prefs.getString(K_FX, null))
        set(v) = prefs.edit().putString(K_FX, StateCodec.encodeFx(v)).apply()

    var baseCurrency: String
        get() = prefs.getString(K_BASE, null) ?: "EUR"
        set(v) = prefs.edit().putString(K_BASE, v).apply()

    var alerts: List<Alert>
        get() = StateCodec.decodeAlerts(prefs.getString(K_ALERTS, null)) ?: emptyList()
        set(v) = prefs.edit().putString(K_ALERTS, StateCodec.encodeAlerts(v)).apply()

    /** Alert history, newest last, at most [LOG_MAX] entries. */
    var alertLog: List<StateCodec.LogEntry>
        get() = StateCodec.decodeLog(prefs.getString(K_LOG, null))
        set(v) = prefs.edit().putString(K_LOG, StateCodec.encodeLog(v.takeLast(LOG_MAX))).apply()

    var lastUpdate: Long
        get() = prefs.getLong(K_UPDATED, 0L)
        set(v) = prefs.edit().putLong(K_UPDATED, v).apply()

    companion object {
        // same start list as the desktop widget
        val DEFAULT_WATCHLIST = listOf("NVDA", "ABBN.SW", "MSFT", "AAPL", "AMD", "AMZN")
        private const val K_WATCHLIST = "watchlist"
        private const val K_POSITIONS = "positions"
        private const val K_QUOTES = "quotes"
        private const val K_FX = "fx"
        private const val K_BASE = "base"
        private const val K_UPDATED = "updated"
        private const val K_ALERTS = "alerts"
        private const val K_LOG = "alert_log"
        const val LOG_MAX = 300
    }
}
