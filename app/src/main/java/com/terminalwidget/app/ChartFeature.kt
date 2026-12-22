package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.Charts
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.Yahoo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** The open chart: loading, live updates, comparison and full screen. */
class ChartFeature(vm: AppViewModel) : Feature(vm) {
    internal val _chart = MutableStateFlow(ChartState(timeframe = store.timeframe, options = store.chartOptions, compareList = store.compare))
    val chart: StateFlow<ChartState> = _chart.asStateFlow()
    private var chartJob: Job? = null

    fun setChartOptions(o: ChartOptions) {
        val reload = o.showExtended != _chart.value.options.showExtended
        store.chartOptions = o
        _chart.update { it.copy(options = o) }
        if (reload && _chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol)
    }

    private var chartLive: Job? = null

    /**
     * Keeps the open chart current: intraday charts reload every minute, longer ranges every 5 minutes,
     * without the loading bar and without losing the zoom. Stops with [stopChartLive] or the next [openChart].
     */
    fun startChartLive() {
        chartLive?.cancel()
        chartLive = viewModelScope.launch {
            while (isActive) {
                val c = _chart.value
                delay(com.terminalwidget.core.Freshness.chartReloadSeconds(c.timeframe) * 1000L)
                val now = _chart.value
                if (now.symbol.isEmpty() || now.loading || now.symbol != c.symbol || now.timeframe != c.timeframe) continue
                val r = runCatching { YahooClient.chart(now.symbol, now.timeframe, now.options.showExtended) }.getOrNull() ?: continue
                _chart.update { cur -> if (cur.symbol == now.symbol && cur.timeframe == now.timeframe && !cur.loading && cur.options.showExtended == now.options.showExtended) cur.copy(series = r, error = null) else cur }
            }
        }
    }

    fun stopChartLive() { chartLive?.cancel(); chartLive = null }

    fun openChart(symbol: String, tf: Timeframe = _chart.value.timeframe) {
        chartJob?.cancel()
        store.timeframe = tf
        val keep = if (_chart.value.symbol == symbol && _chart.value.timeframe == tf) _chart.value.series else null
        val opts = _chart.value.options
        val cmpList = store.compare
        val keepCmp = if (_chart.value.timeframe == tf) _chart.value.compare.filterKeys { it in cmpList && it != symbol } else emptyMap()
        _chart.value = ChartState(symbol, tf, keep, loading = true, options = opts, compareList = cmpList, compare = keepCmp)
        chartJob = viewModelScope.launch {
            val main = async { runCatching { YahooClient.chart(symbol, tf, opts.showExtended) } }
            val cmp = cmpList.filter { it != symbol }.map { c -> async { c to runCatching { YahooClient.chart(c, tf, false) }.getOrNull() } }
            val r = main.await()
            val got = cmp.awaitAll().mapNotNull { (c, s) -> s?.let { c to it } }.toMap()
            _chart.update {
                it.copy(
                    series = r.getOrNull() ?: it.series,
                    loading = false,
                    error = if (r.getOrNull() == null) tr("Chart konnte nicht geladen werden") else null,
                    compare = it.compare + got,
                )
            }
        }
    }

    /** Adds or removes a comparison ticker (at most 3); "" removes all. */
    fun toggleCompare(symbol: String) {
        val list = if (symbol.isBlank()) emptyList() else Charts.toggleCompare(store.compare, symbol)
        if (list.size == store.compare.size && symbol.isNotBlank() && Yahoo.cleanSymbol(symbol) !in store.compare) {
            _state.update { it.copy(message = tr("Höchstens 3 Vergleichswerte")) }
            return
        }
        store.compare = list
        _chart.update { it.copy(compareList = list) }
        if (_chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol)
    }

    /** Chart over the whole screen (landscape, system bars hidden). */
    private val _chartFull = MutableStateFlow(false)
    val chartFull: StateFlow<Boolean> = _chartFull.asStateFlow()
    fun setChartFull(on: Boolean) { _chartFull.value = on }
}
