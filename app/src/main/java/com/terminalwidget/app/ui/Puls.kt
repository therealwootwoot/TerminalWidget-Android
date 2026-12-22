package com.terminalwidget.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.core.TickerMood
import com.terminalwidget.core.BadDayTone
import com.terminalwidget.core.tr
import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsMood
import kotlinx.coroutines.delay

/** Change of the day in percent: of the depot, without one the average of the watchlist. */
internal fun AppState.dayChange(): Double? = PulsMood.change(
    summary.dayPct.takeIf { positions.isNotEmpty() }, watchlist.map { quotes[it]?.changePct },
)

internal fun AppState.pulsMood(): PulsMood = PulsMood.of(dayChange())

/** The mascot, unless it is switched off in the settings. */
@Composable
internal fun PulsOf(state: AppState, modifier: Modifier = Modifier, width: Dp = 84.dp, enter: Boolean = false) {
    if (Display.style.puls) Puls(remember(state.summary, state.watchlist, state.quotes) { state.pulsMood() }, modifier, width, enter = enter)
}

/** Whether Puls still has to say hello since the app was opened. */
internal object Greeting {
    private var due = true
    /** Back after a while: greet again. */
    fun again() { due = true }
    fun take(): Boolean = due && Display.style.run { puls && greet && play != Playfulness.SUBTLE }.also { due = false }
}

internal const val PULS_MOVE = 9f
/** Pause between two dances in ms. */
private val rest get() = when (Display.style.play) { Playfulness.SUBTLE -> 40_000L; Playfulness.CLEAR -> 14_000L; Playfulness.CRAZY -> 5_000L }

/**
 * "Puls", drawn as the [figure] chosen in the settings.
 * It moves for a few seconds, then rests, so an open page does not draw all the time. The control for the fun sets how
 * far it moves and how long it rests. A tap starts the trick of the figure, with subtle fun a small hop. [enter] lets it
 * come in from the side with that trick. Nothing moves when animations are switched off in Android.
 */
@Composable
internal fun Puls(mood: PulsMood, modifier: Modifier = Modifier, width: Dp = 84.dp, figure: PulsFigure = Display.style.figure,
    extreme: Boolean = false, label: String = mood.label, enter: Boolean = false, onTap: (() -> Unit)? = null,
) {
    var time by remember { mutableFloatStateOf(0f) }
    // seconds since the trick began, below 0 when there is none
    var trick by remember { mutableFloatStateOf(-1f) }
    var taps by remember { mutableIntStateOf(if (enter) 1 else 0) }
    var coming by remember { mutableStateOf(enter) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(mood, extreme, taps, figure, Display.style.play) {
        time = 0f
        trick = -1f
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) { coming = false; return@LaunchedEffect }
        if (taps > 0 && Display.style.play != Playfulness.SUBTLE) {
            val length = PulsTrick.length(figure, mood)
            val start = withInfiniteAnimationFrameNanos { it }
            do { trick = (withInfiniteAnimationFrameNanos { it } - start) / 1e9f } while (trick < length)
            trick = -1f
        }
        coming = false
        while (true) {
            val start = withInfiniteAnimationFrameNanos { it }
            do { time = (withInfiniteAnimationFrameNanos { it } - start) / 1e9f } while (time < PULS_MOVE)
            time = 0f
            delay(rest)
        }
    }
    Canvas(
        modifier.width(width).height(width * 0.8f).named(label).graphicsLayer {
            if (coming) translationX = -size.width * 1.4f * (1f - FastOutSlowInEasing.transform((trick / 0.7f).coerceIn(0f, 1f)))
        }.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            taps++
            onTap?.invoke()
        },
    ) {
        if (trick >= 0f) with(PulsTrick) { draw(figure, mood, trick) }
        else pulsFigure(figure, mood, PulsMotion(time, hop = taps > 0 && Display.style.play == Playfulness.SUBTLE), extreme)
    }
}

@Composable
internal fun PulsStill(figure: PulsFigure, width: Dp, mood: PulsMood = PulsMood.DANCE, extreme: Boolean = false, modifier: Modifier = Modifier) =
    Canvas(modifier.width(width).height(width * 0.8f)) { pulsFigure(figure, mood, PulsMotion(0f, false), extreme) }

@Composable
internal fun ChartPuls(symbol: String, dayPct: Double?) {
    val style = Display.style
    if (!style.puls || !style.chartPuls) return
    val mood = TickerMood.of(dayPct)
    val quiet = dayPct != null && dayPct < 0 && style.badDays == BadDayTone.NUMBERS
    val width = 60.dp
    if (mood == null || quiet) {
        PulsStill(style.figure, width, mood?.pose ?: PulsMood.DOZE, modifier = Modifier.named(mood?.label ?: tr("Noch keine Tagesänderung")))
        return
    }
    var open by remember(symbol, mood, style) { mutableStateOf(false) }
    Box {
        Puls(mood.pose, width = width, extreme = mood.extreme, label = mood.label) { open = true }
        if (open) style.figure.saying(dayPct, style.play, style.badDays)?.let { saying ->
            DropdownMenu(expanded = true, onDismissRequest = { open = false }, shape = CardShape, containerColor = TwColors.Elevated) {
                Text(saying, Modifier.clickable { open = false }.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = TwColors.Text, style = TwType.Body)
            }
        }
    }
}
