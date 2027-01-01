package com.terminalwidget.app.widget

import com.terminalwidget.core.tr
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.terminalwidget.core.Quote

internal enum class WidgetKind(val title: String, val receiver: Class<*>, val metrics: List<String>) {
    TICKER("Ticker", TickerWidgetReceiver::class.java, listOf(tr("Tag"), tr("52W-Hoch"), "Gap")),
    MOVERS(tr("Bewegungen"), MoversWidgetReceiver::class.java, listOf(tr("Alle"), tr("Gewinner"), tr("Verlierer"))),
    FAVORITES(tr("Favoriten"), FavoritesWidgetReceiver::class.java, listOf(tr("Tag"), tr("52W-Hoch"), "Gap")),
    MARKET(tr("Märkte"), MarketWidgetReceiver::class.java, listOf(tr("Tag"), tr("52W-Hoch"), "Gap")),
    MINI(tr("Mini-Charts"), MiniChartWidgetReceiver::class.java, listOf(tr("Tag"), tr("52W-Hoch"), "Gap")),
    DEPOT(tr("Depot"), DepotWidgetReceiver::class.java, listOf(tr("Heute"), tr("Gesamt"))),
    ALERTS(tr("Alarme"), AlertsWidgetReceiver::class.java, listOf(tr("Alle"), tr("Ausgelöst"), tr("Aktiv"))),
    REPORT(tr("Bericht"), ReportWidgetReceiver::class.java, listOf(tr("7 Tage"), tr("30 Tage"))),
}

internal data class WidgetOptions(
    val symbols: List<String> = emptyList(),
    val palette: Int = 0, val compact: Boolean = false, val metric: Int = 0, val limit: Int = 8,
) {
    val background get() = when (palette) {
        1 -> Color(0xFF073333)
        2 -> Color(0xFF000000)
        3 -> Color.Transparent
        else -> Color(0xFA101D30)
    }
    val inset get() = if (compact) 8 else 12
    val metricLabel get() = WidgetKind.TICKER.metrics[metric]
    fun value(q: Quote?) = when (metric) {
        1 -> q?.high52DistPct()
        2 -> q?.gapPct
        else -> q?.changePct
    }
    fun includes(symbol: String) = symbols.isEmpty() || symbol in symbols

    fun save(context: Context, id: Int) {
        context.getSharedPreferences("widget_layout", 0).edit()
            .putString(id.toString(), listOf(palette, compact, metric, limit, symbols.joinToString(",")).joinToString("|")).apply()
    }

    companion object {
        val symbolPattern = Regex("[A-Z0-9.^=_-]{1,24}")
        fun parse(input: String) = input.uppercase(java.util.Locale.ROOT).split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        fun read(context: Context, id: GlanceId, kind: WidgetKind) =
            read(context, GlanceAppWidgetManager(context).getAppWidgetId(id), kind)

        fun read(context: Context, id: Int, kind: WidgetKind): WidgetOptions {
            val fields = context.getSharedPreferences("widget_layout", 0).getString(id.toString(), null)?.split('|')
            if (fields?.size != 5) return WidgetOptions()
            return WidgetOptions(parse(fields[4]).filter(symbolPattern::matches).take(8),
                fields[0].toIntOrNull()?.coerceIn(0, 3) ?: 0, fields[1].toBoolean(),
                fields[2].toIntOrNull()?.coerceIn(kind.metrics.indices) ?: 0, fields[3].toIntOrNull()?.coerceIn(1, 8) ?: 8)
        }

        fun installed(context: Context): List<Pair<WidgetKind, Int>> {
            val manager = AppWidgetManager.getInstance(context)
            return WidgetKind.entries.flatMap { kind ->
                manager.getAppWidgetIds(ComponentName(context, kind.receiver)).map { kind to it }
            }
        }

        // Keep the FX rate visible on short market widgets as well.
        val marketDefaults = listOf("^GDAXI", "EURUSD=X", "^GSPC", "^NDX")

        fun requests(context: Context) = installed(context).flatMap { (kind, id) ->
            when (kind) {
                WidgetKind.TICKER, WidgetKind.MINI, WidgetKind.MARKET, WidgetKind.MOVERS, WidgetKind.FAVORITES -> {
                    val options = read(context, id, kind)
                    val defaults = when (kind) {
                        WidgetKind.MARKET -> marketDefaults
                        WidgetKind.FAVORITES -> context.getSharedPreferences("tw_ui", 0).getString("favorites", null).orEmpty().let(::parse)
                        else -> emptyList()
                    }
                    options.symbols.ifEmpty { defaults }.take(if (kind == WidgetKind.MOVERS) 8 else options.limit)
                        .map { it to (kind != WidgetKind.MOVERS && options.metric == 2) }
                }
                else -> emptyList()
            }
        }.distinct()
    }
}

internal val TEXT = Color(0xFFF2F6FC)
internal val MUTED = Color(0xFFB4C3D7)
internal val WARN = Color(0xFFFFBE55)
internal val UP = Color(0xFF42DBAD)
internal val DOWN = Color(0xFFFF798C)
