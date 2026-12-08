package com.terminalwidget.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.core.Fmt
import kotlin.math.abs

val CardShape = RoundedCornerShape(16.dp)
val PillShape = RoundedCornerShape(50)

/** Click with a small press scale and a light haptic tick, the feel used on every tappable surface. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, enabled: Boolean = true): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 700f), label = "press")
    val haptic = LocalHapticFeedback.current
    return this.scale(scale).combinedClickable(
        interactionSource = source, indication = androidx.compose.material3.ripple(color = TwColors.Text.copy(alpha = 0.3f)), enabled = enabled,
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        onLongClick = onLongClick?.let { l -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); l() } },
    )
}

/** Surface card: rounded, a hairline border, optional tap. */
@Composable
fun TwCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    color: Color = TwColors.Card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(color)
            .border(1.dp, TwColors.Stroke, CardShape)
            .then(if (onClick != null) Modifier.pressable(onClick, onLongClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Small caps heading above a group, with an optional action on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = TwType.Overline, color = TwColors.Muted, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, style = TwType.Label, color = TwColors.Accent, modifier = Modifier.clip(PillShape).pressable(onAction).padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

/** "+1,23 %" on a tinted pill. */
@Composable
fun ChangePill(pct: Double?, modifier: Modifier = Modifier, style: TextStyle = TwType.Label, solid: Boolean = false) {
    val c = TwColors.forChange(pct)
    val bg by animateColorAsState(if (solid) c else c.copy(alpha = if (pct == null) 0.08f else 0.16f), tween(300), label = "pill")
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        Text(pct?.let { signedPct(it) } ?: "–", style = style, color = if (solid) Color.White else c, maxLines = 1)
    }
}

fun signedPct(v: Double, d: Int = 2) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), d) + " %"
fun signedNum(v: Double, d: Int = 2) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), d)

/** A number that flashes green or red for a moment when it changes, like a live quote board. */
@Composable
fun LiveText(text: String, value: Double?, style: TextStyle, modifier: Modifier = Modifier, color: Color = TwColors.Text) {
    val flash = remember { Animatable(Color.Transparent) }
    val last = remember { mutableDoubleHolder(value) }
    LaunchedEffect(value) {
        val prev = last.v
        last.v = value
        if (prev != null && value != null && prev != value) {
            flash.snapTo((if (value > prev) TwColors.Up else TwColors.Down).copy(alpha = 0.28f))
            flash.animateTo(Color.Transparent, tween(900))
        }
    }
    Text(text, style = style, color = color, maxLines = 1, modifier = modifier.clip(RoundedCornerShape(6.dp)).background(flash.value).padding(horizontal = 2.dp))
}

private class DoubleHolder(var v: Double?)
@Composable private fun mutableDoubleHolder(v: Double?) = remember { DoubleHolder(v) }

/** Segmented control with a sliding indicator (timeframes, ranges). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp)).background(TwColors.Card).border(1.dp, TwColors.Stroke, RoundedCornerShape(12.dp)).padding(3.dp)) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.8f, stiffness = 500f), label = "seg")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(TwColors.Elevated).border(1.dp, TwColors.Stroke, RoundedCornerShape(9.dp)))
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val c by animateColorAsState(if (on) TwColors.Text else TwColors.Muted, label = "segc")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(9.dp))
                        .combinedClickable(onClick = { if (!on) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) } }),
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = TwType.Label, color = c, maxLines = 1) }
            }
        }
    }
}

/** Rounded chip: toggles, filters, sub-sections. */
@Composable
fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, color: Color = TwColors.Accent, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) color.copy(alpha = 0.16f) else TwColors.Card, label = "chipbg")
    val fg by animateColorAsState(if (selected) color else TwColors.Muted, label = "chipfg")
    val br by animateColorAsState(if (selected) color.copy(alpha = 0.45f) else TwColors.Stroke, label = "chipbr")
    Box(
        modifier.clip(PillShape).background(bg).border(1.dp, br, PillShape).pressable(onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = TwType.Label, color = fg, maxLines = 1) }
}

/** Round badge with the first letters of a ticker, coloured per ticker. */
@Composable
fun TickerAvatar(symbol: String, size: Dp = 40.dp) {
    val c = TwColors.forKey(symbol)
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Text(symbol.takeWhile { it.isLetterOrDigit() }.take(if (size > 36.dp) 4 else 3), style = TwType.Overline.copy(fontSize = (size.value * 0.27f).sp, letterSpacing = 0.sp), color = c, maxLines = 1)
    }
}

/** Centered message for empty lists: icon, title, text, optional action. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(TwColors.Accent.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = TwColors.Accent, modifier = Modifier.size(28.dp))
        }
        Text(title, style = TwType.Headline, color = TwColors.Text, textAlign = TextAlign.Center)
        Text(text, style = TwType.Caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = TwColors.Muted, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            PrimaryButton(action, onAction)
        }
    }
}

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Brush.verticalGradient(listOf(TwColors.Accent, TwColors.AccentDeep)) else Brush.verticalGradient(listOf(TwColors.Elevated, TwColors.Elevated)))
            .pressable(onClick, enabled = enabled).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = TwType.BodyStrong, color = if (enabled) TwColors.Header else TwColors.Faint, maxLines = 1) }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = TwColors.Text, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(TwColors.Elevated).border(1.dp, TwColors.Stroke, RoundedCornerShape(12.dp))
            .pressable(onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, style = TwType.BodyStrong, color = color, maxLines = 1)
    }
}

/** Label above a value, for stat grids. */
@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = TwColors.Text) {
    Column(modifier) {
        Text(label, style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, style = TwType.Num, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two stats per line. */
@Composable
fun StatGrid(items: List<Triple<String, String, Color>>) {
    items.chunked(2).forEachIndexed { i, row ->
        if (i > 0) Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            row.forEach { (k, v, c) -> Stat(k, v, Modifier.weight(1f), c) }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Hairline divider inset to the content. */
@Composable
fun Hairline(modifier: Modifier = Modifier, start: Dp = 0.dp) {
    Box(modifier.padding(start = start).fillMaxWidth().height(1.dp).background(TwColors.Stroke))
}

/** Shimmering placeholder block while data loads. */
@Composable
fun Skeleton(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(0.35f, 0.75f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "ska")
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(TwColors.Elevated.copy(alpha = a)))
}

/** Horizontal stacked bar of shares (allocation). */
@Composable
fun StackBar(parts: List<Pair<Color, Double>>, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val total = parts.sumOf { it.second }.takeIf { it > 0 } ?: return
    Row(modifier.fillMaxWidth().height(height).clip(PillShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.filter { it.second > 0 }.forEach { (c, v) -> Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.004f)).fillMaxHeight().background(c)) }
    }
}

@Composable
fun RowScope.Weight1() = Spacer(Modifier.weight(1f))
