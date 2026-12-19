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
import com.terminalwidget.core.Alert
import com.terminalwidget.core.AlertStatus
import com.terminalwidget.core.Alerts

/** Home screen alerts: how many are active and the latest hits, then the active ones. Tap opens the alerts tab. */
class AlertsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val alerts = Store(context).alerts
        val now = System.currentTimeMillis()
        provideContent { Content(alerts, now) }
    }

    @Composable
    private fun Content(alerts: List<Alert>, now: Long) {
        val size = androidx.glance.LocalSize.current
        val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "alerts"))
        val status = alerts.associateWith { Alerts.status(it, now) }
        val active = alerts.count { status[it] == AlertStatus.Active }
        val hits = alerts.filter { status[it] == AlertStatus.Hit }.sortedByDescending { it.triggeredAt }
        val rows = ((size.height.value - 70f) / 24f).toInt().coerceIn(0, 6)
        Column(GlanceModifier.fillMaxSize().background(BG).cornerRadius(22.dp).padding(horizontal = 16.dp, vertical = 12.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Alarme", style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                Spacer(GlanceModifier.defaultWeight())
                Text("$active aktiv", style = TextStyle(color = ColorProvider(TEXT), fontSize = 12.sp))
            }
            Spacer(GlanceModifier.height(4.dp))
            if (alerts.isEmpty()) {
                Text("Keine Alarme", style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp))
                return@Column
            }
            Text(if (hits.isEmpty()) "Nichts ausgelöst" else "${hits.size} ausgelöst", maxLines = 1,
                style = TextStyle(color = ColorProvider(if (hits.isEmpty()) TEXT else WARN), fontSize = 20.sp, fontWeight = FontWeight.Bold))
            if (rows > 0) {
                Spacer(GlanceModifier.height(6.dp))
                (hits + alerts.filter { status[it] == AlertStatus.Active }).take(rows).forEach { a ->
                    Row(GlanceModifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(a.ticker.ifBlank { "Depot" }, maxLines = 1,
                            style = TextStyle(color = ColorProvider(if (status[a] == AlertStatus.Hit) WARN else TEXT), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                        Spacer(GlanceModifier.defaultWeight())
                        Text(Alerts.describe(a), maxLines = 1, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
                    }
                }
            }
        }
    }

    companion object {
        private val BG = Color(0xF20F151F)
        private val TEXT = Color(0xFFEEF3F9)
        private val MUTED = Color(0xFF94A3B8)
        private val WARN = Color(0xFFF59E0B)
    }
}

class AlertsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AlertsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
