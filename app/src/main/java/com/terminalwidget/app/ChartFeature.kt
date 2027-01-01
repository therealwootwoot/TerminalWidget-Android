package com.terminalwidget.app

import com.terminalwidget.core.tr
import com.terminalwidget.app.data.ChartCache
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
    private var generation = 0L
    private val cache by lazy { ChartCache(getApplication()) }

    fun setChartOptions(o: ChartOptions) {
        val current = _chart.value
        val reload = Yahoo.chartUrl(current.symbol, current.timeframe, o.showExtended) !=
            Yahoo.chartUrl(current.symbol, current.timeframe, current.options.showExtended)
        store.chartOptions = o
        _chart.update { it.copy(options = o) }
        if (reload && _chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol, reset = true)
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
                load(now, refresh = true)
            }
        }
    }

    fun stopChartLive() { chartLive?.cancel(); chartLive = null }

    fun openChart(symbol: String, tf: Timeframe = _chart.value.timeframe, reset: Boolean = false, reuse: Boolean = false) {
        chartJob?.cancel()
        generation++
        if (store.timeframe != tf) store.timeframe = tf
        val old = _chart.value
        val keep = old.series.takeIf { !reset && old.symbol == symbol && old.timeframe == tf }
        val list = store.compare
        val compare = if (old.timeframe == tf) old.compare.filterKeys { it in list && it != symbol } else emptyMap()
        val next = ChartState(symbol, tf, keep, loading = true, options = old.options, compareList = list, compare = compare)
        _chart.value = next
        chartJob = viewModelScope.launch { load(next, refresh = !reuse) }
    }

    private suspend fun load(request: ChartState, refresh: Boolean) = kotlinx.coroutines.coroutineScope {
        val tf = request.timeframe
        val ticket = generation
        fun matches(c: ChartState) = ticket == generation && c.symbol == request.symbol && c.timeframe == tf &&
            c.compareList == request.compareList
        val comparisons = request.compareList.filter { it != request.symbol }.map { symbol ->
            async { symbol to cache.load(symbol, tf, extended = false, force = false) }
        }
        val main = cache.load(request.symbol, tf, request.options.showExtended, refresh)
        _chart.update { current ->
            if (!matches(current)) current else current.copy(
                series = main?.series ?: current.series, loading = false,
                error = when {
                    main == null -> tr("Chart konnte nicht geladen werden")
                    main.saved -> tr("Gespeicherter Chart · Aktualisierung fehlgeschlagen")
                    else -> null
                })
        }
        if (comparisons.isNotEmpty()) {
            val result = comparisons.awaitAll()
            val valid = result.mapNotNull { (symbol, entry) -> entry?.takeUnless { it.saved }?.let { symbol to it.series } }.toMap()
            _chart.update { current -> if (matches(current)) current.copy(compare = valid) else current }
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
        if (_chart.value.symbol.isNotEmpty()) openChart(_chart.value.symbol, reuse = true)
    }

    /** Chart over the whole screen (landscape, system bars hidden). */
    private val _chartFull = MutableStateFlow(false)
    val chartFull: StateFlow<Boolean> = _chartFull.asStateFlow()
    fun setChartFull(on: Boolean) { _chartFull.value = on }
}
