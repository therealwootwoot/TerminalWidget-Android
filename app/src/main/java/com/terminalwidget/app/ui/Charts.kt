package com.terminalwidget.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.core.Bar
import com.terminalwidget.core.Fmt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, baseline: Double? = null) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val all = if (baseline != null) values + baseline else values
        val min = all.min()
        val max = all.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height * (1 - (v - min) / span)).toFloat()
        if (baseline != null) {
            drawLine(TwColors.Border, Offset(0f, y(baseline)), Offset(size.width, y(baseline)), 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, color, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Line chart with a previous-close line, min/max labels and a crosshair
 * (touch and drag to read a price and time).
 */
@Composable
fun PriceChart(
    bars: List<Bar>,
    reference: Double?,
    gmtOffset: Int,
    intraday: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
) {
    if (bars.size < 2) {
        Box(modifier.fillMaxWidth().height(height)) { Text("Keine Daten", color = TwColors.Muted) }
        return
    }
    var touchX by remember(bars) { mutableStateOf<Float?>(null) }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = TwColors.Muted, fontSize = 10.sp)
    val tipStyle = TextStyle(color = TwColors.Text, fontSize = 11.sp)
    val fmt = remember(intraday, gmtOffset) {
        SimpleDateFormat(if (intraday) "EE dd.MM. HH:mm" else "dd.MM.yyyy", Locale.GERMANY).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
    val last = bars.last().close
    val ref = reference ?: bars.first().close
    val lineColor = TwColors.forChange(last - ref)

    Canvas(
        modifier.fillMaxWidth().height(height)
            .pointerInput(bars) {
                detectDragGestures(
                    onDragStart = { touchX = it.x },
                    onDragEnd = { touchX = null },
                    onDragCancel = { touchX = null },
                    onDrag = { change, _ -> touchX = change.position.x },
                )
            }
            .pointerInput(bars) {
                detectTapGestures(onPress = { touchX = it.x; tryAwaitRelease(); touchX = null })
            },
    ) {
        val padR = 56.dp.toPx()
        val padV = 12.dp.toPx()
        val w = size.width - padR
        val h = size.height - 2 * padV
        val values = bars.map { it.close }
        val min = minOf(values.min(), ref)
        val max = maxOf(values.max(), ref)
        val span = (max - min).takeIf { it > 0 } ?: (max * 0.01).coerceAtLeast(1e-6)
        fun x(i: Int) = w * i / (bars.size - 1)
        fun y(v: Double) = (padV + h * (1 - (v - min) / span)).toFloat()

        // grid + axis labels
        for (k in 0..4) {
            val v = min + span * k / 4
            val yy = y(v)
            drawLine(TwColors.Grid, Offset(0f, yy), Offset(w, yy), 1f)
            val t = measurer.measure(Fmt.price(v), labelStyle)
            drawText(t, topLeft = Offset(w + 6.dp.toPx(), yy - t.size.height / 2))
        }
        // reference (previous close / range start)
        drawLine(TwColors.Muted.copy(alpha = 0.6f), Offset(0f, y(ref)), Offset(w, y(ref)), 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))

        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        val fill = Path().apply {
            addPath(path)
            lineTo(x(values.size - 1), padV + h)
            lineTo(0f, padV + h)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.25f), Color.Transparent), startY = padV, endY = padV + h))
        drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

        // crosshair
        touchX?.let { tx ->
            val i = ((tx / w) * (bars.size - 1)).toInt().coerceIn(0, bars.size - 1)
            val b = bars[i]
            val px = x(i)
            val py = y(b.close)
            drawLine(TwColors.Muted, Offset(px, padV), Offset(px, padV + h), 1f)
            drawLine(TwColors.Muted, Offset(0f, py), Offset(w, py), 1f)
            drawCircle(lineColor, 4.dp.toPx(), Offset(px, py))
            val chg = (b.close - ref) / ref * 100
            val label = "${Fmt.price(b.close)}  ${Fmt.pct(chg)}\n${fmt.format(Date((b.time + gmtOffset) * 1000))}"
            val t = measurer.measure(label, tipStyle)
            val bx = (px - t.size.width / 2).coerceIn(0f, (w - t.size.width).coerceAtLeast(0f))
            drawRect(TwColors.Input, Offset(bx - 6, 0f), androidx.compose.ui.geometry.Size(t.size.width + 12f, t.size.height + 6f))
            drawText(t, topLeft = Offset(bx, 3f))
        }
    }
}
