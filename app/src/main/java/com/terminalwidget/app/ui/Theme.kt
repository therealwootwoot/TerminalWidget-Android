package com.terminalwidget.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The desktop widget's dark terminal theme (Sky accent). */
object TwColors {
    val Bg = Color(0xFF080A0E)
    val Panel = Color(0xFF04060A)
    val Card = Color(0xFF0E1218)
    val Input = Color(0xFF161C26)
    val Grid = Color(0xFF181E28)
    val Border = Color(0xFF263040)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF8B949E)
    val Accent = Color(0xFF38BDF8)
    val Up = Color(0xFF22C55E)
    val Down = Color(0xFFEF4444)
    val Warn = Color(0xFFF59E0B)

    fun forChange(v: Double?): Color = when {
        v == null -> Muted
        v > 0 -> Up
        v < 0 -> Down
        else -> Text
    }
}

@Composable
fun TerminalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TwColors.Accent,
            onPrimary = Color.Black,
            background = TwColors.Bg,
            onBackground = TwColors.Text,
            surface = TwColors.Panel,
            onSurface = TwColors.Text,
            surfaceVariant = TwColors.Card,
            onSurfaceVariant = TwColors.Muted,
            surfaceContainer = TwColors.Card,
            surfaceContainerHigh = TwColors.Input,
            outline = TwColors.Border,
            error = TwColors.Down,
        ),
        content = content,
    )
}
