package com.terminalwidget.app

import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quotes of the market tab. */
class MarketFeature(vm: AppViewModel) : Feature(vm) {
    /** Market tab: quotes of indices, sectors, FX, commodities and crypto (local display cache). */
    data class MarketData(val loading: Boolean = false, val quotes: Map<String, Quote> = emptyMap(), val loadedAt: Long = 0)
    private val _market = MutableStateFlow(MarketData())
    val market: StateFlow<MarketData> = _market.asStateFlow()
    private var marketJob: Job? = null

    private val marketTimes = mutableMapOf<String, Long>()
    private var loadingOverview = false
    fun loadMarket(force: Boolean = false, overview: Boolean = false, sectors: Boolean = false) {
        val cur = _market.value
        if (cur.loading && (overview || !loadingOverview)) return
        loadingOverview = overview
        val markets = com.terminalwidget.app.ui.Markets
        val now = System.currentTimeMillis()
        val requested = when {
            !overview -> markets.symbols
            sectors -> markets.overview + markets.sectors
            else -> markets.overview
        }
        val symbols = requested.filter {
            force || now - (marketTimes[it] ?: 0L) >= 3 * 60_000
        }
        if (symbols.isEmpty()) return
        marketJob?.cancel()
        _market.update { it.copy(loading = true) }
        marketJob = viewModelScope.launch {
            val got = com.terminalwidget.app.data.MarketGateway.load(getApplication(), symbols, force = force)
            val cache = if (cur.quotes.isEmpty()) withContext(Dispatchers.IO) {
                StateCodec.decodeQuotes(store.prefs.getString("market.cache", null)).associateBy { it.symbol }
            } else cur.quotes
            val quotes = cache + got
            for (symbol in got.keys) marketTimes[symbol] = now
            val time = if (got.size == symbols.size) now else 0L
            withContext(Dispatchers.IO) {
                if (got.isNotEmpty()) store.prefs.edit().putString("market.cache", StateCodec.encodeQuotes(quotes.values)).apply()
            }
            _market.value = MarketData(false, quotes, if (overview) cur.loadedAt else time)
        }
    }
}
