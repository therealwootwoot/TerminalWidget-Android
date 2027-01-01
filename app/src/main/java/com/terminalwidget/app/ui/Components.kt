package com.terminalwidget.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Animatable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.semantics.*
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Playfulness
import kotlin.math.abs

val CardShape: RoundedCornerShape get() = RoundedCornerShape(cardCorner)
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

/** Name of a switch or checkbox for the screen reader, whose label is a text of its own beside it. */
fun Modifier.named(label: String): Modifier = semantics { contentDescription = label }

/** Surface card: rounded, a hairline border, optional tap. */
@Composable
fun TwCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: Dp = Display.style.inset,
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
    Row(modifier.fillMaxWidth().semantics { heading() }.padding(start = 4.dp, end = 4.dp, top = Display.style.inset, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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
    val last = remember { DoubleHolder(value) }
    LaunchedEffect(value) {
        val prev = last.v
        last.v = value
        if (prev != null && value != null && prev != value) {
            flash.snapTo((if (value > prev) TwColors.Up else TwColors.Down).copy(alpha = 0.28f))
            flash.animateTo(Color.Transparent, tween(900))
        }
    }
    val shown = remember { DoubleHolder(value) }
    val up = remember(value) { (value ?: 0.0) >= (shown.v ?: 0.0) }.also { shown.v = value }
    // one text that rolls as a whole: cheap enough for long lists, and a screen reader still finds one number
    androidx.compose.animation.AnimatedContent(text, modifier.clip(RoundedCornerShape(6.dp)).drawBehind { drawRect(flash.value) }.padding(horizontal = 2.dp),
        transitionSpec = { roll(up) }, contentAlignment = Alignment.CenterEnd, label = "live") { t -> Text(t, style = style, color = color, maxLines = 1) }
}

/** A new figure pushes the old one out, upwards when it rose. Subtle: it only fades; crazy: it bounces. */
private fun roll(up: Boolean): androidx.compose.animation.ContentTransform {
    val fade = androidx.compose.animation.fadeIn(tween(260)) togetherWith androidx.compose.animation.fadeOut(tween(200))
    if (Display.style.play == Playfulness.SUBTLE) return fade
    val dir = if (up) 1 else -1
    val move: androidx.compose.animation.core.FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        if (Display.style.play == Playfulness.CRAZY) spring(dampingRatio = 0.4f, stiffness = 350f) else tween(260)
    return (androidx.compose.animation.slideInVertically(move) { it * dir } + fade.targetContentEnter) togetherWith
        (androidx.compose.animation.slideOutVertically(tween(260)) { -it * dir } + fade.initialContentExit)
}

/** Pages and tabs slide in from the side they lie on. */
internal fun glide(forward: Boolean): androidx.compose.animation.ContentTransform {
    val fade = androidx.compose.animation.fadeIn(tween(240)) togetherWith androidx.compose.animation.fadeOut(tween(140))
    if (Display.style.play == Playfulness.SUBTLE) return fade
    val dir = if (forward) 1 else -1
    val part = if (Display.style.play == Playfulness.CRAZY) 2 else 5
    return (androidx.compose.animation.slideInHorizontally(tween(280)) { it / part * dir } + fade.targetContentEnter) togetherWith
        (androidx.compose.animation.slideOutHorizontally(tween(240)) { -it / part * dir } + fade.initialContentExit)
}

/** Draws a chart from left to right the first time it is shown for this [key], at once when the fun is set to subtle. */
@Composable
internal fun Modifier.drawIn(key: Any?, millis: Int = 700): Modifier {
    // saveable: a row that scrolls out and back in does not start again
    var done by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val id = key.toString()
    val progress = remember(id) { androidx.compose.animation.core.Animatable(if (done == id || Display.style.play == Playfulness.SUBTLE) 1f else 0f) }
    LaunchedEffect(id) { if (done != id) { progress.animateTo(1f, tween(millis)); done = id } }
    return drawWithContent {
        if (progress.value >= 1f) drawContent()
        else clipRect(right = size.width * progress.value) { this@drawWithContent.drawContent() }
    }
}

private class DoubleHolder(var v: Double?)

/** Segmented control with a sliding indicator (timeframes, ranges). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(TwColors.Card).border(1.dp, TwColors.Stroke, RoundedCornerShape(12.dp)).padding(3.dp)) {
        // long words get more room than short ones, so none is cut off with a large font
        val parts = options.map { (it.length + 3).coerceAtLeast(6).toFloat() }
        val unit = maxWidth / parts.sum()
        val x by animateDpAsState(unit * parts.take(selected).sum(), spring(dampingRatio = 0.8f, stiffness = 500f), label = "seg")
        val w by animateDpAsState(unit * (parts.getOrNull(selected) ?: 0f), spring(dampingRatio = 0.8f, stiffness = 500f), label = "segw")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(TwColors.Elevated).border(1.dp, TwColors.Stroke, RoundedCornerShape(9.dp)))
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val c by animateColorAsState(if (on) TwColors.Text else TwColors.Muted, label = "segc")
                Box(
                    Modifier.weight(parts[i]).fillMaxHeight().clip(RoundedCornerShape(9.dp))
                        .semantics { this.selected = on; role = Role.Tab }.combinedClickable(onClick = { if (!on) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) } }),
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
        modifier.semantics { this.selected = selected }.clip(PillShape).background(bg).border(1.dp, br, PillShape).pressable(onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = TwType.Label, color = fg, maxLines = 1) }
}

/** Company logo for stocks (white disc, like the big broker apps); the coloured monogram while it loads or when there is none. */
@Composable
fun TickerAvatar(symbol: String, size: Dp = 40.dp) {
    val url = remember(symbol) { logoUrl(symbol) }
    var failed by remember(symbol) { mutableStateOf(url == null) }
    var loaded by remember(symbol) { mutableStateOf(false) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!loaded) Monogram(symbol, size)
        if (!failed && url != null) {
            Box(
                Modifier.size(size).clip(CircleShape).background(if (loaded) Color.White else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                coil.compose.AsyncImage(
                    model = url, contentDescription = null,
                    modifier = Modifier.size(size * 0.62f),
                    onSuccess = { loaded = true },
                    onError = { failed = true },
                )
            }
        }
    }
}

/** Logo source for a Yahoo symbol; none for indices, currencies, crypto and futures. */
fun logoUrl(symbol: String): String? {
    if (symbol.startsWith("^") || symbol.contains("=") || symbol.endsWith("-USD") || symbol.endsWith("-EUR")) return null
    return "https://financialmodelingprep.com/image-stock/${symbol.uppercase()}.png"
}

@Composable
private fun Monogram(symbol: String, size: Dp) {
    val c = TwColors.forKey(symbol)
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(c.copy(alpha = 0.30f), c.copy(alpha = 0.10f)))),
        contentAlignment = Alignment.Center,
    ) {
        val t = symbol.removePrefix("^").takeWhile { it.isLetterOrDigit() }
        Text(t.take(if (t.length <= 4 && size > 36.dp) 4 else 2), style = TwType.Overline.copy(fontSize = (size.value * (if (t.length <= 2) 0.36f else 0.26f)).sp, letterSpacing = 0.sp), color = c, maxLines = 1)
    }
}

/**
 * A money or price figure with the decimals set smaller and quieter ("21.806" big, ",61 €" small),
 * the way premium finance apps show their headline numbers. Digits roll when they change.
 */
@Composable
fun HeroAmount(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = TwColors.Text, roll: Boolean = true) {
    val comma = text.lastIndexOf(',')
    val head = if (comma > 0) text.substring(0, comma) else text
    val tail = if (comma > 0) text.substring(comma) else ""
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        val small = style.copy(fontSize = style.fontSize * 0.6f)
        val low = Modifier.padding(bottom = (style.fontSize.value * 0.12f).dp)
        if (roll) {
            RollingText(head, style, color)
            if (tail.isNotEmpty()) RollingText(tail, small, color.copy(alpha = 0.55f), low)
        } else {
            Text(head, style = style, color = color, maxLines = 1)
            if (tail.isNotEmpty()) Text(tail, low, style = small, color = color.copy(alpha = 0.55f), maxLines = 1)
        }
    }
}

/** The value each [LiveAmount] showed last, so a figure that has not moved stands still when its page comes back. */
private val lastShown = HashMap<String, Double>()

/**
 * A headline number that runs from the value seen last to the new one; the very first time it climbs the last bit.
 * [still] follows [value] at once, for a finger on the curve. Subtle fun leaves the running out.
 */
@Composable
fun LiveAmount(value: Double?, key: String, style: TextStyle, modifier: Modifier = Modifier, still: Boolean = false, format: (Double) -> String) {
    if (value == null || !value.isFinite()) { HeroAmount("–", style, modifier); return }
    val run = remember(key) { androidx.compose.animation.core.Animatable(if (Display.style.play == Playfulness.SUBTLE) 1f else 0f) }
    val from = remember(key, value) { lastShown[key] ?: (value * 0.96) }
    val fresh = remember(key) { DoubleHolder(null) }
    val moves = !still && Display.style.play != Playfulness.SUBTLE && from != value
    LaunchedEffect(key, value, still) {
        run.snapTo(if (moves) 0f else 1f)
        fresh.v = value
        if (moves) run.animateTo(1f, tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        if (!still) lastShown[key] = value
    }
    // read in every frame, or the figure would not hear the run start and stay on the old value
    val ran = run.value
    // the first frame of a new value still shows the old one
    val at = if (still) 1f else if (moves && fresh.v != value) 0f else ran
    HeroAmount(format(from + (value - from) * at), style, modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(format(value)) }, roll = false)
}

/** Text whose characters slide up or down when they change, like a split-flap board. */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color = TwColors.Text, modifier: Modifier = Modifier) {
    var prev by remember { mutableStateOf(text) }
    val up = remember(text) { compareNumbers(text, prev) }.also { prev = text }
    Row(modifier) {
        // pad so digits keep their position from the right
        text.forEachIndexed { i, ch ->
            androidx.compose.animation.AnimatedContent(
                targetState = ch,
                transitionSpec = { roll(up) },
                label = "roll$i",
            ) { c -> Text(c.toString(), style = style, color = color, maxLines = 1) }
        }
    }
}

private fun compareNumbers(a: String, b: String): Boolean {
    val x = com.terminalwidget.core.Fmt.formatted(a); val y = com.terminalwidget.core.Fmt.formatted(b)
    return x == null || y == null || x >= y
}

/** Centered message for empty lists: icon, title, text, optional action. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = Display.style.inset * 2), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(TwColors.Accent.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = TwColors.Accent, modifier = Modifier.size(28.dp))
        }
        Text(title, Modifier.semantics { heading() }, style = TwType.Headline, color = TwColors.Text, textAlign = TextAlign.Center)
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
    ) { Text(label, style = TwType.BodyStrong, color = if (enabled) TwColors.Header else TwColors.Faint, maxLines = 2, textAlign = TextAlign.Center) }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = TwColors.Text, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(TwColors.Elevated).border(1.dp, TwColors.Stroke, RoundedCornerShape(12.dp))
            .pressable(onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, style = TwType.BodyStrong, color = color, maxLines = 2, textAlign = TextAlign.Center)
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

/** Text tabs with a sliding accent underline (sub-sections such as Positionen · Analyse · Buchungen). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabStrip(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val xs = remember { androidx.compose.runtime.mutableStateMapOf<Int, Pair<Float, Float>>() }
    val scroll = androidx.compose.foundation.rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(selected, xs[selected], scroll.viewportSize) {
        val (left, width) = xs[selected] ?: return@LaunchedEffect
        val center = left + width / 2 + with(density) { 12.dp.toPx() }
        scroll.scrollTo((center - scroll.viewportSize / 2).toInt().coerceAtLeast(0))
    }
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(TwColors.Stroke))
        Box(Modifier.horizontalScroll(scroll)) {
            Row(Modifier.padding(horizontal = 12.dp)) {
                labels.forEachIndexed { i, l ->
                    val on = i == selected
                    val c by animateColorAsState(if (on) TwColors.Text else TwColors.Muted, tween(200), label = "tab")
                    Box(
                        Modifier
                            .onGloballyPositioned { xs[i] = it.positionInParent().x to it.size.width.toFloat() }
                            .clip(RoundedCornerShape(10.dp))
                            .semantics { this.selected = on; role = Role.Tab }.combinedClickable(onClick = { if (!on) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) } })
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                    ) { Text(l, style = TwType.Label.copy(fontSize = 14.sp), color = c, maxLines = 1) }
                }
            }
            val target = xs[selected]
            if (target != null) {
                val x by animateDpAsState(with(density) { (target.first + 12.dp.toPx() + 10.dp.toPx()).toDp() }, spring(dampingRatio = 0.8f, stiffness = 500f), label = "tabx")
                val w by animateDpAsState(with(density) { (target.second - 20.dp.toPx()).coerceAtLeast(8f).toDp() }, spring(dampingRatio = 0.8f, stiffness = 500f), label = "tabw")
                Box(Modifier.align(Alignment.BottomStart).offset(x = x).width(w).height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(TwColors.Accent))
            }
        }
    }
}
