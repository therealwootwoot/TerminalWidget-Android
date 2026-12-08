package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.Alert
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartType
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec

/** Persists the app state in SharedPreferences (JSON via :core StateCodec). */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("terminalwidget", Context.MODE_PRIVATE)

    /** First-run introduction done; users who already have data never see it. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false) || prefs.contains(K_WATCHLIST) || prefs.contains(K_POSITIONS)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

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

    var transactions: List<com.terminalwidget.core.Transaction>
        get() = StateCodec.decodeTransactions(prefs.getString("transactions", null)) ?: emptyList()
        set(v) = prefs.edit().putString("transactions", StateCodec.encodeTransactions(v)).apply()

    var timeframe: Timeframe
        get() = runCatching { Timeframe.valueOf(prefs.getString("tf", "D1")!!) }.getOrDefault(Timeframe.D1)
        set(v) = prefs.edit().putString("tf", v.name).apply()

    /** Chart options, defaults as on the desktop (line, volume, RSI, SMA, VWAP, extended hours). */
    var chartOptions: ChartOptions
        get() = ChartOptions(
            type = runCatching { ChartType.valueOf(prefs.getString("c_type", "LINE")!!) }.getOrDefault(ChartType.LINE),
            showVolume = prefs.getBoolean("c_vol", true),
            showRsi = prefs.getBoolean("c_rsi", true),
            showSma = prefs.getBoolean("c_sma", true),
            showVwap = prefs.getBoolean("c_vwap", true),
            showBollinger = prefs.getBoolean("c_bb", false),
            showExtended = prefs.getBoolean("c_ext", true),
            showPrevClose = prefs.getBoolean("c_prev", true),
        )
        set(v) = prefs.edit().putString("c_type", v.type.name).putBoolean("c_vol", v.showVolume).putBoolean("c_rsi", v.showRsi)
            .putBoolean("c_sma", v.showSma).putBoolean("c_vwap", v.showVwap).putBoolean("c_bb", v.showBollinger)
            .putBoolean("c_ext", v.showExtended).putBoolean("c_prev", v.showPrevClose).apply()

    var lastUpdate: Long
        get() = prefs.getLong(K_UPDATED, 0L)
        set(v) = prefs.edit().putLong(K_UPDATED, v).apply()

    var cash: com.terminalwidget.core.CashAccount
        get() = StateCodec.decodeCash(prefs.getString("cash", null), baseCurrency) ?: com.terminalwidget.core.CashAccount(currency = baseCurrency)
        set(v) = prefs.edit().putString("cash", StateCodec.encodeCash(v)).apply()

    var ibkrQuery: String
        get() = prefs.getString("ibkr_query", "") ?: ""
        set(v) = prefs.edit().putString("ibkr_query", v).apply()

    /** Flex token, encrypted with a Keystore key; "" when not remembered. */
    var ibkrToken: String
        get() = Secret.unprotect(prefs.getString("ibkr_token", null))
        set(v) = prefs.edit().putString("ibkr_token", if (v.isBlank()) "" else Secret.protect(v.trim())).apply()

    /** Chosen Yahoo symbols per IBKR instrument ("MSFT@NASDAQ" -> "MSFT"). */
    var ibkrSymbols: Map<String, String>
        get() = runCatching {
            (kotlinx.serialization.json.Json.parseToJsonElement(prefs.getString("ibkr_symbols", "{}")!!) as kotlinx.serialization.json.JsonObject)
                .mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrDefault(emptyMap())
        set(v) = prefs.edit().putString("ibkr_symbols", kotlinx.serialization.json.JsonObject(v.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }).toString()).apply()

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
