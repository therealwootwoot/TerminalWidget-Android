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
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Fmt
import kotlin.math.abs
import com.terminalwidget.core.Events
import com.terminalwidget.core.Exchanges
import com.terminalwidget.core.Portfolio
import java.time.ZonedDateTime

/** Home screen day report: depot result, best and worst mover, the next dates and which exchanges are open. */
class ReportWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class Data(val lines: List<Triple<String, String, Color>>, val head: String, val headColor: Color, val dates: String, val open: String)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store(context)
        val hide = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
        val positions = store.positions
        val sum = Portfolio.summarize(positions, store.quotes, store.fx, store.baseCurrency)
        val movers = sum.positions.filter { it.quote?.changePct != null }.sortedByDescending { it.quote!!.changePct!! }
        fun pct(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 2) + " %"
        val lines = ArrayList<Triple<String, String, Color>>()
        movers.firstOrNull()?.let { lines += Triple("Bester: " + it.position.ticker, pct(it.quote!!.changePct!!), if (it.quote!!.changePct!! < 0) DOWN else UP) }
        movers.lastOrNull()?.takeIf { movers.size > 1 }?.let { lines += Triple("Schwächster: " + it.position.ticker, pct(it.quote!!.changePct!!), if (it.quote!!.changePct!! < 0) DOWN else UP) }
        val head = if (sum.positions.isEmpty()) "Noch keine Positionen"
        else if (sum.incomplete > 0 || sum.positions.any { it.dayPnl == null }) "Tagesdaten fehlen"
        else {
            val money = Fmt.money(sum.dayPnl, sum.base).let { if (hide) it.replace(Regex("[0-9][0-9.,]*"), "••••") else it }
            (sum.dayPct?.let { pct(it) } ?: "–") + "  ·  " + money
        }
        val syms = (positions.map { it.ticker } + store.watchlistOf(store.widgetWatchlist)).distinct()
        val next = Events.calendar(store.events, syms, days = 7).sortedBy { it.date }.take(3)
        val dates = if (next.isEmpty()) "Keine Termine in 7 Tagen" else next.joinToString("  ·  ") { "${it.ticker} ${if (it.kind == Events.EARNINGS) "Zahlen" else it.kind} ${it.date.dayOfMonth}.${it.date.monthValue}." }
        val st = Exchanges.statusAll(ZonedDateTime.now())
        val open = "Stand " + java.time.LocalTime.now().withSecond(0).withNano(0) + " · " + st.filter { it.open }.joinToString(", ") { it.exchange.name.substringBefore(' ') }.let { if (it.isEmpty()) "alle Börsen geschlossen" else "Offen: $it" }
        val data = Data(lines, head, if (sum.dayPnl == 0.0 || sum.incomplete > 0) MUTED else if (sum.dayPnl > 0) UP else DOWN, dates, open)
        provideContent { Content(data) }
    }

    @Composable
    private fun Content(d: Data) {
        val size = androidx.glance.LocalSize.current
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "depot"))
        Column(GlanceModifier.fillMaxSize().background(BG).cornerRadius(22.dp).padding(horizontal = 16.dp, vertical = 12.dp).clickable(open)) {
            Text("Tagesbericht", style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Spacer(GlanceModifier.height(4.dp))
            Text(d.head, maxLines = 1, style = TextStyle(color = ColorProvider(d.headColor), fontSize = 18.sp, fontWeight = FontWeight.Bold))
            if (size.height.value >= 120f) d.lines.forEach { (a, b, c) ->
                Row(GlanceModifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a, maxLines = 1, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp))
                    Spacer(GlanceModifier.defaultWeight())
                    Text(b, style = TextStyle(color = ColorProvider(c), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
            }
            if (size.height.value >= 160f) {
                Spacer(GlanceModifier.height(6.dp))
                Text(d.dates, maxLines = 2, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
                Spacer(GlanceModifier.height(4.dp))
                Text(d.open, maxLines = 2, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
        }
    }

    companion object {
        private val BG = Color(0xF20F151F)
        private val TEXT = Color(0xFFEEF3F9)
        private val MUTED = Color(0xFF94A3B8)
        private val UP = Color(0xFF10B981)
        private val DOWN = Color(0xFFF43F5E)
    }
}

class ReportWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReportWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
