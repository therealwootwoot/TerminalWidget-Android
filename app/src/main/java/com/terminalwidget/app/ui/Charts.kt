package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.core.ChartModel
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartType
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.TradingPeriod
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Watchlist sparkline (sparkUp / sparkDown pens, 1.4 px). */
@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, baseline: Double? = null, fill: Boolean = true) {
    Canvas(modifier.drawIn(values.size > 1, 500)) {
        if (values.size < 2) return@Canvas
        val all = if (baseline != null) values + baseline else values
        val min = all.min()
        val max = all.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val pad = 2.dp.toPx()
        fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - min) / span)).toFloat()
        if (baseline != null) {
            drawLine(TwColors.Faint.copy(alpha = 0.6f), Offset(0f, y(baseline)), Offset(size.width, y(baseline)), 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f)))
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        if (fill) {
            val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
        }
        drawPath(path, color, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val lx = size.width; val ly = y(values.last())
        drawCircle(color, 2.2.dp.toPx(), Offset(lx - 2.2.dp.toPx(), ly))
    }
}

/**
 * The desktop chart (Render-ChartAndRsi): price pane with line + fade or candles,
 * volume at the bottom, SMA 20/50, VWAP, Bollinger, previous-close line, shaded
 * pre/post market, right price axis, RSI pane below, crosshair with axis tags and
 * an O/H/L/C read-out. Touch and drag to move the crosshair.
 */
@Composable
fun TerminalChart(
    model: ChartModel,
    options: ChartOptions,
    tf: Timeframe,
    tp: TradingPeriod?,
    gmtOffset: Int,
    modifier: Modifier = Modifier,
    height: Dp = 360.dp,
    /** horizontal lines such as the own price target (value in the chart currency, label) */
    levels: List<Pair<Double, String>> = emptyList(),
    /** next earnings date "yyyy-MM-dd", shown top right when it is within 30 days */
    earnings: String? = null,
    /** lines, trend lines, zones, Fibonacci and notes, prices already in the chart currency */
    drawings: List<com.terminalwidget.core.Drawing> = emptyList(),
    /** own buys and sells of this ticker */
    trades: List<TradeMark> = emptyList(),
    /** long press on the chart: close price of the bar under the finger (null = gesture off) */
    onLongPress: ((price: Double) -> Unit)? = null,
    /** target of a new alert: a line the finger drags over the chart (null = off) */
    alarm: Double? = null,
    onAlarm: (Double) -> Unit = {},
) {
    val bars = model.bars
    if (bars.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) { Text(tr("Keine Daten"), color = TwColors.Muted) }
        return
    }
    var touchX by remember(model) { mutableStateOf<Float?>(null) }
    // zoom window in bars (two fingers: pinch to zoom, drag to pan); null = everything
    val all = bars.size
    var winStart by remember(model) { mutableStateOf(0f) }
    var winCount by remember(model) { mutableStateOf(all.toFloat()) }
    val zoomed = winCount < all - 0.5f
    val shown = remember(model, winStart.toInt(), winCount.toInt()) {
        val a = winStart.toInt().coerceIn(0, all - 2)
        model.slice(a, (a + winCount.toInt()).coerceIn(a + 2, all))
    }
    val measurer = rememberTextMeasurer()
    val zone: ZoneId = remember(tp, gmtOffset) {
        tp?.tzName?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.ofTotalSeconds(gmtOffset)
    }

    val scale = remember { PriceScale() }
    // a new timeframe: the old line flows into the new one
    val before = remember(tf) { scale.line }
    val flow = remember(tf) { androidx.compose.animation.core.Animatable(if (before == null || Display.style.play == com.terminalwidget.core.Playfulness.SUBTLE) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(flow) { flow.animateTo(1f, androidx.compose.animation.core.tween(520)) }

    Box(modifier.fillMaxWidth().height(height).semantics {
        contentDescription = tr("Kurschart · {0} Intervalle · Anfang {1} · Ende {2}", shown.bars.size, Fmt.price(shown.bars.first().close), Fmt.price(shown.bars.last().close))
    }) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Canvas(
        Modifier.fillMaxWidth().height(height).pointerInput(shown, onLongPress != null) {
            if (onLongPress == null) return@pointerInput
            detectTapGestures(onLongPress = { pos ->
                val i = com.terminalwidget.core.Drawings.barIndexAt(pos.x, 6.dp.toPx(), size.width - 68.dp.toPx(), shown.bars.size)
                shown.bars.getOrNull(i)?.close?.takeIf { it > 0 }?.let {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onLongPress(it)
                }
            })
        }.pointerInput(model) {
            awaitEachGesture {
                val down = awaitFirstDown()
                touchX = down.position.x
                var multi = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val pressed = ev.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        // two fingers: zoom around the fingers' centre and pan with them
                        multi = true
                        touchX = null
                        val zoom = ev.calculateZoom()
                        val pan = ev.calculatePan()
                        val centroid = ev.calculateCentroid(useCurrent = true)
                        val plotW = (size.width - 68.dp.toPx()).coerceAtLeast(1f)
                        val frac = ((centroid.x - 6.dp.toPx()) / plotW).coerceIn(0f, 1f)
                        val oldCount = winCount
                        val newCount = (oldCount / zoom).coerceIn(minOf(12f, all.toFloat()), all.toFloat())
                        var start = winStart + (oldCount - newCount) * frac
                        start -= pan.x / plotW * newCount
                        winCount = newCount
                        winStart = start.coerceIn(0f, all - newCount)
                        ev.changes.forEach { it.consume() }
                    } else if (!multi) {
                        val c = pressed.first()
                        touchX = c.position.x
                        if (c.positionChange().x != 0f) c.consume()
                    }
                }
                touchX = null
            }
        },
    ) {
        drawTerminalChart(shown, options, tf, zone, measurer, touchX, levels, earnings, drawings, trades, scale, before, flow.value, alarm)
    }
    if (alarm != null) {
        val set by androidx.compose.runtime.rememberUpdatedState(onAlarm)
        // takes every touch while the line is being placed, so neither the page nor the crosshair moves
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                set(scale.price(down.position.y))
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull() ?: break
                    if (!c.pressed) break
                    if (c.positionChange().y != 0f) set(scale.price(c.position.y))
                    c.consume()
                }
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            }
        })
    }
    if (zoomed) {
        Text(tr("Zoom zurücksetzen"), style = TwType.Caption, color = TwColors.Accent,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 22.dp)
                .clip(RoundedCornerShape(50)).background(TwColors.Elevated).pressable({ winStart = 0f; winCount = all.toFloat() })
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
    }
}

private val axisStyle get() = TextStyle(color = TwColors.Muted, fontSize = 11.sp, fontFamily = TwFonts.Num, fontFeatureSettings = TwFonts.FEATURES)
private val legendStyle get() = TextStyle(fontSize = 11.sp, fontFamily = TwFonts.Num, fontFeatureSettings = TwFonts.FEATURES)

/** The price pane as it was drawn last: turns a finger position into a price and remembers the line for the next timeframe. */
private class PriceScale {
    var lo = 0.0; var hi = 1.0; var log = false; var top = 0f; var height = 1f
    /** the line at [SAMPLES] even steps, 0 = bottom and 1 = top of the pane */
    var line: FloatArray? = null
    fun price(y: Float) = com.terminalwidget.core.Charts.fromFrac((1 - (y - top) / height).toDouble().coerceIn(0.0, 1.0), lo, hi, log)
    companion object { const val SAMPLES = 80 }
}

/** Height of the title above an RSI or MACD curve, kept free so the curve never runs through it. */
private val PANE_TITLE = 16.dp

private fun DrawScope.drawTerminalChart(
    m: ChartModel, o: ChartOptions, tf: Timeframe, zone: ZoneId, tm: TextMeasurer, touchX: Float?,
    levels: List<Pair<Double, String>> = emptyList(), earnings: String? = null,
    drawings: List<com.terminalwidget.core.Drawing> = emptyList(), trades: List<TradeMark> = emptyList(),
    scale: PriceScale, before: FloatArray?, flow: Float, alarm: Double?,
) {
    val bars = m.bars
    val n = bars.size
    val candles = m.candles
    val isCandle = o.type != ChartType.LINE

    val rightAxis = 62.dp.toPx()
    val padL = 6.dp.toPx()
    val padTop = 6.dp.toPx()
    val padBot = 18.dp.toPx()
    // panes below the price: RSI and / or MACD
    val showMacd = o.showMacd && m.macd.size == n
    val panes = (if (o.showRsi) 1 else 0) + (if (showMacd) 1 else 0)
    val gapY = 8.dp.toPx() * panes
    val plotW = size.width - padL - rightAxis
    val totalH = size.height - padTop - padBot - gapY
    val priceH = when (panes) {
        0 -> totalH
        1 -> maxOf(totalH * 0.72f, totalH - 120.dp.toPx()).coerceAtMost(totalH - 42.dp.toPx())
        else -> maxOf(totalH * 0.56f, totalH - 200.dp.toPx()).coerceAtMost(totalH - 84.dp.toPx())
    }
    val paneH = if (panes == 0) 0f else (totalH - priceH) / panes
    val left = padL
    val top = padTop
    val right = left + plotW
    val bottom = top + priceH

    drawRect(TwColors.Panel, Offset(left, top), Size(plotW, priceH))
    drawRect(TwColors.Frame, Offset(left, top), Size(plotW, priceH), style = Stroke(1f))

    // value range
    var lo = Double.MAX_VALUE
    var hi = -Double.MAX_VALUE
    for (i in 0 until n) {
        val b = if (isCandle) candles[i] else bars[i]
        val l = if (isCandle) b.low else b.close
        val h = if (isCandle) b.high else b.close
        if (l < lo) lo = l
        if (h > hi) hi = h
    }
    m.prevClose?.let { lo = minOf(lo, it); hi = maxOf(hi, it) }
    val cmp = m.rebasedCompare()
    for ((_, vals, _) in cmp) for (v in vals) if (!v.isNaN()) { if (v < lo) lo = v; if (v > hi) hi = v }
    if (o.showBollinger) for (i in 0 until n) {
        if (!m.bbUpper[i].isNaN()) hi = maxOf(hi, m.bbUpper[i])
        if (!m.bbLower[i].isNaN()) lo = minOf(lo, m.bbLower[i])
    }
    // room above and below for a target the price has not seen yet
    if (alarm != null) { val room = ((hi - lo).takeIf { it > 0 } ?: (hi * 0.05)) * 0.3; hi += room; lo = (lo - room).let { if (it > 0) it else lo * 0.5 } }
    // log scale: padding in log space; impossible with values <= 0 (then linear)
    val isLog = o.logScale && lo > 0 && hi > 0
    if (isLog) {
        val a = kotlin.math.ln(lo); var b = kotlin.math.ln(hi)
        if (b <= a) b = a + 0.01
        val p = (b - a) * 0.06
        lo = kotlin.math.exp(a - p); hi = kotlin.math.exp(b + p)
    } else {
        val pad = ((hi - lo).takeIf { it > 0 } ?: (hi * 0.01)) * 0.06
        lo -= pad; hi += pad
    }
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    fun x(i: Int) = left + plotW * i / (n - 1).coerceAtLeast(1)
    fun y(v: Double) = (bottom - com.terminalwidget.core.Charts.frac(v, lo, lo + span, isLog) * priceH).toFloat()

    scale.lo = lo; scale.hi = lo + span; scale.log = isLog; scale.top = top; scale.height = priceH
    val moving = flow < 1f && before != null
    if (!moving) scale.line = FloatArray(PriceScale.SAMPLES) { k -> (bottom - y(bars[(k.toLong() * (n - 1) / (PriceScale.SAMPLES - 1)).toInt()].close)) / priceH }
    val ease = androidx.compose.animation.core.FastOutSlowInEasing.transform(flow.coerceIn(0f, 1f))

    // pre/post market shading
    if (o.showExtended) {
        var i = 0
        while (i < n) {
            if (bars[i].ext) {
                val s = i
                while (i < n && bars[i].ext) i++
                val x1 = x(s) - plotW / n / 2
                val x2 = x(i - 1) + plotW / n / 2
                drawRect(TwColors.Muted.copy(alpha = 26 / 255f), Offset(x1.coerceAtLeast(left), top),
                    Size((x2.coerceAtMost(right) - x1.coerceAtLeast(left)), priceH))
            } else i++
        }
    }

    // grid + price axis
    val gridEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f))
    // axis labels that would sit under the last-price tag are left out
    val tagY = y(bars.last().close)
    for (k in 0..4) {
        val v = com.terminalwidget.core.Charts.fromFrac((k + 0.5) / 5, lo, lo + span, isLog)
        val yy = y(v)
        drawLine(TwColors.GridSoft, Offset(left, yy), Offset(right, yy), 1f, pathEffect = gridEffect)
        val t = tm.measure(Fmt.price(v), axisStyle)
        if (kotlin.math.abs(yy - tagY) > t.size.height * 1.2f) drawText(t, topLeft = Offset(right + 6.dp.toPx(), yy - t.size.height / 2))
    }

    // volume (bottom 22 % of the price pane)
    if (o.showVolume) {
        val maxVol = bars.maxOf { it.volume }
        if (maxVol > 0) {
            val volMaxH = priceH * 0.22f
            val bw = maxOf(1f, plotW / n * 0.7f)
            for (i in 0 until n) {
                val b = bars[i]
                if (b.volume <= 0) continue
                val vh = maxOf(1f, (b.volume / maxVol * volMaxH).toFloat())
                drawRect(if (b.close >= b.open) TwColors.VolUp else TwColors.VolDown, Offset(x(i) - bw / 2, bottom - vh), Size(bw, vh))
            }
        }
    }

    // previous close (dotted, label on the left)
    m.prevClose?.let { pc ->
        val yy = y(pc)
        drawLine(TwColors.Muted, Offset(left, yy), Offset(right, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
        val t = tm.measure(tr("Vortag {0}", Fmt.price(pc)), axisStyle)
        drawRect(TwColors.Panel.copy(alpha = 0.8f), Offset(left + 4, yy - t.size.height - 2), Size(t.size.width.toFloat() + 4, t.size.height.toFloat()))
        drawText(t, topLeft = Offset(left + 6, yy - t.size.height - 2))
    }

    val lineColor = if (m.isPositive) TwColors.Up else TwColors.Down

    // Bollinger (dotted, accent)
    if (o.showBollinger && !moving) {
        drawSeries(m.bbUpper, ::x, ::y, TwColors.Bollinger, 1f, PathEffect.dashPathEffect(floatArrayOf(1.5f, 3f)))
        drawSeries(m.bbLower, ::x, ::y, TwColors.Bollinger, 1f, PathEffect.dashPathEffect(floatArrayOf(1.5f, 3f)))
    }

    if (moving) {
        val old = before!!
        val path = Path()
        for (i in 0 until n) {
            val at = i.toFloat() / (n - 1) * (old.size - 1)
            val k = at.toInt().coerceAtMost(old.size - 2)
            val from = bottom - (old[k] + (old[k + 1] - old[k]) * (at - k)) * priceH
            val yy = from + (y(bars[i].close) - from) * ease
            if (i == 0) path.moveTo(x(0), yy) else path.lineTo(x(i), yy)
        }
        val fill = Path().apply { addPath(path); lineTo(x(n - 1), bottom); lineTo(x(0), bottom); close() }
        if (!isCandle) drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 70 / 255f), lineColor.copy(alpha = 0f)), startY = top, endY = bottom))
        drawPath(path, lineColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else if (isCandle) {
        val step = plotW / n
        val bodyW = (step * 0.68f).coerceIn(2f, 12.dp.toPx())
        for (i in 0 until n) {
            val c = candles[i]
            val bull = c.close >= c.open
            val col = if (bull) TwColors.Up else TwColors.Down
            val cx = x(i)
            drawLine(col, Offset(cx, y(c.high)), Offset(cx, y(c.low)), 1.1f)
            val yt = minOf(y(c.open), y(c.close))
            val h = maxOf(1f, kotlin.math.abs(y(c.close) - y(c.open)))
            drawRect(col, Offset(cx - bodyW / 2, yt), Size(bodyW, h))
        }
    } else {
        val path = Path()
        for (i in 0 until n) if (i == 0) path.moveTo(x(i), y(bars[i].close)) else path.lineTo(x(i), y(bars[i].close))
        val fill = Path().apply { addPath(path); lineTo(x(n - 1), bottom); lineTo(x(0), bottom); close() }
        val fa = 70 / 255f
        drawPath(fill, Brush.verticalGradient(
            0f to lineColor.copy(alpha = fa), 0.55f to lineColor.copy(alpha = fa * 0.3f), 1f to lineColor.copy(alpha = 0f),
            startY = top, endY = bottom,
        ))
        drawPath(path, lineColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // comparison tickers, rebased to the first shown bar (desktop: "Vergleichen mit")
    val legend = ArrayList<Pair<String, Color>>()
    cmp.forEachIndexed { k, (sym, vals, pct) ->
        val col = COMPARE_COLORS[k % COMPARE_COLORS.size]
        if (!moving) drawSeries(vals, ::x, ::y, col, 1.5f)
        val last = pct.lastOrNull { !it.isNaN() }
        legend += (sym + (last?.let { " " + Fmt.pct(it, 1) } ?: "")) to col
    }
    if (cmp.isNotEmpty() && m.bars.first().close > 0) legend.add(0, tr("Kurs ") + Fmt.pct((m.bars.last().close / m.bars.first().close - 1) * 100, 1) to lineColor)

    // own target and other levels: dashed, only when inside the shown range
    for ((lv, label) in levels) {
        if (lv <= lo || lv >= hi) continue
        val yy = y(lv)
        drawLine(TwColors.Accent.copy(alpha = 0.85f), Offset(left, yy), Offset(right, yy), 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
        val t = tm.measure("$label ${Fmt.price(lv)}", axisStyle.copy(color = TwColors.Accent))
        drawText(t, topLeft = Offset(right - t.size.width - 4, yy - t.size.height - 1))
    }

    // drawings (desktop drawings.json and lines added on the phone), clipped to the price pane
    if (o.showDrawings && drawings.isNotEmpty() && !moving) {
        val times = bars.map { it.time }
        fun dx(tMs: Long) = (left + plotW * com.terminalwidget.core.Drawings.fracIndex(times, tMs / 1000) / (n - 1).coerceAtLeast(1)).toFloat()
        val col = DRAW_COLOR
        val lineEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 4f))
        clipRect(left, top, right, bottom) {
            for (d in drawings) when (d.kind) {
                "H" -> {
                    val yy = y(d.p1)
                    drawLine(col, Offset(left, yy), Offset(right, yy), 1.4f)
                    val t = tm.measure((d.text.takeIf { it.isNotBlank() }?.let { "$it " } ?: "") + Fmt.price(d.p1), axisStyle.copy(color = col))
                    drawText(t, topLeft = Offset(left + 6.dp.toPx(), yy - t.size.height - 1))
                }
                "T" -> {
                    // a ray from the first point through the second, to the right edge
                    val x1 = dx(d.t1); val y1 = y(d.p1); val x2 = dx(d.t2); val y2 = y(d.p2)
                    if (kotlin.math.abs(x2 - x1) > 0.5f) {
                        val k = (y2 - y1) / (x2 - x1)
                        val xe = if (x2 >= x1) right else left
                        drawLine(col, Offset(x1, y1), Offset(xe, y1 + k * (xe - x1)), 1.5f)
                    }
                }
                "R" -> {
                    val x1 = dx(d.t1); val x2 = dx(d.t2); val y1 = y(d.p1); val y2 = y(d.p2)
                    val tl = Offset(minOf(x1, x2), minOf(y1, y2)); val sz = Size(kotlin.math.abs(x2 - x1), kotlin.math.abs(y2 - y1))
                    drawRect(col.copy(alpha = 0.12f), tl, sz)
                    drawRect(col.copy(alpha = 0.6f), tl, sz, style = Stroke(1f))
                }
                "F" -> {
                    val x1 = minOf(dx(d.t1), dx(d.t2))
                    for ((f, p) in com.terminalwidget.core.Drawings.fibLevels(d.p1, d.p2)) {
                        val yy = y(p)
                        drawLine(col.copy(alpha = 0.75f), Offset(x1, yy), Offset(right, yy), 1f, pathEffect = if (f == 0.0 || f == 1.0) null else lineEffect)
                        val t = tm.measure(Fmt.number(f * 100, 1) + " %  " + Fmt.price(p), axisStyle.copy(color = col))
                        drawText(t, topLeft = Offset(right - t.size.width - 4, yy - t.size.height - 1))
                    }
                }
                "N" -> {
                    val px = dx(d.t1); val py = y(d.p1)
                    drawCircle(col, 3.dp.toPx(), Offset(px, py))
                    val t = tm.measure(d.text.ifBlank { Fmt.price(d.p1) }, axisStyle.copy(color = TwColors.Text))
                    drawRoundRect(TwColors.Header.copy(alpha = 0.85f), Offset(px + 5, py - t.size.height - 4), Size(t.size.width + 8f, t.size.height + 4f), CornerRadius(4f))
                    drawText(t, topLeft = Offset(px + 9, py - t.size.height - 2))
                }
            }
        }
    }

    // own buys (green, below) and sells (red, above) on the first bar of their day
    if (o.showTrades && trades.isNotEmpty() && !moving) {
        val firstOfDay = HashMap<java.time.LocalDate, Int>()
        for (i in 0 until n) firstOfDay.putIfAbsent(Instant.ofEpochSecond(bars[i].time).atZone(zone).toLocalDate(), i)
        val r = 5.dp.toPx()
        for (tr in trades) {
            val i = firstOfDay[tr.date] ?: continue
            val c = candles[i]
            val mx = x(i)
            val price = tr.price?.takeIf { it > 0 && it >= lo && it <= hi }
            if (tr.buy) {
                val my = (price?.let { y(it) } ?: y(if (isCandle) c.low else bars[i].close)) + r + 2
                drawPath(Path().apply { moveTo(mx, my - r); lineTo(mx + r, my + r * 0.8f); lineTo(mx - r, my + r * 0.8f); close() }, TwColors.Up)
            } else {
                val my = (price?.let { y(it) } ?: y(if (isCandle) c.high else bars[i].close)) - r - 2
                drawPath(Path().apply { moveTo(mx, my + r); lineTo(mx + r, my - r * 0.8f); lineTo(mx - r, my - r * 0.8f); close() }, TwColors.Down)
            }
        }
    }

    // ex-dividend markers (diamond at the bottom of the price pane) and the next earnings date
    val divCol = TwColors.Sky
    for ((bi, _) in m.dividendBars()) {
        val mx = x(bi); val my = bottom - 14.dp.toPx(); val r = 5.dp.toPx()
        val d = Path().apply { moveTo(mx, my - r); lineTo(mx + r, my); lineTo(mx, my + r); lineTo(mx - r, my); close() }
        drawPath(d, divCol)
        val t = tm.measure("D", axisStyle.copy(color = TwColors.Bg, fontSize = 7.sp))
        drawText(t, topLeft = Offset(mx - t.size.width / 2f, my - t.size.height / 2f))
    }
    if (o.showEvents && earnings != null) {
        val days = runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(earnings)) }.getOrNull()
        if (days != null && days in 0..30) {
            val whenTxt = when (days) { 0L -> tr("heute"); 1L -> tr("morgen"); else -> tr("in {0} T", days) }
            val t = tm.measure(tr("Zahlen {0}.{1}. ({2})", earnings.substring(8, 10), earnings.substring(5, 7), whenTxt), axisStyle.copy(color = TwColors.Warn))
            drawText(t, topLeft = Offset(right - t.size.width - 6.dp.toPx(), top + 4.dp.toPx()))
        }
    }
    if (isLog) drawText(tm.measure("log", axisStyle), topLeft = Offset(right + 6.dp.toPx(), top - 2.dp.toPx()))

    // SMA 20 / 50, VWAP (intraday only)
    if (o.showEma && m.ema20.size == n && m.ema20.any { it.isFinite() }) {
        if (!moving) drawSeries(m.ema20, ::x, ::y, TwColors.Accent, 1.6f)
        legend += "EMA20" to TwColors.Accent
    }
    if (o.showSma) {
        if (!moving) drawSeries(m.smaFast, ::x, ::y, TwColors.Sma20, 1.3f)
        if (!moving) drawSeries(m.smaSlow, ::x, ::y, TwColors.Sma50, 1.3f)
        legend += "SMA${o.smaFast}" to TwColors.Sma20
        legend += "SMA${o.smaSlow}" to TwColors.Sma50
    }
    if (o.showVwap && tf.intraday) {
        if (!moving) drawSeries(m.vwap, ::x, ::y, TwColors.Vwap, 1.3f, PathEffect.dashPathEffect(floatArrayOf(8f, 3f, 2f, 3f)))
        legend += "VWAP" to TwColors.Vwap
    }
    if (o.showBollinger) legend += "BB" to TwColors.Accent
    var lx = left + 6.dp.toPx()
    for ((txt, col) in legend) {
        val t = tm.measure(txt, legendStyle.copy(color = col))
        drawText(t, topLeft = Offset(lx, top + 4.dp.toPx()))
        lx += t.size.width + 8.dp.toPx()
    }

    // last price tag on the axis
    val last = bars.last().close
    run {
        val t = tm.measure(Fmt.price(last), axisStyle.copy(color = TwColors.OnFill))
        val yy = y(last).coerceIn(top + t.size.height / 2f, bottom - t.size.height / 2f)
        drawRoundRect(lineColor, Offset(right + 2, yy - t.size.height / 2f - 1), Size(t.size.width + 8f, t.size.height + 2f), CornerRadius(3f))
        drawText(t, topLeft = Offset(right + 6, yy - t.size.height / 2f))
    }

    // target of a new alert
    if (alarm != null) {
        val yy = y(alarm).coerceIn(top, bottom)
        drawLine(TwColors.Warn, Offset(left, yy), Offset(right, yy), 2.dp.toPx())
        drawCircle(TwColors.Warn.copy(alpha = 0.25f), 16.dp.toPx(), Offset(left + plotW / 2, yy))
        drawCircle(TwColors.Warn, 8.dp.toPx(), Offset(left + plotW / 2, yy))
        val t = tm.measure(Fmt.price(alarm), axisStyle.copy(color = TwColors.OnFill))
        val ty = yy.coerceIn(top + t.size.height / 2f, bottom - t.size.height / 2f)
        drawRoundRect(TwColors.Warn, Offset(right + 2, ty - t.size.height / 2f - 2), Size(t.size.width + 8f, t.size.height + 4f), CornerRadius(3f))
        drawText(t, topLeft = Offset(right + 6, ty - t.size.height / 2f))
    }

    // RSI pane
    var rsiTop = 0f
    var rsiH = 0f
    if (o.showRsi) {
        rsiTop = bottom + 8.dp.toPx()
        rsiH = paneH
        drawRect(TwColors.Panel, Offset(left, rsiTop), Size(plotW, rsiH))
        drawRect(TwColors.Frame, Offset(left, rsiTop), Size(plotW, rsiH), style = Stroke(1f))
        val head = PANE_TITLE.toPx()
        fun ry(v: Double) = (rsiTop + head + (rsiH - head) * (1 - v / 100)).toFloat()
        val dot = PathEffect.dashPathEffect(floatArrayOf(1.5f, 3f))
        drawLine(TwColors.Overbought, Offset(left, ry(o.rsiOverbought)), Offset(right, ry(o.rsiOverbought)), 1f, pathEffect = dot)
        drawLine(TwColors.Oversold, Offset(left, ry(o.rsiOversold)), Offset(right, ry(o.rsiOversold)), 1f, pathEffect = dot)
        for (lv in listOf(o.rsiOversold, o.rsiOverbought)) {
            val t = tm.measure(Fmt.number(lv, 0), axisStyle)
            drawText(t, topLeft = Offset(right + 6.dp.toPx(), ry(lv) - t.size.height / 2))
        }
        drawSeries(m.rsi, ::x, { v -> ry(v) }, TwColors.Accent, 1.5f)
        val lastRsi = m.rsi.lastOrNull { !it.isNaN() }
        val t = tm.measure("RSI ${o.rsiPeriod}" + (lastRsi?.let { ": " + Fmt.number(it, 1) } ?: ""), legendStyle.copy(color = TwColors.Accent))
        drawText(t, topLeft = Offset(left + 6.dp.toPx(), rsiTop + 2.dp.toPx()))
    }

    // MACD pane (12/26/9): histogram, MACD line, signal line, zero line
    var paneBottom = if (o.showRsi) rsiTop + rsiH else bottom
    if (showMacd) {
        val mTop = paneBottom + 8.dp.toPx()
        val mH = paneH
        drawRect(TwColors.Panel, Offset(left, mTop), Size(plotW, mH))
        drawRect(TwColors.Frame, Offset(left, mTop), Size(plotW, mH), style = Stroke(1f))
        var mx = 0.0
        for (i in 0 until n) for (v in doubleArrayOf(m.macd[i], m.macdSignal[i], m.macdHist[i])) if (!v.isNaN()) mx = maxOf(mx, kotlin.math.abs(v))
        if (mx > 0) {
            val pad = mx * 1.1
            val head = PANE_TITLE.toPx()
            fun my(v: Double) = (mTop + head + (mH - head) / 2 - (v / pad) * ((mH - head) / 2)).toFloat()
            drawLine(TwColors.GridSoft, Offset(left, my(0.0)), Offset(right, my(0.0)), 1f)
            val bw = maxOf(1f, plotW / n * 0.6f)
            for (i in 0 until n) {
                val h = m.macdHist[i]
                if (h.isNaN()) continue
                val y0 = my(0.0); val y1 = my(h)
                drawRect((if (h >= 0) TwColors.Up else TwColors.Down).copy(alpha = 0.55f), Offset(x(i) - bw / 2, minOf(y0, y1)), Size(bw, maxOf(1f, kotlin.math.abs(y1 - y0))))
            }
            drawSeries(m.macd, ::x, { v -> my(v) }, MACD_LINE, 1.4f)
            drawSeries(m.macdSignal, ::x, { v -> my(v) }, MACD_SIGNAL, 1.2f)
        }
        val lm = m.macd.lastOrNull { !it.isNaN() }
        val ls = m.macdSignal.lastOrNull { !it.isNaN() }
        val t = tm.measure("MACD 12/26/9" + (if (lm != null && ls != null) ": " + Fmt.number(lm, 2) + " / " + Fmt.number(ls, 2) else ""), legendStyle.copy(color = MACD_LINE))
        drawText(t, topLeft = Offset(left + 6.dp.toPx(), mTop + 2.dp.toPx()))
        paneBottom = mTop + mH
    }

    // time axis
    val fmt = timeFormat(tf)
    val labels = 4
    for (k in 0 until labels) {
        val i = ((n - 1) * (k + 0.5) / labels).toInt()
        val t = tm.measure(fmt.format(Instant.ofEpochSecond(bars[i].time).atZone(zone)), axisStyle)
        drawText(t, topLeft = Offset((x(i) - t.size.width / 2).coerceIn(left, right - t.size.width), size.height - padBot + 3.dp.toPx()))
    }

    // crosshair
    touchX?.let { tx ->
        val i = (((tx - left) / plotW) * (n - 1)).toInt().coerceIn(0, n - 1)
        val b = bars[i]
        val c = candles[i]
        val px = x(i)
        val py = y(b.close)
        val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))
        val fullBottom = paneBottom
        drawLine(TwColors.Text.copy(alpha = 0.7f), Offset(px, top), Offset(px, fullBottom), 1f, pathEffect = dash)
        drawLine(TwColors.Text.copy(alpha = 0.7f), Offset(left, py), Offset(right, py), 1f, pathEffect = dash)
        drawCircle(lineColor, 3.5.dp.toPx(), Offset(px, py))
        // axis tags: inverted colours
        val tagStyle = axisStyle.copy(color = TwColors.Header)
        val pt = tm.measure(Fmt.price(b.close), tagStyle)
        drawRect(TwColors.Text, Offset(right + 2, py - pt.size.height / 2f - 1), Size(pt.size.width + 8f, pt.size.height + 2f))
        drawText(pt, topLeft = Offset(right + 6, py - pt.size.height / 2f))
        val dt = com.terminalwidget.core.I18n.dates(if (tf.intraday) "EE dd.MM. HH:mm" else "EE dd.MM.yyyy")
            .format(Instant.ofEpochSecond(b.time).atZone(zone))
        val tt = tm.measure(dt, tagStyle)
        val tx0 = (px - tt.size.width / 2f).coerceIn(left, right - tt.size.width)
        drawRect(TwColors.Text, Offset(tx0 - 3, size.height - padBot + 1), Size(tt.size.width + 6f, tt.size.height + 2f))
        drawText(tt, topLeft = Offset(tx0, size.height - padBot + 2))
        // read-out (O/H/L/C, change, volume, RSI)
        val chg = (b.close - m.basePrice) / m.basePrice * 100
        val parts = buildList {
            add("O ${Fmt.price(c.open)}  H ${Fmt.price(c.high)}  L ${Fmt.price(c.low)}  C ${Fmt.price(c.close)}")
            add(Fmt.pct(chg) + (if (b.volume > 0) "  Vol ${Fmt.compact(b.volume)}" else "") +
                (m.rsi[i].takeUnless { it.isNaN() }?.let { "  RSI ${Fmt.number(it, 1)}" } ?: "") +
                (if (showMacd) m.macd[i].takeUnless { it.isNaN() }?.let { "  MACD ${Fmt.number(it, 2)}" } ?: "" else "") + if (b.ext) "  ext" else "")
            cmp.forEach { (sym, _, pct) -> pct.getOrNull(i)?.takeUnless { it.isNaN() }?.let { add("$sym ${Fmt.pct(it, 1)}") } }
        }
        val hud = tm.measure(parts.joinToString("\n"), axisStyle.copy(color = TwColors.Text))
        val hx = if (px < left + plotW / 2) right - hud.size.width - 8 else left + 6
        drawRoundRect(TwColors.Header.copy(alpha = 238 / 255f), Offset(hx - 4, top + 18.dp.toPx()), Size(hud.size.width + 8f, hud.size.height + 6f), CornerRadius(4f))
        drawText(hud, topLeft = Offset(hx, top + 18.dp.toPx() + 3))
    }
}

/** An own buy or sell in the chart: trade date, side, price in the chart currency (null = other currency). */
data class TradeMark(val date: java.time.LocalDate, val buy: Boolean, val price: Double?)

private val MACD_LINE get() = TwColors.Sky
private val MACD_SIGNAL get() = TwColors.Warn
private val DRAW_COLOR get() = TwColors.Pink

private val COMPARE_COLORS get() = listOf(TwColors.Warn, TwColors.Sky, TwColors.Violet)

private fun timeFormat(tf: Timeframe): DateTimeFormatter = com.terminalwidget.core.I18n.dates(
    when (tf) {
        Timeframe.D1 -> "HH:mm"
        Timeframe.D5 -> "EE HH:mm"
        Timeframe.M1, Timeframe.M3 -> "dd.MM."
        Timeframe.M6, Timeframe.Y1, Timeframe.Y2, Timeframe.Y3 -> "MMM yy"
        Timeframe.Y5 -> "yyyy"
    },
)

private fun DrawScope.drawSeries(
    v: DoubleArray, x: (Int) -> Float, y: (Double) -> Float, color: Color, width: Float, effect: PathEffect? = null,
) {
    val path = Path()
    var open = false
    for (i in v.indices) {
        if (v[i].isNaN()) { open = false; continue }
        if (!open) { path.moveTo(x(i), y(v[i])); open = true } else path.lineTo(x(i), y(v[i]))
    }
    drawPath(path, color, style = Stroke(width = width.dp.toPx() * 0.8f, pathEffect = effect, join = StrokeJoin.Round))
}

/**
 * Large area chart for headline values (depot, home card): smooth line, soft gradient,
 * dotted start line. Touch and drag to scrub; [onScrub] gets the index under the finger (null on release).
 */
@Composable
fun HeroChart(values: List<Double>, color: Color, modifier: Modifier = Modifier, onScrub: ((Int?) -> Unit)? = null) {
    var at by remember { mutableStateOf<Int?>(null) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Canvas(
        modifier.drawIn(values.size > 1, 800).pointerInput(values, onScrub) {
            if (onScrub == null || values.size < 2) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                fun idx(x: Float) = ((x / size.width) * (values.size - 1)).toInt().coerceIn(0, values.size - 1)
                var last = idx(down.position.x)
                at = last; onScrub(last)
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull() ?: break
                    if (!ch.pressed) break
                    val i = idx(ch.position.x)
                    if (i != last) {
                        last = i; at = i; onScrub(i)
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    }
                    if (ch.positionChange().x != 0f) ch.consume()
                }
                at = null; onScrub(null)
            }
        },
    ) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val pad = 10.dp.toPx()
        val padX = 10.dp.toPx()
        fun x(i: Int) = padX + (size.width - 2 * padX) * i / (values.size - 1)
        fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - min) / span)).toFloat()
        val y0 = y(values.first())
        drawLine(TwColors.Faint.copy(alpha = 0.5f), Offset(0f, y0), Offset(size.width, y0), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 5.dp.toPx())), cap = StrokeCap.Round)
        // smooth path (cubic between midpoints)
        val path = Path()
        path.moveTo(x(0), y(values[0]))
        for (i in 1 until values.size) {
            val px = x(i - 1); val py = y(values[i - 1]); val cx = x(i); val cy = y(values[i])
            val mx = (px + cx) / 2
            path.cubicTo(mx, py, mx, cy, cx, cy)
        }
        val area = Path().apply { addPath(path); lineTo(x(values.size - 1), size.height); lineTo(x(0), size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.0f))))
        drawPath(path, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val i = at ?: (values.size - 1)
        val px = x(i); val py = y(values[i])
        if (at != null) drawLine(TwColors.Text.copy(alpha = 0.35f), Offset(px, 0f), Offset(px, size.height), 1.dp.toPx())
        drawCircle(color.copy(alpha = 0.25f), 8.dp.toPx(), Offset(px, py))
        drawCircle(color, 4.dp.toPx(), Offset(px, py))
        drawCircle(TwColors.Bg, 1.6.dp.toPx(), Offset(px, py))
    }
}
