package com.terminalwidget.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.R

/** Shared colour tokens also work inside the canvas drawing scope. */
object TwColors {
    /** one value per scheme, in the order of [Display.schemes] */
    private fun surface(vararg shades: Long) = Color(shades[preview ?: Display.shade])
    private var preview: Int? = null
    /** Glow, background, card and accent of a scheme that is not on the screen, for the picker. */
    internal fun look(shade: Int): List<Color> = try {
        preview = shade
        listOf(Glow, Bg, Card, Display.own(shade))
    } finally { preview = null }
    /** a colour that is the same in all dark schemes and needs a darker one on white */
    private fun ink(dark: Long, light: Long) = Color(if (Display.light) light else dark)
    val Header get() = surface(0xFF0B1321, 0xFF141516, 0xFF000000, 0xFFFFFFFF, 0xFF1F0F22, 0xFF05212B, 0xFF0F1F14, 0xFFFFF9F4)
    val Bg get() = surface(0xFF080F1A, 0xFF101112, 0xFF000000, 0xFFF4F6FA, 0xFF180B1C, 0xFF041A23, 0xFF0B1810, 0xFFFFF5EE)
    /** top of every page: the colourful schemes begin with their own light, the others with the background */
    val Glow get() = surface(0xFF080F1A, 0xFF101112, 0xFF000000, 0xFFF4F6FA, 0xFF4A1B3F, 0xFF0A4452, 0xFF1C4229, 0xFFFFDCC8)
    val Panel get() = surface(0xFF0D1726, 0xFF171819, 0xFF060606, 0xFFFFFFFF, 0xFF241129, 0xFF08262F, 0xFF122519, 0xFFFFFFFF)
    val Card get() = surface(0xFF121F31, 0xFF202123, 0xFF0D0D0F, 0xFFFFFFFF, 0xFF301836, 0xFF0D323E, 0xFF1A3122, 0xFFFFFCFA)
    val Elevated get() = surface(0xFF1B2C41, 0xFF2C2D30, 0xFF18181B, 0xFFE9EDF3, 0xFF42234A, 0xFF174653, 0xFF264332, 0xFFFBE3D6)
    val Input get() = surface(0xFF23354B, 0xFF353639, 0xFF222226, 0xFFE1E7EF, 0xFF52305B, 0xFF205665, 0xFF315440, 0xFFF6D6C5)
    val Hover get() = Input
    val Grid get() = surface(0xFF263850, 0xFF414145, 0xFF303035, 0xFFD5DCE6, 0xFF57345F, 0xFF245A68, 0xFF365A44, 0xFFF0CDBB)
    val Border get() = surface(0xFF415570, 0xFF505156, 0xFF45454B, 0xFFB3BFCE, 0xFF7D5587, 0xFF3F7F8F, 0xFF5A8268, 0xFFD9A58C)
    val Stroke get() = ink(0x20FFFFFF, 0x1A000000)
    val Text get() = ink(0xFFF2F6FC, 0xFF101A28)
    val Muted get() = ink(0xFFAFBED1, 0xFF46566B)
    val Faint get() = ink(0xFF90A1B8, 0xFF5D6C80)
    val Accent get() = Display.accents[Display.style.accent]
    val AccentDeep get() = mix(Accent, if (Display.light) Text else Header, 0.79f)
    val Warn get() = ink(0xFFF59E0B, 0xFF9A5B00)
    val Violet get() = ink(0xFFA855F7, 0xFF7E3AC9)
    val Up get() = ink(0xFF37D6A4, 0xFF067A55)
    val Down get() = ink(0xFFFF7487, 0xFFC4213A)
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

/** Inter with tabular figures: numbers line up in columns and do not jump while they update. */
object TwFonts {
    val Inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
    )
    val Num: FontFamily = Inter
    const val FEATURES = "tnum, lnum, cv11"
}

/** The type scale used across the app. */
object TwType {
    private fun s(size: TextUnit, weight: FontWeight, spacing: TextUnit = 0.sp, line: TextUnit = TextUnit.Unspecified) =
        TextStyle(fontFamily = TwFonts.Inter, fontSize = size, fontWeight = weight, letterSpacing = spacing, lineHeight = line, fontFeatureSettings = TwFonts.FEATURES)

    val Hero = s(34.sp, FontWeight.SemiBold, (-0.02).em)
    val Title = s(22.sp, FontWeight.SemiBold, (-0.01).em)
    val Headline = s(17.sp, FontWeight.SemiBold, (-0.01).em)
    val Body = s(15.sp, FontWeight.Normal, line = 21.sp)
    val BodyStrong = s(15.sp, FontWeight.Medium)
    val Num = s(15.sp, FontWeight.Medium)
    val Label = s(13.sp, FontWeight.Medium)
    val Caption = s(12.sp, FontWeight.Normal, line = 16.sp)
    val Overline = s(12.sp, FontWeight.SemiBold, 0.045.em)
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
            surface = TwColors.Card,
            onSurface = TwColors.Text,
            surfaceVariant = TwColors.Elevated,
            onSurfaceVariant = TwColors.Muted,
            surfaceContainerLowest = TwColors.Bg,
            surfaceContainerLow = TwColors.Panel,
            surfaceContainer = TwColors.Card,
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
        typography = androidx.compose.runtime.remember { twTypography() },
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

private fun TextStyle.tw() = copy(fontFamily = TwFonts.Inter, fontFeatureSettings = TwFonts.FEATURES, letterSpacing = 0.sp)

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
