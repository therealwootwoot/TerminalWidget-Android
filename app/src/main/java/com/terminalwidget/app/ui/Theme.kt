package com.terminalwidget.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

/**
 * The desktop widget's default look: theme "Dark", accent "Sky", up/down scheme
 * "Standard" (ui\03-Theme.ps1, Get-UpDownSchemes), chart pens from the GDI cache.
 */
object TwColors {
    val Header = Color(11, 15, 22)
    val Bg = Color(20, 27, 38)
    val Panel = Color(16, 22, 32)
    val Card = Color(26, 35, 48)
    val Input = Color(32, 43, 59)
    val Hover = Color(44, 58, 80)
    val Grid = Color(34, 44, 60)
    val Border = Color(46, 59, 78)
    val Text = Color(238, 243, 249)
    val Muted = Color(148, 163, 184)
    val Accent = Color(56, 189, 248)
    val Warn = Color(245, 158, 11)
    val Violet = Color(168, 85, 247)
    val Up = Color(0xFF10B981)
    val Down = Color(0xFFF43F5E)

    // chart pens
    val Sma20 = Color(250, 204, 21)
    val Sma50 = Color(192, 132, 252)
    val Vwap = Color(249, 115, 22)
    val Bollinger = Color(56, 189, 248, 130)
    val VolUp = Color(16, 185, 129, 48)
    val VolDown = Color(244, 63, 94, 48)
    val Overbought = Color(244, 63, 94, 130)
    val Oversold = Color(16, 185, 129, 130)

    /** soft grid: Grid mixed into the panel (Get-MixColor -T 0.75) */
    val GridSoft = mix(Grid, Panel, 0.75f)
    val Frame = mix(Border, Panel, 0.6f)

    fun mix(a: Color, b: Color, t: Float) = Color(
        a.red * t + b.red * (1 - t), a.green * t + b.green * (1 - t), a.blue * t + b.blue * (1 - t), 1f,
    )

    fun forChange(v: Double?): Color = when {
        v == null -> Muted
        v >= 0 -> Up
        else -> Down
    }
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
            tertiary = TwColors.Accent,
            tertiaryContainer = TwColors.Hover,
            onTertiaryContainer = TwColors.Text,
            surfaceContainerLow = TwColors.Panel,
            surfaceContainerLowest = TwColors.Bg,
            surfaceBright = TwColors.Input,
            inverseSurface = TwColors.Input,
            inverseOnSurface = TwColors.Text,
            inversePrimary = TwColors.Accent,
            secondaryContainer = TwColors.Hover,
            onSecondaryContainer = TwColors.Text,
            background = TwColors.Bg,
            onBackground = TwColors.Text,
            surface = TwColors.Panel,
            onSurface = TwColors.Text,
            surfaceVariant = TwColors.Card,
            onSurfaceVariant = TwColors.Muted,
            surfaceContainer = TwColors.Card,
            surfaceContainerHigh = TwColors.Input,
            surfaceContainerHighest = TwColors.Input,
            outline = TwColors.Border,
            outlineVariant = TwColors.Grid,
            error = TwColors.Down,
        ),
        typography = twTypography(),
        content = content,
    )
}

/**
 * Numbers use the normal system font with tabular figures ("tnum"), so columns line up
 * without the wide, spaced-out look of Android's monospace font.
 */
object TwFonts {
    val Num: FontFamily = FontFamily.Default
    const val FEATURES = "tnum, lnum"
}

private fun TextStyle.tw() = copy(fontFeatureSettings = TwFonts.FEATURES, letterSpacing = 0.sp)

private fun twTypography(): Typography {
    val t = Typography()
    return Typography(
        displayLarge = t.displayLarge.tw(), displayMedium = t.displayMedium.tw(), displaySmall = t.displaySmall.tw(),
        headlineLarge = t.headlineLarge.tw(), headlineMedium = t.headlineMedium.tw(), headlineSmall = t.headlineSmall.tw(),
        titleLarge = t.titleLarge.tw(), titleMedium = t.titleMedium.tw(), titleSmall = t.titleSmall.tw(),
        bodyLarge = t.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp).tw(), bodyMedium = t.bodyMedium.tw(), bodySmall = t.bodySmall.tw(),
        labelLarge = t.labelLarge.tw(), labelMedium = t.labelMedium.tw(), labelSmall = t.labelSmall.tw(),
    )
}
