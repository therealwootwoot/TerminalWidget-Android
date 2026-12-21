package com.terminalwidget.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
    private fun surface(night: Long, graphite: Long, oled: Long) =
        Color(when (Display.style.theme) { 1 -> graphite; 2 -> oled; else -> night })
    val Header get() = surface(0xFF0B1321, 0xFF141516, 0xFF000000)
    val Bg get() = surface(0xFF080F1A, 0xFF101112, 0xFF000000)
    val Panel get() = surface(0xFF0D1726, 0xFF171819, 0xFF060606)
    val Card get() = surface(0xFF121F31, 0xFF202123, 0xFF0D0D0F)
    val Elevated get() = surface(0xFF1B2C41, 0xFF2C2D30, 0xFF18181B)
    val Input get() = surface(0xFF23354B, 0xFF353639, 0xFF222226)
    val Hover get() = Input
    val Grid get() = surface(0xFF263850, 0xFF414145, 0xFF303035)
    val Border get() = surface(0xFF415570, 0xFF505156, 0xFF45454B)
    val Stroke = Color(0x20FFFFFF)
    val Text = Color(0xFFF2F6FC)
    val Muted = Color(0xFFAFBED1)
    val Faint = Color(0xFF90A1B8)
    val Accent get() = Display.accents[Display.style.accent]
    val AccentDeep get() = mix(Accent, Header, 0.79f)
    val Warn = Color(0xFFF59E0B)
    val Violet = Color(0xFFA855F7)
    val Up = Color(0xFF37D6A4)
    val Down = Color(0xFFFF7487)

    // chart pens (desktop GDI cache)
    val Sma20 = Color(250, 204, 21)
    val Sma50 = Color(192, 132, 252)
    val Vwap = Color(249, 115, 22)
    val Bollinger = Color(56, 189, 248, 130)
    val VolUp = Color(16, 185, 129, 48)
    val VolDown = Color(244, 63, 94, 48)
    val Overbought = Color(244, 63, 94, 130)
    val Oversold = Color(16, 185, 129, 130)

    /** soft grid: Grid mixed into the panel (Get-MixColor -T 0.75) */
    val GridSoft get() = mix(Grid, Panel, 0.75f)
    val Frame get() = mix(Border, Panel, 0.6f)

    /** a calm, distinct colour per slice (allocation bars, avatars) */
    val Series = listOf(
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
        colorScheme = darkColorScheme(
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
        content = content,
    )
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
