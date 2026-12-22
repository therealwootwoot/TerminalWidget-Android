package com.terminalwidget.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.Store
import androidx.compose.ui.graphics.compositeOver
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.backdropLights
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.core.Alert
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What a screen reader and a finger need on every page: a name for everything that can be tapped and a target of at least
 * 48 dp, and colours that can be read in every colour scheme.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
class AccessTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun seed() {
        val store = Store(app)
        store.watchlist = listOf("NVDA", "MSFT", "SAP.DE")
        store.quotes = listOf(Quote("NVDA", "NVIDIA", "USD", 129.5, 130.8), Quote("MSFT", "Microsoft", "USD", 467.3, 458.7), Quote("SAP.DE", "SAP", "EUR", 241.1, 238.2)).associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08))
        store.positions = listOf(Position("NVDA", 40.0, 98.2, "USD"), Position("SAP.DE", 25.0, 180.5, "EUR"))
        store.transactions = listOf(Transaction("t1", "2026-03-04", "NVDA", Transaction.BUY, 40.0, 98.2, 4.9, "USD"))
        store.alerts = listOf(Alert("a1", "NVDA", "<=", 125.0, "USD"))
    }

    private val pages = listOf("overview", "home", "watchlist", "market", "events", "economy", "alerts", "chart:NVDA") +
            listOf("Positions", "Analysis", "Dividends", "Bookings", "Plans", "Rebalance", "Cash", "Years").map { "section:$it" } +
            listOf("Check", "Crisis", "Future", "Travel", "Replay").map { "lab:$it" } + com.terminalwidget.app.ui.SettingsPage.entries.map { "settings:${it.name}" }

    private fun words(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)).joinToString(" ").trim()

    @Test fun namesAndTargets() {
        val open = MutableStateFlow<String?>("home")
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, open) } }
        val problems = LinkedHashSet<String>()
        for (page in pages) {
            Display.save(app, Display.style.copy(glance = page != "overview"))
            open.value = if (page == "overview") "home" else page
            compose.waitForIdle()
            val tap = SemanticsMatcher("can be tapped") { it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsActions.SetText) }
            for (n in compose.onAllNodes(tap).fetchSemanticsNodes()) {
                val b = n.touchBoundsInRoot
                if (words(n).isEmpty()) problems += "$page: no name at ${b.left.toInt()},${b.top.toInt()} ${b.width.toInt()}x${b.height.toInt()}"
                // cut off at the edge of a scrolling area is fine: compare the full size
                if (n.size.height == 0 || n.boundsInRoot.height < n.size.height || n.boundsInRoot.width < n.size.width) continue
                if (b.height < 47.5f || b.width < 47.5f) problems += "$page: '${words(n).take(30)}' only ${b.width.toInt()}x${b.height.toInt()} dp"
            }
        }
        assertEquals("", problems.joinToString("\n"))
    }

    /** Labels of buttons, chips and tabs have to stay readable with the font Android calls "large". */
    @Test fun largeFont() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        val open = MutableStateFlow<String?>("home")
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, open) } }
        val problems = LinkedHashSet<String>()
        for (page in pages) {
            Display.save(app, Display.style.copy(glance = page != "overview"))
            open.value = if (page == "overview") "home" else page
            compose.waitForIdle()
            val label = SemanticsMatcher("is a label") { it.config.contains(SemanticsProperties.Text) && generateSequence(it) { n -> n.parent }.any { n -> n.config.contains(SemanticsActions.OnClick) } }
            for (n in compose.onAllNodes(label, useUnmergedTree = true).fetchSemanticsNodes()) {
                val layout = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
                n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)
                val l = layout.firstOrNull() ?: continue
                if (l.layoutInput.maxLines == 1 && words(n).length <= 24 && l.multiParagraph.maxIntrinsicWidth > l.layoutInput.constraints.maxWidth + 1f) problems += "$page: '${words(n)}' is cut off"
            }
        }
        assertEquals("", problems.joinToString("\n"))
    }

    private fun luminance(c: androidx.compose.ui.graphics.Color): Double {
        fun part(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * part(c.red) + 0.7152 * part(c.green) + 0.0722 * part(c.blue)
    }

    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val (x, y) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (x + 0.05) / (y + 0.05)
    }

    /** Colour of the open page at [x], [y], both in page widths. */
    private fun page(x: Float, y: Float) = backdropLights.fold(TwColors.Bg) { below, b ->
        val far = (Math.hypot((x - b.x).toDouble(), (y - b.y).toDouble()) / b.r).toFloat().coerceAtMost(1f)
        b.color.copy(alpha = b.color.alpha * (1 - far)).compositeOver(below)
    }

    @Test fun contrastInEveryScheme() {
        val problems = ArrayList<String>()
        for (shade in Display.schemes.indices) {
            app.getSharedPreferences("tw_ui", 0).edit().putInt("theme", shade).putInt("accent", Display.OWN).commit()
            Display.load(app)
            // the lights behind a page and a see-through card: every spot of a phone page counts
            val spots = if (backdropLights.isEmpty()) listOf(TwColors.Bg) else (0..10).flatMap { x -> (BAR..44).map { y -> page(x / 10f, y / 20f) } }
            fun worst(t: androidx.compose.ui.graphics.Color, over: androidx.compose.ui.graphics.Color? = null) =
                spots.minBy { contrast(t, over?.compositeOver(it) ?: it) }.let { over?.compositeOver(it) ?: it }
            val on = mapOf<String, androidx.compose.ui.graphics.Color?>("page" to null, "Card" to TwColors.Card, "Sheet" to TwColors.Sheet)
            val text = mapOf("Text" to TwColors.Text, "Muted" to TwColors.Muted, "Faint" to TwColors.Faint, "Up" to TwColors.Up, "Down" to TwColors.Down, "Warn" to TwColors.Warn, "Accent" to TwColors.Accent)
            val accents = Display.accents.withIndex().associate { "Accent ${it.index}" to it.value }
            for ((bn, b) in on) for ((tn, t) in text + accents) contrast(t, worst(t, b)).let { if (it < 4.5) problems += "scheme $shade: $tn on $bn ${"%.2f".format(it)}" }
            // the strip behind the top bar only carries its title and the time
            if (backdropLights.isNotEmpty()) for ((tn, t) in listOf("Text" to TwColors.Text, "Muted" to TwColors.Muted))
                (0..10).flatMap { x -> (0 until BAR).map { y -> page(x / 10f, y / 20f) } }.minOf { contrast(t, it) }.let { if (it < 4.5) problems += "scheme $shade: $tn on the top ${"%.2f".format(it)}" }
            // title and time of the top bar lie on the glow
            for ((tn, t) in listOf("Text" to TwColors.Text, "Muted" to TwColors.Muted)) contrast(t, TwColors.Glow).let { if (it < 4.5) problems += "scheme $shade: $tn on Glow ${"%.2f".format(it)}" }
        }
        assertEquals("", problems.joinToString("\n"))
    }

    /** The top bar ends at 0.2 page widths (88 dp of 411). */
    private val BAR = 4

    @After fun reset() { app.getSharedPreferences("tw_ui", 0).edit().clear().commit(); Display.load(app) }
}
