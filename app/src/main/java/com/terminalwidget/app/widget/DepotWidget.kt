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
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.PortfolioSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Home screen depot: total value, today's change, total G/V and the biggest movers. */
class DepotWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val opts = WidgetOptions.read(context, id, WidgetKind.DEPOT)
        val store = Store(context)
        val sum = Portfolio.summarize(store.positions, store.quotes, store.fx, store.baseCurrency)
        val hide = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
        val updated = store.lastUpdate
        provideContent { Content(opts, sum, hide, updated) }
    }

    @Composable
    private fun Content(opts: WidgetOptions, sum: PortfolioSummary, hide: Boolean, updated: Long) {
        val size = androidx.glance.LocalSize.current
        fun money(v: Double) = Fmt.money(v, sum.base).let { if (hide) it.replace(Regex("[0-9][0-9.,]*"), "••••") else it }
        val depotTab = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "depot:"))
        Column(
            modifier = GlanceModifier.fillMaxSize().background(opts.background).cornerRadius(18.dp).padding(opts.inset.dp).clickable(depotTab),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (sum.incomplete > 0) tr("Depot · Teilsumme") else tr("Depot"), style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                Spacer(GlanceModifier.defaultWeight())
                val t = if (updated > 0) java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("HH:mm"), com.terminalwidget.core.I18n.locale).format(Date(updated)) else "–"
                Text("$t  ↻", style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp),
                    modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>()))
            }
            if (sum.positions.isEmpty()) {
                Spacer(GlanceModifier.height(8.dp))
                Text(tr("Noch keine Positionen"), style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp))
                return@Column
            }
            Spacer(GlanceModifier.height(4.dp))
            val narrow = size.width.value < 215f || opts.compact
            val exact = money(sum.marketValue)
            val title = if (!hide && narrow && exact.length > 11) "≈ " + Fmt.compact(sum.marketValue) + " " + sum.base else exact
            val fontSize = ((size.width.value - 2 * opts.inset) / (title.length * 0.67f)).coerceIn(12f, if (narrow) 20f else 28f)
            Text(title, maxLines = 1,
                style = TextStyle(color = ColorProvider(TEXT), fontSize = fontSize.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val total = opts.metric == 1
                val dp = if (total) sum.pnlPct else sum.dayPct
                val amount = if (total) sum.pnl else sum.dayPnl
                val col = colorFor(amount)
                Box(GlanceModifier.background(col.copy(alpha = 0.16f)).cornerRadius(8.dp).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(dp?.let { pct(it) } ?: "–", maxLines = 1, style = TextStyle(color = ColorProvider(col), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
                Spacer(GlanceModifier.width(6.dp))
                Text(if (narrow) (if (total) tr("Gesamt") else tr("Heute")) else signed(amount, ::money) + if (total) tr(" gesamt") else tr(" heute"), maxLines = 1, style = TextStyle(color = ColorProvider(col), fontSize = 12.sp))
            }
            if (size.height.value >= 150f) {
                Spacer(GlanceModifier.height(6.dp))
                Text(if (opts.metric == 1) tr("Heute ") + signed(sum.dayPnl, ::money) else tr("Gesamt ") + signed(sum.pnl, ::money) + (sum.pnlPct?.let { "  (" + pct(it) + ")" } ?: ""), maxLines = 1,
                    style = TextStyle(color = ColorProvider(colorFor(if (opts.metric == 1) sum.dayPnl else sum.pnl)), fontSize = 12.sp))
            }
            // the biggest movers of the day, as far as space allows
            val rows = ((size.height.value - 150f) / 26f).toInt().coerceIn(0, opts.limit)
            if (rows > 0) {
                Spacer(GlanceModifier.height(6.dp))
                sum.positions.filter { opts.includes(it.position.ticker) && it.quote?.changePct != null }.sortedByDescending { abs(it.quote!!.changePct!!) }.take(rows).forEach { v ->
                    val c = v.quote!!.changePct!!
                    val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "chart:${v.position.ticker}"))
                    Row(GlanceModifier.fillMaxWidth().height(26.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
                        Text(v.position.ticker, maxLines = 1, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                        Spacer(GlanceModifier.defaultWeight())
                        Text(pct(c), style = TextStyle(color = ColorProvider(colorFor(c)), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                    }
                }
            }
        }
    }

    private fun pct(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 2) + " %"
    private fun signed(v: Double, money: (Double) -> String) = (if (v >= 0) "+" else "−") + money(abs(v))
    private fun colorFor(v: Double) = when { v > 0 -> UP; v < 0 -> DOWN; else -> MUTED }

}

class DepotWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DepotWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
