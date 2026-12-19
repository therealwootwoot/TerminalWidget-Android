package com.terminalwidget.app.widget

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
import com.terminalwidget.app.data.Repository
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home screen ticker: the first watchlist values with price and day change. */
class TickerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store(context)
        val listId = store.widgetWatchlist
        val symbols = store.watchlistOf(listId).take(MAX_ROWS)
        val title = store.watchlists.firstOrNull { it.id == listId }?.name ?: "Watchlist"
        val many = store.watchlists.size > 1
        val quotes = store.quotes
        val updated = store.lastUpdate
        provideContent { Content(title, many, symbols, quotes, updated) }
    }

    @Composable
    private fun Content(title: String, many: Boolean, symbols: List<String>, quotes: Map<String, Quote>, updated: Long) {
        val size = androidx.glance.LocalSize.current
        val rows = ((size.height.value - 44f) / 30f).toInt().coerceIn(1, MAX_ROWS)
        val wide = size.width.value >= 200f
        Column(
            modifier = GlanceModifier.fillMaxSize().background(BG).cornerRadius(22.dp).padding(horizontal = 14.dp, vertical = 12.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // with several watchlists, tapping the title shows the next one
                Text(
                    title + if (many) "  ›" else "", maxLines = 1,
                    style = TextStyle(color = ColorProvider(TEXT), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    modifier = if (many) GlanceModifier.clickable(actionRunCallback<NextListAction>()) else GlanceModifier,
                )
                Spacer(GlanceModifier.defaultWeight())
                val t = if (updated > 0) SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(updated)) else "–"
                Text(
                    "$t  ↻",
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
                    modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>()),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            if (symbols.isEmpty()) {
                Text("Watchlist ist leer", style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
            symbols.take(rows).forEach { s -> QuoteRow(s, quotes[s], wide) }
        }
    }

    @Composable
    private fun QuoteRow(symbol: String, q: Quote?, wide: Boolean) {
        val pct = q?.changePct
        val col = when {
            pct == null || pct == 0.0 -> MUTED
            pct > 0 -> UP
            else -> DOWN
        }
        // a tap on a row opens that symbol's chart in the app
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "chart:$symbol"))
        Row(modifier = GlanceModifier.fillMaxWidth().height(30.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, style = TextStyle(color = ColorProvider(TEXT), fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            if (wide) {
                Text(q?.let { Fmt.price(it.price) } ?: "–", style = TextStyle(color = ColorProvider(TEXT), fontSize = 14.sp), maxLines = 1)
                Spacer(GlanceModifier.width(8.dp))
            }
            Box(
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
        // desktop "Dark" theme, "Standard" up/down colours
        private val BG = Color(0xF20F151F)
        private val TEXT = Color(0xFFEEF3F9)
        private val MUTED = Color(0xFF94A3B8)
        private val ACCENT = Color(0xFF38BDF8)
        private val UP = Color(0xFF10B981)
        private val DOWN = Color(0xFFF43F5E)

        suspend fun updateAll(context: Context) {
            runCatching { TickerWidget().updateAll(context) }
            runCatching { DepotWidget().updateAll(context) }
            runCatching { AlertsWidget().updateAll(context) }
            runCatching { ReportWidget().updateAll(context) }
            runCatching { MiniChartWidget().updateAll(context) }
        }
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        runCatching { Repository.refresh(context) }
        TickerWidget.updateAll(context)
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
