package com.terminalwidget.app.widget

import com.terminalwidget.core.tr
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.layout.Box
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.ui.Markets
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home screen ticker: the first watchlist values with price and day change. */
open class TickerWidget internal constructor(private val kind: WidgetKind = WidgetKind.TICKER) : GlanceAppWidget() {
    private val market get() = kind == WidgetKind.MARKET
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val opts = WidgetOptions.read(context, id, kind)
        val store = Store(context)
        val listId = store.widgetWatchlist
        val universe = opts.symbols.ifEmpty {
            when (kind) {
                WidgetKind.MARKET -> WidgetOptions.marketDefaults
                WidgetKind.FAVORITES -> WidgetOptions.parse(context.getSharedPreferences("tw_ui", 0).getString("favorites", null).orEmpty())
                else -> store.watchlistOf(listId)
            }
        }
        val quotes = store.quotes
        val movers = kind == WidgetKind.MOVERS
        val symbols = if (movers) {
            val direction = when (opts.metric) { 1 -> 1; 2 -> -1; else -> 0 }
            com.terminalwidget.core.TerminalInsights.movers(universe.mapNotNull(quotes::get), System.currentTimeMillis() / 1000, direction)
                .take(opts.limit).map { it.symbol }
        } else universe.take(opts.limit)
        val title = when (kind) {
            WidgetKind.MOVERS -> if (opts.metric == 0) kind.title else kind.metrics[opts.metric]
            WidgetKind.TICKER -> if (opts.symbols.isNotEmpty()) "Ticker" else store.watchlists.firstOrNull { it.id == listId }?.name ?: "Watchlist"
            else -> kind.title
        }
        val many = kind == WidgetKind.TICKER && opts.symbols.isEmpty() && store.watchlists.size > 1
        val updated = symbols.mapNotNull { quotes[it]?.time?.takeIf { t -> t > 0 } }.minOrNull()?.times(1000L) ?: 0L
        provideContent { Content(if (movers) opts.copy(metric = 0) else opts, title, many, symbols, quotes, updated) }
    }

    @Composable
    private fun Content(opts: WidgetOptions, title: String, many: Boolean, symbols: List<String>, quotes: Map<String, Quote>, updated: Long) {
        val size = androidx.glance.LocalSize.current
        val available = size.height.value - opts.inset * 2 - 24f
        val rowHeight = if (opts.compact || market && available < symbols.size * 30) 22 else 30
        val rows = (available / rowHeight).toInt().coerceIn(1, MAX_ROWS)
        val wide = size.width.value >= 226f
        Column(
            modifier = GlanceModifier.fillMaxSize().background(opts.background).cornerRadius(18.dp).padding(opts.inset.dp)
                .clickable(actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to if (market) "market" else "watchlist"))),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // with several watchlists, tapping the title shows the next one
                Text(
                    title + (if (opts.metric == 0) "" else " · ${opts.metricLabel}") + if (many) "  ›" else "", maxLines = 1,
                    style = TextStyle(color = ColorProvider(TEXT), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    modifier = if (many) GlanceModifier.clickable(actionRunCallback<NextListAction>()) else GlanceModifier,
                )
                Spacer(GlanceModifier.defaultWeight())
                val t = if (updated > 0) java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern(if (System.currentTimeMillis() - updated > 86400000L) "dd.MM." else "HH:mm"), com.terminalwidget.core.I18n.locale).format(Date(updated)) else "–"
                Text(
                    "$t  ↻",
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
                    modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>()),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            if (symbols.isEmpty()) {
                Text(when (kind) {
                    WidgetKind.MOVERS -> tr("Keine passenden Kurse")
                    WidgetKind.FAVORITES -> tr("Favoriten in der Watchlist markieren")
                    else -> tr("Watchlist ist leer")
                }, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
            symbols.take(rows).forEach { s -> QuoteRow(opts, s, quotes[s], wide, rowHeight) }
        }
    }

    @Composable
    private fun QuoteRow(opts: WidgetOptions, symbol: String, q: Quote?, wide: Boolean, rowHeight: Int) {
        val pct = opts.value(q)
        val col = when {
            pct == null || pct == 0.0 -> MUTED
            pct > 0 -> UP
            else -> DOWN
        }
        // a tap on a row opens that symbol's chart in the app
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "chart:$symbol"))
        Row(modifier = GlanceModifier.fillMaxWidth().height(rowHeight.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
            Text(if (market) Markets.names[symbol] ?: symbol else symbol, modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(TEXT), fontSize = if (wide) 14.sp else 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            val showPrice = wide || pct == null || market && symbol.endsWith("=X")
            if (showPrice) {
                val price = q?.let { if (symbol.endsWith("=X")) Fmt.number(it.price, 4) else Fmt.price(it.price) }
                Text(if (q?.reference == true) "Ref. $price" else price ?: "–",
                    style = TextStyle(color = ColorProvider(TEXT), fontSize = if (wide) 14.sp else 12.sp), maxLines = 1)
                Spacer(GlanceModifier.width(8.dp))
            }
            if (wide || !showPrice) Box(
                modifier = GlanceModifier.width(70.dp).background(col.copy(alpha = 0.16f)).cornerRadius(8.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(pct?.let { (if (it >= 0) "+" else "−") + Fmt.number(kotlin.math.abs(it), 2) + " %" } ?: "–",
                    style = TextStyle(color = ColorProvider(col), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            }
        }
    }

    companion object {
        const val MAX_ROWS = 8

        suspend fun updateAll(context: Context) {
            runCatching { TickerWidget().updateAll(context) }
            runCatching { FavoritesWidget().updateAll(context) }
            runCatching { MoversWidget().updateAll(context) }
            runCatching { MarketWidget().updateAll(context) }
            runCatching { DepotWidget().updateAll(context) }
            runCatching { AlertsWidget().updateAll(context) }
            runCatching { ReportWidget().updateAll(context) }
            runCatching { MiniChartWidget().updateAll(context) }
        }
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RefreshWorker.request(context)
    }
}

class TickerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TickerWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}

class NextListAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val store = Store(context)
        val lists = store.watchlists
        val i = lists.indexOfFirst { it.id == store.widgetWatchlist }
        store.widgetWatchlist = lists[(i + 1).mod(lists.size)].id
        TickerWidget.updateAll(context)
    }
}

class MarketWidget : TickerWidget(WidgetKind.MARKET)
class MoversWidget : TickerWidget(WidgetKind.MOVERS)
class FavoritesWidget : TickerWidget(WidgetKind.FAVORITES)

class MoversWidgetReceiver : MarketWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoversWidget()
}

class FavoritesWidgetReceiver : MarketWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FavoritesWidget()
}

open class MarketWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MarketWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
        RefreshWorker.request(context)
    }
}
