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
        val opts = WidgetOptions.read(context, id, WidgetKind.REPORT)
        val store = Store(context)
        val hide = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
        val positions = store.positions
        val sum = Portfolio.summarize(positions, store.quotes, store.fx, store.baseCurrency)
        val movers = sum.positions.filter { opts.includes(it.position.ticker) && it.quote?.changePct != null }.sortedByDescending { it.quote!!.changePct!! }
        fun pct(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 2) + " %"
        val lines = ArrayList<Triple<String, String, Color>>()
        movers.firstOrNull()?.let { lines += Triple(tr("Bester: ") + it.position.ticker, pct(it.quote!!.changePct!!), if (it.quote!!.changePct!! < 0) DOWN else UP) }
        movers.lastOrNull()?.takeIf { movers.size > 1 }?.let { lines += Triple(tr("Schwächster: ") + it.position.ticker, pct(it.quote!!.changePct!!), if (it.quote!!.changePct!! < 0) DOWN else UP) }
        val head = if (sum.positions.isEmpty()) tr("Noch keine Positionen")
        else if (sum.incomplete > 0 || sum.positions.any { it.dayPnl == null }) tr("Tagesdaten fehlen")
        else {
            val money = Fmt.money(sum.dayPnl, sum.base).let { if (hide) it.replace(Regex("[0-9][0-9.,]*"), "••••") else it }
            (sum.dayPct?.let { pct(it) } ?: "–") + "  ·  " + money
        }
        val syms = (positions.map { it.ticker } + store.watchlistOf(store.widgetWatchlist)).distinct()
        val days = if (opts.metric == 0) 7L else 30L
        val next = Events.calendar(store.events, syms.filter(opts::includes), days = days).sortedBy { it.date }.take(3)
        val dates = if (next.isEmpty()) tr("Keine Termine in {0} Tagen", days) else next.joinToString("  ·  ") { "${it.ticker} ${if (it.kind == Events.EARNINGS) tr("Zahlen") else tr(it.kind)} ${it.date.format(com.terminalwidget.core.I18n.dates("d.M."))}" }
        val st = Exchanges.statusAll(ZonedDateTime.now())
        val stamp = store.lastUpdate.takeIf { it > 0 }?.let {
            java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("dd.MM. HH:mm"), com.terminalwidget.core.I18n.locale).format(java.util.Date(it))
        } ?: "–"
        val open = tr("Kurse {0}", stamp) + " · " + st.filter { it.open }.joinToString(", ") { it.exchange.name.substringBefore(' ') }.let { if (it.isEmpty()) tr("alle Börsen geschlossen") else tr("Offen: {0}", it) }
        val data = Data(lines, head, if (sum.dayPnl == 0.0 || sum.incomplete > 0) MUTED else if (sum.dayPnl > 0) UP else DOWN, dates, open)
        provideContent { Content(opts, data) }
    }

    @Composable
    private fun Content(opts: WidgetOptions, d: Data) {
        val size = androidx.glance.LocalSize.current
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "depot:"))
        Column(GlanceModifier.fillMaxSize().background(opts.background).cornerRadius(18.dp).padding(opts.inset.dp).clickable(open)) {
            Text(tr("Tagesbericht"), style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Spacer(GlanceModifier.height(4.dp))
            Text(d.head, maxLines = 1, style = TextStyle(color = ColorProvider(d.headColor), fontSize = if (size.width.value < 220f) 14.sp else 18.sp, fontWeight = FontWeight.Bold))
            if (size.height.value >= 100f) d.lines.take(if (size.height.value >= 120f) 2 else 1).forEach { (a, b, c) ->
                Row(GlanceModifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a, maxLines = 1, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp))
                    Spacer(GlanceModifier.defaultWeight())
                    Text(b, style = TextStyle(color = ColorProvider(c), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
            }
            if (size.height.value >= 145f) {
                Spacer(GlanceModifier.height(6.dp))
                Text(d.dates, maxLines = if (size.height.value >= 190f) 2 else 1, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
                Spacer(GlanceModifier.height(4.dp))
                if (size.height.value >= 165f) Text(d.open, maxLines = if (size.height.value >= 190f) 2 else 1, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
        }
    }

}

class ReportWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReportWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
