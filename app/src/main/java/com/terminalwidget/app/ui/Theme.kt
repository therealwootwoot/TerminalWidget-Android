package com.terminalwidget.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.R

/** Shared colour tokens also work inside the canvas drawing scope. */
object TwColors {
    /** one value per scheme, in the order of [Display.schemes] */
    private fun surface(vararg shades: Long) = Color(shades[shade])
    private var preview: Int? = null
    /** The scheme whose values are asked for: the one on the screen, or for a moment another one for the picker. */
    internal val shade: Int get() = preview ?: Display.shade
    private val light get() = Display.isLight(shade)
    internal class Look(val glow: Color, val bg: Color, val card: Color, val stroke: Color, val accent: Color, val lights: List<Blob>, val corner: Dp, val font: FontFamily)
    /** The character of a scheme that is not on the screen, for the picker. */
    internal fun look(shade: Int): Look = try {
        preview = shade
        Look(Glow, Bg, Card, Stroke, Display.own(shade), backdropLights, cardCorner, TwFonts.Text)
    } finally { preview = null }
    /** a colour that is the same in all dark schemes and needs a darker one on white */
    private fun ink(dark: Long, light: Long) = Color(if (this.light) light else dark)
    val Header get() = surface(0xFF0A1020, 0xFF1A1A24, 0xFF000000, 0xFFFFFFFF, 0xFF1F0F22, 0xFF05212B, 0xFF0F1F14, 0xFFFFF9F4, 0xFFFBFAF5, 0xFF050805)
    val Bg get() = surface(0xFF070B18, 0xFF15151D, 0xFF000000, 0xFFFFFFFF, 0xFF180B1C, 0xFF041A23, 0xFF0B1810, 0xFFFFF5EE, 0xFFFBFAF5, 0xFF050805)
    /** top of every page: the colourful schemes begin with their own light, see also [backdrop] */
    val Glow get() = surface(0xFF123A4C, 0xFF3B2A5C, 0xFF2A1F08, 0xFFFFFFFF, 0xFF4A1B3F, 0xFF0A4452, 0xFF1C4229, 0xFFFFDCC8, 0xFFFBFAF5, 0xFF050805)
    val Panel get() = surface(0x990B1426, 0x8C1C1C28, 0xFF0B0A07, 0xFFF4F5F9, 0xFF241129, 0xFF08262F, 0xFF122519, 0xFFFFFFFF, 0xFFFBFAF5, 0xFF050805)
    val Card get() = surface(0xA6101C33, 0x8C332F45, 0xFF12100B, 0xFFF2F4F9, 0xFF301836, 0xFF0D323E, 0xFF1A3122, 0xFFFFFCFA, 0xFFFBFAF5, 0xFF080C08)
    /** [Card] without transparency, for menus and other surfaces that lie above the page */
    val Sheet get() = Card.compositeOver(Bg)
    val Elevated get() = surface(0xFF1A2A48, 0xFF3E3954, 0xFF241F12, 0xFFE4E8F2, 0xFF42234A, 0xFF174653, 0xFF264332, 0xFFFBE3D6, 0xFFEFECE2, 0xFF14180F)
    val Input get() = surface(0xFF22355A, 0xFF4A4463, 0xFF2E2816, 0xFFD9DEEB, 0xFF52305B, 0xFF205665, 0xFF315440, 0xFFF6D6C5, 0xFFE6E2D5, 0xFF1D2216)
    val Hover get() = Input
    val Grid get() = surface(0xFF24365A, 0xFF4A4560, 0xFF2E2816, 0xFFDDE1EC, 0xFF57345F, 0xFF245A68, 0xFF365A44, 0xFFF0CDBB, 0xFFDDD8CA, 0xFF252A1C)
    val Border get() = surface(0xFF40598A, 0xFF7A7396, 0xFF6B5620, 0xFFAEB6C8, 0xFF7D5587, 0xFF3F7F8F, 0xFF5A8268, 0xFFD9A58C, 0xFF8C8574, 0xFF6B5310)
    val Stroke get() = when (TwColors.shade) {
        0 -> Color(0x3380B8FF); 1 -> Color(0x38FFFFFF); 2 -> Color(0x4DE8B84A); 3 -> Color.Transparent
        8 -> Color(0x40302A20); 9 -> Color(0x59FFB000); else -> ink(0x20FFFFFF, 0x1A000000)
    }
    val Text get() = when (TwColors.shade) { 2 -> Color(0xFFFFF8E6); 3 -> Color(0xFF07090F); 8 -> Color(0xFF1C1914); 9 -> Color(0xFFFFE3A8); else -> ink(0xFFF2F6FC, 0xFF101A28) }
    val Muted get() = when (TwColors.shade) { 0 -> Color(0xFFBFCDDF); 1 -> Color(0xFFCFCBE0); 2 -> Color(0xFFC9BC98); 8 -> Color(0xFF5C564A); 9 -> Color(0xFFC79A4A); else -> ink(0xFFAFBED1, 0xFF46566B) }
    val Faint get() = when (TwColors.shade) { 0 -> Color(0xFFA3B2C6); 1 -> Color(0xFFBBB8D0); else -> ink(0xFF90A1B8, 0xFF5D6C80) }
    /** the two schemes with bright lights behind the text need lighter signal colours */
    private val hasLights get() = TwColors.shade <= 1
    val Accent get() = Display.accents[Display.style.accent]
    val AccentDeep get() = mix(Accent, if (Display.light) Text else Header, 0.79f)
    val Warn get() = if (hasLights) Color(0xFFF9B13A) else ink(0xFFF59E0B, 0xFF9A5B00)
    val Violet get() = ink(0xFFA855F7, 0xFF7E3AC9)
    val Up get() = if (TwColors.shade == 1) Color(0xFF4CE0B0) else ink(0xFF37D6A4, 0xFF067A55)
    val Down get() = if (TwColors.shade == 1) Color(0xFFFF9BA8) else if (hasLights) Color(0xFFFF8D9C) else ink(0xFFFF7487, 0xFFC4213A)
    val Sky get() = ink(0xFF38BDF8, 0xFF0369A1)
    val Pink get() = ink(0xFFE879F9, 0xFFA21CAF)
    /** text on a filled [Up], [Down] or [Accent] label */
    val OnFill get() = ink(0xFF0C1118, 0xFFFFFFFF)

    // chart pens (desktop GDI cache)
    val Sma20 get() = ink(0xFFFACC15, 0xFF9A7400)
    val Sma50 get() = ink(0xFFC084FC, 0xFF7E3AC9)
    val Vwap get() = ink(0xFFF97316, 0xFFC2410C)
    val Bollinger get() = Sky.copy(alpha = 130 / 255f)
    val VolUp = Color(16, 185, 129, 48)
    val VolDown = Color(244, 63, 94, 48)
    val Overbought = Color(244, 63, 94, 130)
    val Oversold = Color(16, 185, 129, 130)

    /** soft grid: Grid mixed into the panel (Get-MixColor -T 0.75) */
    val GridSoft get() = mix(Grid, Panel, 0.75f)
    val Frame get() = mix(Border, Panel, 0.6f)

    /** a calm, distinct colour per slice (allocation bars, avatars) */
    val Series get() = if (Display.light) lightSeries else darkSeries
    private val lightSeries = listOf(
        Color(0xFF0369A1), Color(0xFF6D4BD8), Color(0xFF067A55), Color(0xFF9A6A00), Color(0xFFBE2F7B),
        Color(0xFF2563EB), Color(0xFFC2410C), Color(0xFF0F766E), Color(0xFFA21CAF), Color(0xFF4D7C0F),
    )
    private val darkSeries = listOf(
        Color(0xFF38BDF8), Color(0xFFA78BFA), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFF472B6),
        Color(0xFF60A5FA), Color(0xFFFB923C), Color(0xFF2DD4BF), Color(0xFFE879F9), Color(0xFFA3E635),
    )

    fun mix(a: Color, b: Color, t: Float) = Color(
        a.red * t + b.red * (1 - t), a.green * t + b.green * (1 - t), a.blue * t + b.blue * (1 - t), 1f,
    )

    fun forChange(v: Double?): Color = when {
        v == null || v == 0.0 -> Muted
        v >= 0 -> Up
        else -> Down
    }

    /** stable colour for a ticker */
    fun forKey(key: String): Color = Series[(key.hashCode() and 0x7fffffff) % Series.size]
}

/** One typeface per mood of the scheme, all with tabular figures: numbers line up in columns and do not jump while they update. */
object TwFonts {
    private fun family(regular: Int, medium: Int, semibold: Int, bold: Int = semibold) = FontFamily(
        Font(regular, FontWeight.Normal), Font(medium, FontWeight.Medium), Font(semibold, FontWeight.SemiBold), Font(bold, FontWeight.Bold),
    )
    private val inter = family(R.font.inter_regular, R.font.inter_medium, R.font.inter_semibold, R.font.inter_bold)
    private val outfit = family(R.font.outfit_regular, R.font.outfit_medium, R.font.outfit_semibold)
    private val news = family(R.font.news_regular, R.font.news_medium, R.font.news_semibold)
    private val mono = family(R.font.mono_regular, R.font.mono_medium, R.font.mono_semibold)
    val Text: FontFamily get() = when (Display.style.font) {
        1 -> inter
        2 -> news
        3 -> mono
        else -> when (TwColors.shade) { 1, 3 -> outfit; 8 -> news; 9 -> mono; else -> inter }
    }
    val Num: FontFamily get() = Text
    const val FEATURES = "tnum, lnum, cv11"
}

/** The type scale used across the app, in the typeface of the scheme. */
object TwType {
    private class Scale(val family: FontFamily) {
        private fun s(size: TextUnit, weight: FontWeight, spacing: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
            TextStyle(fontFamily = family, fontSize = size, fontWeight = weight, letterSpacing = spacing, lineHeight = line, fontFeatureSettings = TwFonts.FEATURES)
        val hero = s(34.sp, FontWeight.SemiBold, (-0.02).em)
        val title = s(22.sp, FontWeight.SemiBold, (-0.01).em)
        val headline = s(17.sp, FontWeight.SemiBold, (-0.01).em)
        val body = s(15.sp, FontWeight.Normal, line = 21.sp)
        val strong = s(15.sp, FontWeight.Medium)
        val label = s(13.sp, FontWeight.Medium)
        val caption = s(12.sp, FontWeight.Normal, line = 16.sp)
        val overline = s(12.sp, FontWeight.SemiBold, 0.045.em)
    }
    @Volatile private var last = Scale(TwFonts.Text)
    private val scale: Scale get() { val family = TwFonts.Text; return last.takeIf { it.family === family } ?: Scale(family).also { last = it } }

    val Hero get() = scale.hero
    val Title get() = scale.title
    val Headline get() = scale.headline
    val Body get() = scale.body
    val BodyStrong get() = scale.strong
    val Num get() = scale.strong
    val Label get() = scale.label
    val Caption get() = scale.caption
    val Overline get() = scale.overline
}

@Composable
fun TerminalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = (if (Display.light) lightColorScheme() else darkColorScheme()).copy(
            primary = TwColors.Accent,
            onPrimary = TwColors.Header,
            primaryContainer = TwColors.Accent,
            onPrimaryContainer = TwColors.Header,
            secondary = TwColors.Accent,
            onSecondary = TwColors.Header,
            secondaryContainer = TwColors.Elevated,
            onSecondaryContainer = TwColors.Text,
            tertiary = TwColors.Accent,
            tertiaryContainer = TwColors.Elevated,
            onTertiaryContainer = TwColors.Text,
            background = TwColors.Bg,
            onBackground = TwColors.Text,
            surface = TwColors.Sheet,
            onSurface = TwColors.Text,
            surfaceVariant = TwColors.Elevated,
            onSurfaceVariant = TwColors.Muted,
            surfaceContainerLowest = TwColors.Bg,
            surfaceContainerLow = TwColors.Sheet,
            surfaceContainer = TwColors.Sheet,
            surfaceContainerHigh = TwColors.Elevated,
            surfaceContainerHighest = TwColors.Input,
            surfaceBright = TwColors.Input,
            inverseSurface = TwColors.Elevated,
            inverseOnSurface = TwColors.Text,
            inversePrimary = TwColors.Accent,
            outline = TwColors.Border,
            outlineVariant = TwColors.Grid,
            error = TwColors.Down,
            scrim = Color(0xCC000000),
        ),
        typography = androidx.compose.runtime.remember(TwFonts.Text) { twTypography() },
        shapes = androidx.compose.material3.Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        ),
        content = { Haptics(content) },
    )
}

private val NoHaptics = object : androidx.compose.ui.hapticfeedback.HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: androidx.compose.ui.hapticfeedback.HapticFeedbackType) = Unit
}

/** Every vibration of the app asks this one place, so the switch in the settings covers all of them. A sheet is a window of its own and needs it again. */
@Composable
internal fun Haptics(content: @Composable () -> Unit) {
    val local = androidx.compose.ui.platform.LocalHapticFeedback
    androidx.compose.runtime.CompositionLocalProvider(local provides if (Display.style.haptic) local.current else NoHaptics, content = content)
}

private fun TextStyle.tw() = copy(fontFamily = TwFonts.Text, fontFeatureSettings = TwFonts.FEATURES, letterSpacing = 0.sp)

private fun twTypography(): Typography {
    val t = Typography()
    return Typography(
        displayLarge = t.displayLarge.tw(), displayMedium = t.displayMedium.tw(), displaySmall = t.displaySmall.tw(),
        headlineLarge = t.headlineLarge.tw(), headlineMedium = t.headlineMedium.tw(), headlineSmall = t.headlineSmall.tw(),
        titleLarge = TwType.Title, titleMedium = t.titleMedium.tw().copy(fontWeight = FontWeight.SemiBold), titleSmall = t.titleSmall.tw(),
        bodyLarge = TwType.Body, bodyMedium = t.bodyMedium.tw(), bodySmall = t.bodySmall.tw(),
        labelLarge = t.labelLarge.tw().copy(fontWeight = FontWeight.SemiBold), labelMedium = t.labelMedium.tw(), labelSmall = t.labelSmall.tw(),
    )
}

/** Corners of a card, part of the character of a scheme. */
internal val cardCorner: Dp get() = when (TwColors.shade) { 0 -> 20.dp; 1, 3 -> 26.dp; 8 -> 0.dp; 9 -> 2.dp; else -> 14.dp }

/** A soft light behind the pages of a scheme: colour, centre and radius in page widths. */
internal class Blob(val color: Color, val x: Float, val y: Float, val r: Float)

internal val backdropLights: List<Blob> get() = when (TwColors.shade) {
    0 -> listOf(Blob(Color(0xCC117A5B), 0.15f, -0.05f, 0.75f), Blob(Color(0xCC4B2BB8), 0.95f, 0.05f, 0.8f), Blob(Color(0x472B5FD0), 0.5f, 0.75f, 0.9f))
    1 -> listOf(Blob(Color(0x8C6A4BE8), 0f, 0.1f, 0.85f), Blob(Color(0x73D9548C), 1f, 0.55f, 0.75f), Blob(Color(0x662A9FD6), 0.1f, 1.3f, 0.85f), Blob(Color(0x59D98645), 1f, 1.8f, 0.7f))
    2 -> listOf(Blob(Color(0x55E8B84A), 0.5f, -0.15f, 0.95f))
    else -> emptyList()
}
/** Pages of such a scheme leave their background open, so the lights shine through. */
internal val hasBackdrop: Boolean get() = TwColors.shade <= 2
/** Background of a page that lies on the [backdrop]. */
internal val pageColor: Color get() = if (hasBackdrop) Color.Transparent else TwColors.Bg

internal fun Modifier.backdrop(): Modifier = drawBehind {
    drawRect(TwColors.Bg)
    val w = size.width.coerceAtMost(600.dp.toPx())
    for (b in backdropLights) drawRect(Brush.radialGradient(listOf(b.color, b.color.copy(alpha = 0f)), Offset(size.width * b.x, w * b.y), w * b.r))
}
