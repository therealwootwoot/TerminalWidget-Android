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
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Fmt
import kotlin.math.abs
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.terminalwidget.core.Quote

/** Home screen mini charts: a sparkline per value of the widget watchlist, drawn as an image. Tap opens the chart. */
class MiniChartWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private class Row1(val symbol: String, val price: String, val pct: Double?, val spark: Bitmap?)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store(context)
        val quotes = store.quotes
        val rows = store.watchlistOf(store.widgetWatchlist).take(4).map { s ->
            val q = quotes[s]
            Row1(s, q?.let { Fmt.price(it.price) } ?: "–", q?.changePct, q?.let { sparkline(it) })
        }
        provideContent { Content(rows) }
    }

    private fun sparkline(q: Quote): Bitmap? {
        val v = q.spark.filter { it.isFinite() && it > 0 }
        if (v.size < 3) return null
        val w = 240; val h = 64
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val lo = v.min(); val hi = v.max()
        val span = if (hi - lo < 1e-9) 1.0 else hi - lo
        val up = (q.changePct ?: (v.last() - v.first())) >= 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = if (up) 0xFF10B981.toInt() else 0xFFF43F5E.toInt()
        }
        val path = Path()
        v.forEachIndexed { i, y ->
            val px = 4f + i * (w - 8f) / (v.size - 1)
            val py = if (hi == lo) h / 2f else (h - 6f) - ((y - lo) / span).toFloat() * (h - 12f)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        c.drawPath(path, paint)
        return bmp
    }

    @Composable
    private fun Content(rows: List<Row1>) {
        val size = androidx.glance.LocalSize.current
        val n = ((size.height.value - 20f) / 56f).toInt().coerceIn(1, 4)
        Column(GlanceModifier.fillMaxSize().background(BG).cornerRadius(22.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (rows.isEmpty()) Text("Watchlist ist leer", style = TextStyle(color = ColorProvider(MUTED), fontSize = 13.sp))
            rows.take(n).forEach { r ->
                val open = actionStartActivity<MainActivity>(actionParametersOf(ActionParameters.Key<String>(MainActivity.EXTRA_TAB) to "chart:${r.symbol}"))
                Row(GlanceModifier.fillMaxWidth().height(52.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text(r.symbol, maxLines = 1, style = TextStyle(color = ColorProvider(TEXT), fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        Text(r.price, maxLines = 1, style = TextStyle(color = ColorProvider(MUTED), fontSize = 12.sp))
                    }
                    r.spark?.let { Image(ImageProvider(it), null, GlanceModifier.defaultWeight().height(36.dp), contentScale = ContentScale.Fit) }
                    Spacer(GlanceModifier.width(6.dp))
                    val p = r.pct
                    Text(p?.let { (if (it >= 0) "+" else "−") + Fmt.number(abs(it), 2) + " %" } ?: "–",
                        style = TextStyle(color = ColorProvider(if (p == null) MUTED else if (p >= 0) UP else DOWN), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                }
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

class MiniChartWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MiniChartWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}
