package com.terminalwidget.app.ui

import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsMood
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Change of the day in percent: of the depot, without one the average of the watchlist. */
internal fun AppState.dayChange(): Double? = PulsMood.change(
    summary.dayPct.takeIf { positions.isNotEmpty() }, watchlist.map { quotes[it]?.changePct },
)

internal fun AppState.pulsMood(): PulsMood = PulsMood.of(dayChange())

/** The mascot, unless it is switched off in the settings. */
@Composable
internal fun PulsOf(state: AppState, modifier: Modifier = Modifier, width: Dp = 84.dp) {
    if (Display.style.puls) Puls(remember(state.summary, state.watchlist, state.quotes) { state.pulsMood() }, modifier, width)
}

internal const val PULS_MOVE = 9f
/** Pause between two dances in ms. */
private val rest get() = when (Display.style.play) { Playfulness.SUBTLE -> 40_000L; Playfulness.CLEAR -> 14_000L; Playfulness.CRAZY -> 5_000L }
private const val SPIN = 0.7f

/**
 * "Puls", drawn as the [figure] chosen in the settings.
 * It moves for a few seconds, then rests, so an open page does not draw all the time. The control for the fun sets how
 * far it moves and how long it rests; at the top end a tap makes it spin. Nothing moves when
 * animations are switched off in Android.
 */
@Composable
internal fun Puls(mood: PulsMood, modifier: Modifier = Modifier, width: Dp = 84.dp, figure: PulsFigure = Display.style.figure) {
    var time by remember { mutableFloatStateOf(0f) }
    var taps by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(mood, taps) {
        time = 0f
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) {
            val start = withInfiniteAnimationFrameNanos { it }
            do { time = (withInfiniteAnimationFrameNanos { it } - start) / 1e9f } while (time < PULS_MOVE)
            time = 0f
            delay(rest)
        }
    }
    Canvas(
        modifier.width(width).height(width * figure.ratio).named(mood.label).graphicsLayer {
            if (taps > 0 && time in 0.001f..SPIN && Display.style.play == Playfulness.CRAZY) rotationZ = 360f * FastOutSlowInEasing.transform(time / SPIN)
        }.pointerInput(Unit) {
            detectTapGestures { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); taps++ }
        },
    ) { puls(figure, mood, PulsMotion(time, hop = taps > 0)) }
}

/** The figure at rest, without a name of its own, for the choice in the settings. */
@Composable
internal fun PulsStill(figure: PulsFigure, width: Dp) =
    Canvas(Modifier.width(width).height(width * figure.ratio)) { puls(figure, PulsMood.DANCE, PulsMotion(0f, false)) }

private fun DrawScope.puls(figure: PulsFigure, mood: PulsMood, motion: PulsMotion) =
    if (figure == PulsFigure.LINE) pulsLine(mood, motion) else pulsFigure(figure, mood, motion)

private val Gold = listOf(Color(0xFFD97706), Color(0xFFFBBF24), Color(0xFFFDE68A))
private val GoldOnLight = listOf(Color(0xFFB45309), Color(0xFFD97706), Color(0xFFF59E0B))

/**
 * The line of the app icon with a face, on a field of 100 x 64. The two spikes carry the eyes, the dip between
 * them is the mouth.
 */
private fun DrawScope.pulsLine(mood: PulsMood, m: PulsMotion) {
    val t = m.t
    val live = m.live
    val jump = m.jump
    fun wave(hz: Float, shift: Float = 0f) = m.wave(hz, shift)
    var dx = 0f
    var dy = -jump
    var tilt = 0f
    var armLeft = 0f
    var armRight = 0f
    var eyes = 24f       // height of the spikes
    var dip = 46f        // how deep the mouth hangs
    when (mood) {
        PulsMood.DANCE -> { dy -= abs(wave(1.1f)) * 5f; tilt = wave(0.55f) * 7f; armLeft = -11f + wave(1.1f) * 8f; armRight = -11f - wave(1.1f) * 8f; dip = 49f }
        PulsMood.HAPPY -> { dy -= wave(0.5f) * 1.2f; armLeft = -3f + wave(0.5f) * 3f; armRight = -3f + wave(0.5f, 0.3f) * 3f; dip = 47f }
        PulsMood.DOZE -> { eyes = 31f - wave(0.28f) * 1.6f; dip = 41f; dy = 3f - jump }
        PulsMood.NERVOUS -> { dx = wave(2.2f) * 0.7f; eyes = 26f }
        PulsMood.SHIVER -> { dx = wave(9f) * 1.3f; tilt = wave(7f) * 1.2f; armLeft = 4f + wave(8f) * 1.5f; armRight = 4f - wave(8f) * 1.5f; eyes = 27f }
    }
    val unit = size.width / 100f
    withTransform({
        scale(unit, unit, Offset.Zero)
        translate(dx, dy)
        rotate(tilt, Offset(50f, 46f))
    }) {
        val line = Path().apply {
            moveTo(5f, 46f + armLeft)
            quadraticTo(16f, 47f, 24f, 46f)
            lineTo(35f, eyes)
            if (mood == PulsMood.NERVOUS || mood == PulsMood.SHIVER) {
                // a trembling mouth
                val bite = if (mood == PulsMood.SHIVER) 5f else 3f
                lineTo(41f, 42f)
                lineTo(45.5f, 42f - bite); lineTo(50f, 42f + bite); lineTo(54.5f, 42f - bite)
                lineTo(59f, 42f)
            } else cubicTo(39f, dip + 3f, 61f, dip + 3f, 65f, eyes)
            lineTo(65f, eyes)
            lineTo(76f, 46f)
            quadraticTo(84f, 47f, 95f, 46f + armRight)
        }
        drawPath(line, Brush.linearGradient(if (Display.light) GoldOnLight else Gold, Offset(0f, 40f), Offset(100f, 40f)),
            style = Stroke(5.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val blink = t > 0f && (t % 3.1f) in 1.4f..1.52f
        for (x in listOf(35f, 65f)) eye(mood, x, eyes - 2f, blink, wave(0.35f))
        if (mood == PulsMood.DOZE) for (i in 0..1) {
            // two small z rise while it sleeps
            val rise = if (live > 0) ((t * 0.3f + i * 0.5f) % 1f) else i * 0.5f + 0.2f
            zed(76f + i * 6f + rise * 5f, 26f - rise * 18f, 3f + rise * 3f, (1f - rise).coerceIn(0f, 1f) * 0.8f + 0.1f)
        }
        if (mood == PulsMood.SHIVER) drawOval(TwColors.Sky, Offset(77f, 19f + abs(wave(0.8f)) * 4f), Size(4f, 6.5f))
    }
}

private val Ink = Color(0xFF17202E)

private fun DrawScope.eye(mood: PulsMood, x: Float, y: Float, blink: Boolean, look: Float) {
    if (mood == PulsMood.DOZE || blink) {
        drawCircle(Color.White, 8f, Offset(x, y))
        drawArc(Ink, 20f, 140f, false, Offset(x - 4.5f, y - 4f), Size(9f, 7f), style = Stroke(1.8f, cap = StrokeCap.Round))
    } else {
        val wide = mood == PulsMood.SHIVER || mood == PulsMood.NERVOUS
        drawCircle(Color.White, if (mood == PulsMood.SHIVER) 9f else 8f, Offset(x, y))
        if (mood == PulsMood.DANCE) {
            // eyes squeezed with joy
            drawArc(Ink, 200f, 140f, false, Offset(x - 4.5f, y - 2.5f), Size(9f, 8f), style = Stroke(2f, cap = StrokeCap.Round))
        } else {
            val at = Offset(x + look * 2f + if (wide) 0f else 0.6f, y + if (wide) 0f else 0.4f)
            drawCircle(Ink, if (wide) 2.4f else 4f, at)
            if (!wide) drawCircle(Color.White, 1.3f, at + Offset(1.3f, -1.4f))
        }
    }
    drawCircle(Ink.copy(alpha = 0.35f), 8f + if (mood == PulsMood.SHIVER) 1f else 0f, Offset(x, y), style = Stroke(0.9f))
}

private fun DrawScope.zed(x: Float, y: Float, s: Float, alpha: Float) {
    val z = Path().apply { moveTo(x, y); lineTo(x + s, y); lineTo(x, y + s * cos(0.3f)); lineTo(x + s, y + s * cos(0.3f)) }
    drawPath(z, TwColors.Muted.copy(alpha = alpha), style = Stroke(1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
