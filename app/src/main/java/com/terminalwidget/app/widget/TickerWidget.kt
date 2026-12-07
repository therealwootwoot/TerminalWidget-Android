package com.terminalwidget.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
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
        val symbols = store.watchlist.take(MAX_ROWS)
        val quotes = store.quotes
        val updated = store.lastUpdate
        provideContent { Content(symbols, quotes, updated) }
    }

    @Composable
    private fun Content(symbols: List<String>, quotes: Map<String, Quote>, updated: Long) {
        Column(
            modifier = GlanceModifier.fillMaxSize().background(BG).cornerRadius(16.dp).padding(10.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("TERMINAL", style = TextStyle(color = ColorProvider(ACCENT), fontSize = 11.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                val t = if (updated > 0) SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(updated)) else "–"
                Text(
                    "$t  ⟳",
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 11.sp),
                    modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>()),
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            if (symbols.isEmpty()) {
                Text("Watchlist ist leer", style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
            symbols.forEach { s -> QuoteRow(s, quotes[s]) }
        }
    }

    @Composable
    private fun QuoteRow(symbol: String, q: Quote?) {
        val pct = q?.changePct
        val col = when {
            pct == null -> MUTED
            pct >= 0 -> UP
            else -> DOWN
        }
        Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            Text(q?.let { Fmt.price(it.price) } ?: "–", style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp))
            Spacer(GlanceModifier.width(8.dp))
            Text(pct?.let { Fmt.pct(it) } ?: "", style = TextStyle(color = ColorProvider(col), fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
    }

    companion object {
        const val MAX_ROWS = 8
        // desktop "Dark" theme, "Standard" up/down colours
        private val BG = Color(0xEE141B26)
        private val TEXT = Color(0xFFEEF3F9)
        private val MUTED = Color(0xFF94A3B8)
        private val ACCENT = Color(0xFF38BDF8)
        private val UP = Color(0xFF10B981)
        private val DOWN = Color(0xFFF43F5E)

        suspend fun updateAll(context: Context) {
            runCatching { TickerWidget().updateAll(context) }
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
