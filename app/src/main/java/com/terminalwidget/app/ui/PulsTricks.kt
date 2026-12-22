package com.terminalwidget.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.core.PulsMood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * What Puls does after a tap: every figure has a trick of its own, and the day decides how it goes.
 * A strong day gives the full show, a calm one wakes the figure up first, and on a bad day it takes a deep breath
 * and tries a small version, with a smile at the end.
 */
internal object PulsTrick {
    /** seconds before the trick: waking up or a deep breath */
    private fun lead(mood: PulsMood) = when (mood) { PulsMood.DOZE -> 0.7f; PulsMood.SHIVER -> 1.2f; else -> 0f }
    private fun trick(figure: PulsFigure) = when (figure) { PulsFigure.COMET -> 2.1f; PulsFigure.ROBOT -> 2.6f; PulsFigure.ROCKET -> 2.85f }
    /** slower when tired */
    private fun pace(mood: PulsMood) = when (mood) { PulsMood.DANCE -> 1f; PulsMood.HAPPY -> 0.95f; PulsMood.NERVOUS -> 0.9f; else -> 0.8f }
    /** how far it goes, 1 = the full show, which the crazy setting always gets */
    private fun reach(mood: PulsMood) = if (Display.style.play == Playfulness.CRAZY) 1f else when (mood) { PulsMood.DANCE -> 1f; PulsMood.HAPPY -> 0.85f; PulsMood.NERVOUS -> 0.6f; else -> 0.5f }

    /** Length in seconds. */
    fun length(figure: PulsFigure, mood: PulsMood) = lead(mood) + trick(figure) / pace(mood)

    /** Draws the trick [t] seconds after the tap on a field of 120 x 96. */
    fun DrawScope.draw(figure: PulsFigure, mood: PulsMood, t: Float) {
        val unit = size.width / 120f
        withTransform({ scale(unit, unit, Offset.Zero) }) {
            val lead = lead(mood)
            if (t < lead) {
                val p = t / lead
                if (mood == PulsMood.DOZE) around(60f, 90f, y = -hump(p * 1.6f) * 12f) { pose(figure, if (p < 0.15f) mood else PulsMood.NERVOUS) }
                else { val b = 1f + 0.13f * hump(p); around(60f, 80f, sx = b, sy = b) { pose(figure, if (p < 0.3f) mood else PulsMood.DOZE) } }
                return@withTransform
            }
            val s = (t - lead) * pace(mood)
            val length = trick(figure)
            // the face shows the day at first and a smile once it is under way
            val face = when { mood == PulsMood.DANCE -> mood; mood == PulsMood.NERVOUS && s < 0.8f -> mood; else -> PulsMood.HAPPY }
            when (figure) {
                PulsFigure.COMET -> cometLoop(mood, face, s, length, reach(mood))
                PulsFigure.ROBOT -> robotDance(mood, face, s, length, reach(mood))
                PulsFigure.ROCKET -> rocketFlight(mood, face, s, length, reach(mood))
            }
        }
    }
}

private val Still = PulsMotion(0f, false)

private fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun mix(a: Float, b: Float, p: Float) = a + (b - a) * p
/** slow, fast, slow */
private fun swing(p: Float) = if (p < 0.5f) 4 * p * p * p else 1 - (-2 * p + 2).let { it * it * it } / 2
private fun land(p: Float) = 1 - (1 - p).let { it * it * it }
/** 0, 1, 0 */
private fun hump(p: Float) = sin(PI.toFloat() * p.coerceIn(0f, 1f))
/** quivers after a landing: how much wider than high */
private fun jelly(t: Float, amount: Float) = if (t < 0) 0f else amount * exp(-t * 7) * cos(t * 26)

private inline fun DrawScope.around(px: Float, py: Float, x: Float = 0f, y: Float = 0f, turn: Float = 0f, sx: Float = 1f, sy: Float = 1f, block: DrawScope.() -> Unit) =
    withTransform({ translate(px + x, py + y); rotate(turn, Offset.Zero); scale(sx, sy, Offset.Zero); translate(-px, -py) }) { block() }

private fun DrawScope.pose(figure: PulsFigure, mood: PulsMood) = figureAt(figure, mood, Still)

/** The comet leaves its curve and flies loops: two on a strong day, otherwise one, smaller the worse the day. */
private fun DrawScope.cometLoop(mood: PulsMood, face: PulsMood, t: Float, length: Float, big: Float) {
    val curve = cometCurve(mood)
    val x0 = curve[curve.size - 2]; val y0 = curve.last()
    val cx = 60f; val cy = 48f
    val r0 = hypot(x0 - cx, y0 - cy); val a0 = atan2(y0 - cy, x0 - cx)
    val turns = if (mood == PulsMood.DANCE) 2 else 1
    fun at(s: Float): Offset {
        val p = swing(part(s, 0.22f, 1.75f))
        val a = a0 - p * turns * 2 * PI.toFloat()
        val r = r0 + hump(p) * (46f * big - r0 * 0.6f)
        val back = hump(part(s, 0f, 0.3f)) * 7f // a step back before it takes off
        return Offset(cx + cos(a) * r - back, cy + sin(a) * r + back * 0.6f)
    }
    val fade = maxOf(1 - part(t, 0.15f, 0.4f), part(t, 1.75f, length))
    if (fade > 0f) cometTrail(curve, fade)
    val tail = 0.42f * hump(part(t, 0.2f, 1.9f))
    val color = if (Display.light) Color(0xFFE08A00) else Color(0xFFFBBF24)
    if (tail > 0f) for (i in 24 downTo 1) {
        val from = at((t - tail * i / 24).coerceAtLeast(0.2f)); val to = at((t - tail * (i - 1) / 24).coerceAtLeast(0.2f))
        drawLine(color.copy(alpha = (1 - i / 24f) * 0.75f), from, to, mix(16f, 2f, i / 24f), StrokeCap.Round)
    }
    val j = jelly(t - 1.75f, 0.16f)
    val p = at(t)
    around(p.x, p.y, sx = 1 + j, sy = 1 - j) { cometHead(p.x, p.y, if (t > length - 0.12f) mood else face, Still) }
}

/** The robot steps from side to side with its arms out, turns round once and strikes a pose. */
private fun DrawScope.robotDance(mood: PulsMood, face: PulsMood, t: Float, length: Float, big: Float) {
    val beat = t / 0.42f
    val on = minOf(1f, t / 0.2f, (length - t) / 0.3f).coerceAtLeast(0f)
    val side = sin(beat * PI.toFloat()) * on
    val turn = part(t, 1.26f, 1.86f)
    val spinning = turn > 0f && turn < 1f && big > 0.55f
    val wide = if (spinning) cos(swing(turn) * 2 * PI.toFloat()) else 1f
    val finish = part(t, 1.9f, 2.05f) * (1 - part(t, length - 0.25f, length))
    val sway = sin(beat * 2 * PI.toFloat()) * on
    val lift = (abs(side) * 7f + (if (spinning) hump(turn) * 12f else 0f)) * big
    val left = mix(mix(-40f, 45f * side, on), 52f, finish); val right = mix(mix(40f, 45f * side, on), -52f, finish)
    around(60f, 91f, side * 13f * big, -lift, side * 9f * (1 - finish) * big, if (abs(wide) < 0.06f) 0.06f else abs(wide), 1 + sway * 0.05f) {
        robotIn(if (t > length - 0.12f) mood else face, if (spinning) 8f else left, if (spinning) -8f else right, side, wide < 0f, abs(sway) * 1.6f)
    }
}

/** The rocket stands up, takes off and comes back down on its flame. On a weaker day it only hops. */
private fun DrawScope.rocketFlight(mood: PulsMood, face: PulsMood, t: Float, length: Float, big: Float) {
    val (x0, y0, a0) = rocketRest(mood)
    val up = if (t < 2.45f) swing(part(t, 0f, 0.38f)) else 1 - swing(part(t, 2.45f, length))
    val go = part(t, 0.5f, 1.15f).let { it * it * it }
    val far = (if (t < 1.4f) go else 1 - land(part(t, 1.4f, 2.2f))) * if (big > 0.8f) 1f else big * 0.7f
    val ground = 57f
    for ((start, size) in listOf(0.42f to 1f, 1.98f to 0.8f)) {
        val q = (t - start) / 0.95f
        if (q > 0f && q < 1f) for (i in -3..3) drawCircle(if (Display.light) Color(0xFF93A5BD) else Color(0xFFAFBED1),
            (4 + land(q) * 7) * size, Offset(60f + i * (5 + land(q) * 12), 88f - abs(i % 2) * 3 - q * 5), alpha = (1 - q) * 0.55f)
    }
    if (far > 0.97f) { twinkle(84f, -4f, 4f + 2f * sin((t - 1.15f) * 12)); return }
    val shake = if (t > 0.3f && t < 0.6f) sin(t * 90) * 1.2f else 0f
    val x = mix(x0, 60f, up) + far * 24 - sin(far * PI.toFloat()) * 10 + shake
    val y = mix(y0, ground, up) - far * 61
    val j = jelly(t - 2.14f, 0.2f)
    val burn = when {
        t < 0.3f -> 0.3f
        t < 1.4f -> 1.35f + 0.25f * sin(t * 60)
        t < 2.15f -> (1f + 0.2f * sin(t * 60)) * (1 - part(t, 2f, 2.15f))
        else -> 0f
    }
    around(x, y, sx = 1 + j, sy = 1 - j) {
        rocketAt(x, y, mix(a0, 0f, up) + hump(far) * (if (t < 1.4f) 14 else -10), if (t > length - 0.12f) mood else face, burn.coerceAtLeast(0f), 0.95f * (1 - far * 0.9f))
    }
}
