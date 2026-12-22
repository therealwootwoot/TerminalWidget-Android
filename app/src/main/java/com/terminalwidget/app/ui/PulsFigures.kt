package com.terminalwidget.app.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsMood
import com.terminalwidget.core.PulsMood.DANCE
import com.terminalwidget.core.PulsMood.DOZE
import com.terminalwidget.core.PulsMood.HAPPY
import com.terminalwidget.core.PulsMood.NERVOUS
import com.terminalwidget.core.PulsMood.SHIVER
import com.terminalwidget.core.PulsFigure
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Where the movement stands. [t]: seconds since it began, 0 at rest. */
internal class PulsMotion(val t: Float, hop: Boolean) {
    // fades in and out, so it never jumps into or out of its resting pose
    val live = if (t <= 0f) 0f else minOf(1f, t / 0.4f, (PULS_MOVE - t).coerceAtLeast(0f) / 0.6f)
    /** Height of the jump after a tap. */
    val jump = if (hop && t < 0.6f) abs(sin(t / 0.6f * PI.toFloat())) * 9f else 0f
    private val strength = when (Display.style.play) { Playfulness.SUBTLE -> 0.5f; Playfulness.CLEAR -> 1f; Playfulness.CRAZY -> 1.4f }
    fun wave(hz: Float, shift: Float = 0f) = live * strength * sin((t * hz + shift) * 2 * PI.toFloat())
}

private val Ink = Color(0xFF17202E)
private val Smoke = Color(0xFFAFBED1)
private val Yellow = Color(0xFFFDE68A)
private val Orange = Color(0xFFF97316)
private val spark get() = if (Display.light) Color(0xFFE08A00) else Yellow
private val trailUp get() = if (Display.light) listOf(Color(0x00B45309), Color(0xFFD97706), Color(0xFFF59E0B))
    else listOf(Color(0x00D97706), Color(0xFFF59E0B), Yellow)
private val trailDown = listOf(Color(0x00E23B55), Color(0xFFFF5C74), Color(0xFFFF8E9D))

/** Fixed shapes are parsed once. Only the drawing on the main thread uses them. */
private val shapes = HashMap<String, Path>()
private fun shape(d: String) = shapes.getOrPut(d) { PathParser().parsePathString(d).toPath() }

private fun DrawScope.line(d: String, color: Color, width: Float, alpha: Float = 1f) =
    drawPath(shape(d), color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
private fun DrawScope.fill(d: String, color: Color) = drawPath(shape(d), color)

private inline fun DrawScope.placed(x: Float, y: Float, angle: Float = 0f, scale: Float = 1f, block: DrawScope.() -> Unit) =
    withTransform({ translate(x, y); rotate(angle, Offset.Zero); scale(scale, scale, Offset.Zero) }) { block() }

/** A curve through [points] (x, y, x, y, …). [sway] moves the corners up and down, the last one stays with the figure. */
private fun DrawScope.trail(points: FloatArray, colors: List<Color>, width: Float, sway: (Int) -> Float) {
    val last = points.size / 2 - 1
    val path = Path().apply {
        for (i in 0..last) {
            val y = points[i * 2 + 1] + if (i == last) 0f else sway(i)
            if (i == 0) moveTo(points[0], y) else lineTo(points[i * 2], y)
        }
    }
    drawPath(path, Brush.horizontalGradient(colors, points[0], points[last * 2]),
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.star(x: Float, y: Float, r: Float = 3f, twinkle: Float = 0f) {
    val s = r * (1f + 0.35f * twinkle)
    drawLine(spark, Offset(x - s, y), Offset(x + s, y), 1.8f, StrokeCap.Round)
    drawLine(spark, Offset(x, y - s), Offset(x, y + s), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drop(x: Float, y: Float, m: PulsMotion) =
    placed(x, y + abs(m.wave(0.8f)) * 4f) { fill("M0 0q5 7 0 10q-5 -3 0 -10z", TwColors.Sky) }

/** Two small z rise while it sleeps. */
private fun DrawScope.zeds(x: Float, y: Float, m: PulsMotion) {
    for (i in 0..1) {
        val rise = if (m.live > 0f) (m.t * 0.3f + i * 0.5f) % 1f else i * 0.5f + 0.2f
        placed(x + rise * 13f, y - rise * 18f, scale = 0.8f + rise * 0.6f) {
            line("M0 0h6l-6 6h6", TwColors.Muted, 1.8f, (1f - rise).coerceIn(0f, 1f) * 0.8f + 0.1f)
        }
    }
}

/** Eyes [gap] left and right of the middle and a mouth below. [ink] draws the lines, [white] the open eyes. */
private fun DrawScope.face(mood: PulsMood, gap: Float, ink: Color, white: Color, m: PulsMotion) {
    val blink = m.t > 0f && (m.t % 3.1f) in 1.4f..1.52f
    for (side in listOf(-gap, gap)) placed(side, 0f) {
        when {
            mood == DANCE -> line("M-4 1.5q4 -6 8 0", ink, 2.6f)
            mood == DOZE || blink -> line("M-4 0q4 4 8 0", ink, 2.4f)
            mood == HAPPY -> drawCircle(ink, 3f, Offset(m.wave(0.35f), 0f))
            else -> {
                drawCircle(white, if (mood == SHIVER) 5.2f else 4.6f, Offset.Zero)
                drawCircle(Ink, 2f, Offset(m.wave(0.5f) * 1.2f, 0f))
            }
        }
    }
    when (mood) {
        DANCE -> { fill("M-7 7h14q-1 9 -7 9t-7 -9z", ink); fill("M-3.5 13.6q3.5 -3.5 7 0q-3.5 3.6 -7 0z", Color(0xFFF87171)) }
        HAPPY -> line("M-5.5 7.500q5.500 6 11 0", ink, 2.4f)
        DOZE -> line("M-3 9q3 2.500 6 0", ink, 2.2f)
        NERVOUS -> line("M-5 10q2.500 -3 5 0t5 0", ink, 2.2f)
        SHIVER -> line("M-8 11l4 -3l4 3l4 -3l4 3", ink, 2.3f)
    }
}

/** Draws on a field of 120 x 96. */
internal fun DrawScope.pulsFigure(figure: PulsFigure, mood: PulsMood, m: PulsMotion, extreme: Boolean = false) {
    val unit = size.width / 120f
    withTransform({ scale(unit, unit, Offset.Zero) }) {
        if (extreme) {
            if (mood == DANCE) {
                val rise = m.wave(1.4f) * 2f
                placed(0f, rise) { line("M8 32l11 -12 11 12M8 20l11 -12 11 12", spark, 4f) }
            } else {
                placed(m.wave(4f), 0f) { line("M12 56v17m0 9v1M24 50v20m0 10v1", Color(0xFFE23B55), 5f) }
            }
        }
        figureAt(figure, mood, m)
    }
}

internal fun DrawScope.figureAt(figure: PulsFigure, mood: PulsMood, m: PulsMotion) = when (figure) {
    PulsFigure.ROBOT -> robot(mood, m)
    PulsFigure.ROCKET -> rocket(mood, m)
    PulsFigure.COMET -> comet(mood, m)
}

internal fun DrawScope.robotIn(mood: PulsMood, left: Float, right: Float, step: Float, back: Boolean, lamp: Float) = robot(mood, PulsMotion(0f, false), Act(left, right, step, back, lamp))

/** Where the rocket hovers on such a day: x, y and its angle. */
internal fun rocketRest(mood: PulsMood) = when (mood) {
    DANCE -> Triple(82f, 38f, 45f); HAPPY -> Triple(80f, 48f, 62f); DOZE -> Triple(60f, 53f, -8f); NERVOUS -> Triple(80f, 54f, 110f); SHIVER -> Triple(83f, 58f, 135f)
}

internal fun DrawScope.rocketAt(x: Float, y: Float, angle: Float, mood: PulsMood, flame: Float, scale: Float) = ship(x, y, angle, mood, 0f, flame, PulsMotion(0f, false), scale)

internal fun DrawScope.twinkle(x: Float, y: Float, r: Float) = star(x, y, r)

/** The curve the comet rides on, as x, y, x, y, …; the head sits at its end. */
internal fun cometCurve(mood: PulsMood) = when (mood) {
    DANCE -> floatArrayOf(8f, 82f, 26f, 70f, 38f, 76f, 56f, 48f, 66f, 56f, 86f, 28f)
    HAPPY -> floatArrayOf(8f, 76f, 26f, 66f, 38f, 71f, 54f, 55f, 64f, 60f, 86f, 44f)
    DOZE -> floatArrayOf(8f, 72f, 34f, 72f, 40f, 64f, 47f, 78f, 52f, 72f, 86f, 68f)
    NERVOUS -> floatArrayOf(8f, 36f, 24f, 47f, 34f, 41f, 50f, 58f, 60f, 52f, 86f, 66f)
    SHIVER -> floatArrayOf(8f, 24f, 22f, 40f, 30f, 30f, 42f, 56f, 52f, 44f, 64f, 72f, 72f, 60f, 86f, 72f)
}

internal fun DrawScope.cometTrail(curve: FloatArray, alpha: Float) = trail(curve, trailUp.map { it.copy(alpha = it.alpha * alpha) }, 6f) { 0f }

internal fun DrawScope.cometHead(x: Float, y: Float, mood: PulsMood, m: PulsMotion) {
    drawCircle(Color(0xFFFBBF24), 24f + m.wave(0.6f), Offset(x, y), alpha = 0.16f)
    ball(x, y, 18.5f)
    placed(x, y - 2.5f, if (mood == DANCE) m.wave(0.55f) * 8f else 0f, 0.82f) { face(mood, 8.5f, Ink, Color.White, m) }
}

private fun DrawScope.comet(mood: PulsMood, m: PulsMotion) {
    val curve = cometCurve(mood)
    val x = curve[curve.size - 2]
    val y = curve.last()
    val dx = when (mood) { SHIVER -> m.wave(9f) * 1.2f; NERVOUS -> m.wave(2.2f) * 0.7f; else -> 0f }
    val dy = -m.jump + when (mood) { DANCE -> -abs(m.wave(1.1f)) * 5f; HAPPY -> m.wave(0.5f) * 1.8f; DOZE -> m.wave(0.28f); else -> 0f }
    placed(dx, dy) {
        trail(curve, trailUp, 6f) { i -> if (mood == DOZE) 0f else m.wave(if (mood == SHIVER) 4f else 1.1f, i * 0.22f) * 2.2f }
        cometHead(x, y, mood, m)
        if (mood == DANCE) { star(106f, 12f, 4f, m.wave(0.9f)); star(58f, 21f, 3f, m.wave(0.9f, 0.5f)) }
        if (mood == DOZE) zeds(98f, 42f, m)
        if (mood == SHIVER) drop(108f, 44f, m)
    }
}

private fun DrawScope.ball(x: Float, y: Float, r: Float) = drawCircle(
    Brush.radialGradient(0f to Color(0xFFFEF3C7), 0.35f to Color(0xFFFCD34D), 1f to Color(0xFFD97706),
        center = Offset(x - 0.24f * r, y - 0.4f * r), radius = 1.6f * r), r, Offset(x, y))

/** Pose of the robot in its dance: angles of both arms, which foot is up (-1 to 1), and whether its back is turned. */
private class Act(val left: Float, val right: Float, val step: Float, val back: Boolean, val lamp: Float)

private fun DrawScope.robot(mood: PulsMood, m: PulsMotion, act: Act? = null) {
    val glow = when (mood) {
        DANCE, HAPPY -> Color(0xFF5EEAD4)
        DOZE -> Color(0xFF7C93AE)
        NERVOUS -> Color(0xFFFBBF24)
        SHIVER -> Color(0xFFFF7487)
    }
    val lamp = if (Display.light && (mood == DANCE || mood == HAPPY)) Color(0xFF14A08C) else glow
    val shell = if (Display.light) Color(0xFFA9B8CC) else Color(0xFFDCE5F0)
    val limbs = if (Display.light) Color(0xFF8495AD) else Color(0xFF9FB1C7)
    val dx = when (mood) { SHIVER -> m.wave(9f) * 1.3f; NERVOUS -> m.wave(2.2f) * 0.7f; else -> 0f }
    val dy = -m.jump - if (mood == DANCE) abs(m.wave(1.1f)) * 4f else 0f
    val tilt = if (act != null) 0f else when (mood) { DANCE -> 5f + m.wave(0.55f) * 7f; HAPPY -> m.wave(0.4f) * 2f; else -> 0f }
    withTransform({ translate(dx, dy); rotate(tilt, Offset(60f, 80f)) }) {
        // the arms hang at the shoulders (34, 72) and (86, 72), the right one mirrors the left one
        val arm = when (mood) {
            DANCE -> "M0 0L-14 -16"
            HAPPY -> "M0 0L-10 7"
            DOZE -> "M2 0L-4 12"
            NERVOUS -> "M2 0L-6 6L0 13"
            SHIVER -> "M0 0L-10 2L-6 -10"
        }
        val swing = when (mood) { DANCE -> m.wave(1.1f) * 18f; HAPPY -> m.wave(0.5f) * 8f; SHIVER -> m.wave(8f) * 4f; else -> 0f }
        if (act != null) {
            placed(34f, 72f, act.left) { line("M0 0L-19 0", limbs, 5f) }
            placed(86f, 72f, act.right) { line("M0 0L19 0", limbs, 5f) }
        } else placed(34f, 72f, swing) { line(arm, limbs, 5f) }
        // a happy robot waves with one hand
        if (act != null) Unit
        else if (mood == HAPPY) placed(86f, 72f, m.wave(1.2f) * 14f) { line("M0 0L14 -14", limbs, 5f) }
        else withTransform({ translate(86f, 72f); scale(-1f, 1f, Offset.Zero); rotate(if (mood == DANCE) -swing else swing, Offset.Zero) }) { line(arm, limbs, 5f) }
        if (act == null) line("M50 84v7M70 84v7", limbs, 6f)
        else {
            drawLine(limbs, Offset(50f, 84f), Offset(50f, 91f - act.step.coerceAtLeast(0f) * 5f), 6f, StrokeCap.Round)
            drawLine(limbs, Offset(70f, 84f), Offset(70f, 91f + act.step.coerceAtMost(0f) * 5f), 6f, StrokeCap.Round)
        }
        drawRoundRect(limbs, Offset(42f, 66f), Size(36f, 20f), CornerRadius(7f))
        line(if (mood == DOZE) "M60 22Q62 14 70 15" else "M60 22V11", limbs, 3.2f)
        drawCircle(lamp, 4.4f + m.wave(1f) * 0.5f + (act?.lamp ?: 0f), if (mood == DOZE) Offset(71f, 16f) else Offset(60f, 9f))
        drawRoundRect(shell, Offset(28f, 20f), Size(64f, 48f), CornerRadius(14f))
        if (act?.back == true) { line("M52 36h16M52 43h16M52 50h16", limbs, 2.6f); return@withTransform }
        drawRoundRect(Color(0xFF0B1626), Offset(34f, 26f), Size(52f, 36f), CornerRadius(9f))
        val blink = m.t > 0f && (m.t % 3.1f) in 1.4f..1.52f
        for (x in listOf(49f, 71f)) when {
            mood == DANCE -> placed(x, 40f) { line("M-5 0q5 -7 10 0", glow, 3f) }
            mood == DOZE || blink -> placed(x, 39f) { line("M-5 0h10", glow, 3f) }
            else -> drawRoundRect(glow, Offset(x - 4f + m.wave(0.35f), if (mood == HAPPY) 34f else 33f), Size(8f, if (mood == HAPPY) 7f else 9f), CornerRadius(if (mood == HAPPY) 3.5f else 2.5f))
        }
        val beat = when (mood) {
            DANCE -> floatArrayOf(38f, 0f, 46f, 0f, 50f, -6f, 55f, 4f, 59f, -11f, 63f, 0f, 82f, 0f)
            HAPPY -> floatArrayOf(38f, 0f, 48f, 0f, 52f, -5f, 57f, 3f, 61f, -7f, 65f, 0f, 82f, 0f)
            DOZE -> floatArrayOf(38f, 0f, 52f, 0f, 55f, -3f, 58f, 3f, 61f, 0f, 82f, 0f)
            NERVOUS -> floatArrayOf(38f, 0f, 43f, -4f, 49f, 2f, 55f, -5f, 61f, 3f, 67f, -4f, 73f, 2f, 82f, -1f)
            SHIVER -> floatArrayOf(38f, -1f, 43f, -7f, 48f, 4f, 53f, -9f, 58f, 5f, 63f, -8f, 68f, 4f, 73f, -7f, 78f, 3f, 82f, -1f)
        }
        val pulse = 1f + 0.35f * m.wave(if (mood == SHIVER) 4f else 1.1f)
        drawPath(Path().apply { for (i in beat.indices step 2) { val y = 56.5f + beat[i + 1] * pulse; if (i == 0) moveTo(beat[0], y) else lineTo(beat[i], y) } },
            glow, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (act != null) return
    if (mood == DOZE) zeds(94f, 28f, m)
    if (mood == SHIVER) line("M16 44l-4 4l4 4l-4 4M104 44l4 4l-4 4l4 4", glow, 2.2f, 0.7f)
}

private fun DrawScope.rocket(mood: PulsMood, m: PulsMotion) {
    val flicker = m.wave(6f) * 0.5f + m.wave(9f, 0.3f) * 0.5f
    val lift = -m.jump
    when (mood) {
        DANCE -> placed(m.wave(1.1f) * 2f, lift - abs(m.wave(1.1f)) * 3f) {
            trail(floatArrayOf(4f, 90f, 20f, 80f, 30f, 86f, 44f, 66f, 52f, 70f, 62f, 60f), trailUp, 5.5f) { m.wave(1.1f, it * 0.22f) * 2f }
            ship(82f, 38f, 45f + m.wave(0.55f) * 5f, mood, 0f, 1f + 0.25f * flicker, m)
            star(28f, 34f, 3f, m.wave(0.9f)); star(48f, 14f, 2.2f, m.wave(0.9f, 0.5f)); star(108f, 74f, 2.4f, m.wave(0.9f, 0.25f))
        }
        HAPPY -> placed(0f, lift + m.wave(0.5f) * 1.8f) {
            trail(floatArrayOf(4f, 78f, 18f, 72f, 28f, 76f, 40f, 63f, 48f, 66f, 60f, 60f), trailUp, 5.5f) { m.wave(0.8f, it * 0.22f) * 1.6f }
            ship(80f, 48f, 62f, mood, -44f, 0.65f + 0.15f * flicker, m)
            star(34f, 36f, 2.4f, m.wave(0.9f))
        }
        DOZE -> {
            moon()
            placed(0f, lift) { ship(60f, 53f, -8f + m.wave(0.28f) * 2f, mood, 0f, 0f, m, 0.92f) }
            zeds(82f, 28f, m); star(20f, 30f, 2.2f, m.wave(0.5f)); star(28f, 56f, 1.8f, m.wave(0.5f, 0.5f))
        }
        NERVOUS -> placed(m.wave(2.2f) * 0.7f, lift) {
            trail(floatArrayOf(4f, 28f, 18f, 37f, 28f, 32f, 40f, 44f, 48f, 40f, 60f, 46f), trailUp, 5.5f) { m.wave(1.6f, it * 0.22f) * 1.6f }
            ship(80f, 54f, 110f + m.wave(1.6f) * 2f, mood, -96f, 0.4f + 0.2f * flicker, m)
        }
        SHIVER -> placed(m.wave(9f) * 1.2f, lift + m.wave(0.8f) * 1.5f) {
            trail(floatArrayOf(4f, 4f, 20f, 16f, 28f, 8f, 44f, 30f, 52f, 24f, 62f, 36f), trailDown, 5.5f) { m.wave(4f, it * 0.22f) * 1.6f }
            ship(83f, 58f, 135f + m.wave(7f) * 1.5f, mood, -115f, 0.6f + 0.2f * flicker, m)
            line("M58 74l-9 -9M70 88l-7 -7", Smoke, 2f, 0.6f)
            drop(94f, 14f, m)
        }
    }
}

private fun DrawScope.moon() {
    fill("M10 92Q60 62 110 92z", Color(0xFF93A5BD))
    val crater = Color(0xFF7487A1)
    drawCircle(crater, 4f, Offset(40f, 85f)); drawCircle(crater, 3f, Offset(82f, 87f)); drawCircle(crater, 2f, Offset(60f, 80f))
}

/** The rocket itself, nose up at [angle] 0. [look] turns the face in the porthole, [flame] is the length of the fire. */
private fun DrawScope.ship(x: Float, y: Float, angle: Float, mood: PulsMood, look: Float, flame: Float, m: PulsMotion, scale: Float = 0.95f) = placed(x, y, angle, scale) {
    if (flame > 0f) withTransform({ scale(1f, flame, Offset(0f, 24f)) }) {
        fill("M-8 24Q-11 38 0 50Q11 38 8 24z", if (mood == SHIVER) Color(0xFFFF7487) else Color(0xFFF59E0B))
        fill("M-4 24Q-5 33 0 40Q5 33 4 24z", if (mood == SHIVER) Color(0xFFFFD0D6) else Color(0xFFFEF3C7))
    }
    fill("M-12 8Q-24 14 -22 28L-10 22zM12 8Q24 14 22 28L10 22z", Orange)
    val hull = shape("M0 -36Q17 -20 14 6Q13 18 9 24H-9Q-13 18 -14 6Q-17 -20 0 -36z")
    drawPath(hull, Brush.horizontalGradient(listOf(Color.White, Color(0xFFC9D6E6)), -15f, 15f))
    if (Display.light) drawPath(hull, SolidColor(Color(0xFF9FB1C7)), style = Stroke(1.2f))
    fill("M0 -36Q8 -28 11.6 -18H-11.6Q-8 -28 0 -36z", Orange)
    drawCircle(Color(0xFF0B1626), 11.5f, Offset(0f, -1f))
    drawCircle(Color(0xFFFBBF24), 11.5f, Offset(0f, -1f), style = Stroke(2.6f))
    placed(0f, -1f, look) { placed(0f, -2f, scale = 0.58f) { face(mood, 8.3f, Yellow, Yellow, m) } }
}
