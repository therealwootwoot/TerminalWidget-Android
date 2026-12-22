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
import com.terminalwidget.core.Alert
import com.terminalwidget.core.AlertStatus
import com.terminalwidget.core.Alerts

/** Home screen alerts: how many are active and the latest hits, then the active ones. Tap opens the alerts tab. */
class AlertsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val opts = WidgetOptions.read(context, id, WidgetKind.ALERTS)
        val now = System.currentTimeMillis()
        val alerts = Store(context).alerts.filter { a ->
            opts.includes(a.ticker) && when (opts.metric) {
                1 -> Alerts.status(a, now) == AlertStatus.Hit
                2 -> Alerts.status(a, now) == AlertStatus.Active
                else -> true
            }
        }
        val hide = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
        provideContent { Content(opts, alerts, now, hide) }
    }

    @Composable
    private fun Content(opts: WidgetOptions, alerts: List<Alert>, now: Long, hide: Boolean) {
        val size = androidx.glance.LocalSize.current
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "alerts"))
        val status = alerts.associateWith { Alerts.status(it, now) }
        val active = alerts.count { status[it] == AlertStatus.Active }
        val hits = alerts.filter { status[it] == AlertStatus.Hit }.sortedByDescending { it.triggeredAt }
        val ordered = hits + alerts.filter { status[it] == AlertStatus.Active } +
            alerts.filter { status[it] == AlertStatus.Paused || status[it] == AlertStatus.Expired }
        val room = size.height.value - 2 * opts.inset - 24
        val rows = (room / (if (opts.compact) 21 else 25)).toInt().coerceIn(0, opts.limit)
        val details = room >= 44 * minOf(rows, ordered.size)
        Column(GlanceModifier.fillMaxSize().background(opts.background).cornerRadius(18.dp).padding(opts.inset.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("{0} aktiv", active), maxLines = 1, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                Text(tr("{0} Treffer", hits.size), maxLines = 1, style = TextStyle(color = ColorProvider(if (hits.isEmpty()) MUTED else WARN), fontSize = 13.sp))
            }
            Spacer(GlanceModifier.height(4.dp))
            if (alerts.isEmpty()) {
                Text(tr("Keine passenden Alarme · zum Öffnen tippen"), style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
            ordered.take(rows).forEach { a ->
                val state = status.getValue(a)
                val label = if (hide) "••••" else Alerts.describe(a)
                Row(GlanceModifier.fillMaxWidth().height(if (details) 23.dp else if (opts.compact) 21.dp else 25.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(a.ticker.ifBlank { tr("Depot") }, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(color = ColorProvider(if (state == AlertStatus.Hit) WARN else TEXT), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                    Text(if (details || state != AlertStatus.Active) state.label else label, maxLines = 1,
                        style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
                }
                if (details) Text(label, maxLines = 1, modifier = GlanceModifier.height(21.dp),
                    style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
            }
        }
    }

}

class AlertsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AlertsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
