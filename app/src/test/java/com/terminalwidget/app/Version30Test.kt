package com.terminalwidget.app

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.ChartLineActions
import com.terminalwidget.app.ui.ChartScreen
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.PulsTrick
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin

@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class Version30Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val names = listOf("NVDA", "MSFT", "SAP.DE", "AMD", "AMZN", "AAPL", "ASML.AS", "SIE.DE", "TSLA", "META", "^GDAXI", "BTC-USD")
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Before fun seed() {
        val store = Store(app)
        store.watchlist = names
        store.quotes = names.mapIndexed { i, s ->
            val prev = 100.0 + i * 17; val price = prev * (1 + (i % 5 - 2) * 0.011)
            Quote(s, "$s Company", "USD", price, prev, spark = List(40) { prev + (price - prev) * it / 39 + sin(it / 3.0) * prev / 150 } + price)
        }.associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08))
        store.positions = listOf(Position("NVDA", 60.0, 90.0, "USD"), Position("MSFT", 30.0, 110.0, "USD"), Position("SAP.DE", 20.0, 120.0, "USD"),
            Position("AMD", 9.0, 140.0, "USD"), Position("AMZN", 1.0, 160.0, "USD"))
        store.transactions = listOf(Transaction("t1", "2026-03-04", "NVDA", Transaction.BUY, 60.0, 90.0, 4.9, "USD"))
        store.lastUpdate = System.currentTimeMillis()
    }

    @After fun reset() { app.getSharedPreferences("tw_ui", 0).edit().clear().commit(); Display.load(app) }

    private fun show(target: String): AppViewModel {
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow(target)) } }
        compose.waitForIdle()
        return vm
    }

    @Test fun tenValuesWithoutScrolling() {
        show("watchlist")
        for (s in names.take(10)) compose.onAllNodesWithContentDescription("$s, ", substring = true).onFirst().assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screens/70-watchlist-zehn.png")
    }

    @Test fun watchlistTools() {
        show("watchlist")
        compose.onNodeWithContentDescription("Filter, Sortieren, Hinzufügen").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/screens/71-watchlist-werkzeuge.png")
        compose.onAllNodesWithText("Heatmap").onFirst().performClick()
        compose.onAllNodesWithText("Fertig").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Im Depot, Größe nach Anteil").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Kleinere Anteile").onFirst().assertExists()
        compose.onRoot().captureRoboImage("build/screens/72-heatmap-anteile.png")
    }

    @Test fun fourGroupsReachEveryPageOfTheDepot() {
        show("depot")
        for ((group, pages) in listOf("Buchungen" to listOf("Buchungen", "Cash"), "Auswertung" to listOf("Entwicklung", "Risiko", "Rückblick", "Dividenden", "Jahre & Steuer"),
            "Planung" to listOf("Sparpläne", "Rebalancing", "Labor"))) {
            compose.onAllNodes(tab and hasText(group)).onFirst().performClick()
            compose.waitForIdle()
            for (p in pages) compose.onAllNodes(tab and hasText(p)).onFirst().assertExists()
        }
    }

    private fun series(): ChartSeries {
        val now = System.currentTimeMillis() / 1000
        val bars = List(200) { i -> val c = 120 + 14 * sin(i / 17.0) + i * 0.06; Bar(now - (200 - i) * 7 * 3600L, c, c - 0.8, c + 1.4, c - 1.6, 1e6 + (i % 9) * 2e5) }
        return ChartSeries("NVDA", "NVIDIA", "USD", "NasdaqGS", bars.last().close, bars.last().close - 1, now, -18000, bars)
    }

    private fun chart(options: ChartOptions = ChartOptions(showMacd = true), onAlert: (String, Double, String) -> Unit = { _, _, _ -> }) {
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { androidx.compose.foundation.layout.Box(Modifier.background(TwColors.Bg)) {
            ChartScreen(ChartState("NVDA", Timeframe.M1, series(), options = options), vm.state.collectAsState().value, {}, {}, {}, {}, {}, onFullscreen = {}, onCompare = {},
                lines = ChartLineActions({ _, _, _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> }), onAlertAt = onAlert)
        } } }
        compose.waitForIdle()
    }

    @Test fun chartTools() {
        chart()
        compose.onRoot().captureRoboImage("build/screens/73-chart.png")
        compose.onNodeWithText("Werkzeuge").performScrollTo().performClick()
        compose.waitForIdle()
        for (l in listOf("Bollinger", "VWAP", "Logarithmisch", "Heikin-Ashi", "Linie zeichnen …", "Vergleichen mit …")) compose.onAllNodesWithText(l).onFirst().assertExists()
        captureScreenRoboImage("build/screens/74-chart-werkzeuge.png")
    }

    @Test fun placesAnAlertInTheChart() {
        var got: Triple<String, Double, String>? = null
        chart(ChartOptions()) { c, p, cur -> got = Triple(c, p, cur) }
        val price = Store(app).quotes["NVDA"]!!.price
        compose.onAllNodesWithText("Alarm").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        repeat(3) { compose.onNodeWithContentDescription("Zielkurs ein Prozent höher").performClick() }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/75-alarm-linie.png")
        compose.onNodeWithText("Alarm setzen").performClick()
        assertEquals(">=", got!!.first)
        assertEquals(price * 1.03, got!!.second, 0.01)
        assertEquals("USD", got!!.third)
    }

    @Test fun bookingSuggestsAndAddsUp() {
        show("booking")
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("nvd")
        compose.waitForIdle()
        compose.onAllNodesWithText("NVDA Company").onFirst().performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction() and hasText("Stück")).performTextInput("10")
        compose.waitForIdle()
        compose.onNodeWithText("Aktueller Kurs eingesetzt").assertExists()
        compose.onNodeWithText("978,00 $").assertExists()
        captureScreenRoboImage("build/screens/76-buchung-neu.png")
        compose.onNodeWithContentDescription("Kalender öffnen").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/screens/77-buchung-kalender.png")
        compose.onNodeWithContentDescription("Voriger Monat").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("15").onFirst().performClick()
        compose.waitForIdle()
        val day = java.time.LocalDate.now().minusMonths(1).withDayOfMonth(15)
        compose.onNodeWithText(I18n.date(day.toString())).assertExists()
    }

    @Test fun settingsSearchFindsASwitch() {
        show("settings:HUB")
        compose.onNode(hasSetTextAction()).performTextInput("begrüßt")
        compose.waitForIdle()
        compose.onAllNodesWithText("Puls begrüßt dich").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Wo Puls erscheint").onFirst().assertExists()
        compose.onRoot().captureRoboImage("build/screens/78-einstellungen-puls.png")
    }

    /** Halfway between two timeframes the line lies between the old and the new one, and it ends where it belongs. */
    @Test fun lineFlowsBetweenTimeframes() {
        val state = androidx.compose.runtime.mutableStateOf(ChartState("NVDA", Timeframe.M1, series(), options = ChartOptions(showSma = false, showVwap = false)))
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { androidx.compose.foundation.layout.Box(Modifier.background(TwColors.Bg)) {
            ChartScreen(state.value, vm.state.collectAsState().value, {}, {}, {}, {}, {})
        } } }
        compose.waitForIdle()
        // drawn once, so that there is an old line to start from
        compose.onRoot().captureRoboImage("build/tmp/before.png")
        // while the next one loads the old chart stays
        state.value = ChartState("NVDA", Timeframe.Y1, null, loading = true, options = state.value.options)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(64)
        compose.onAllNodesWithContentDescription("Kurschart", substring = true).onFirst().assertExists()
        val s = series()
        state.value = ChartState("NVDA", Timeframe.Y1, s.copy(bars = s.bars.mapIndexed { i, b -> b.copy(close = 100 + i * 0.3) }), options = state.value.options)
        compose.mainClock.advanceTimeBy(280)
        compose.onRoot().captureRoboImage("build/screens/86-chart-wechsel.png")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/87-chart-nachher.png")
    }

    /** The running figure must arrive: a price that stops halfway would be a wrong price. */
    @Test fun liveAmountEndsOnTheValue() {
        val value = androidx.compose.runtime.mutableStateOf(100.0)
        compose.setContent { TerminalTheme { androidx.compose.foundation.layout.Column(Modifier.background(TwColors.Bg)) {
            for (still in listOf(false, true)) com.terminalwidget.app.ui.LiveAmount(value.value, "live test $still", com.terminalwidget.app.ui.TwType.Hero, still = still) { "%.2f".format(java.util.Locale.ROOT, it) }
        } } }
        for (v in listOf(100.0, 180.0, 40.0)) {
            value.value = v
            compose.waitForIdle()
            val file = java.io.File("build/tmp/live.png")
            compose.onRoot().captureRoboImage(file.path)
            // the running figure stands above the one that never runs: both halves are the same picture
            val img = android.graphics.BitmapFactory.decodeFile(file.path)
            val h = img.height / 2
            val other = (0 until h).sumOf { y -> (0 until img.width).count { x -> img.getPixel(x, y) != img.getPixel(x, y + h) } }
            org.junit.Assert.assertEquals("$v", 0, other)
        }
    }

    @Test fun greetsOncePerOpening() {
        com.terminalwidget.app.ui.Greeting.again()
        compose.mainClock.autoAdvance = false
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("home")) } }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithText("Schön, dass du da bist!").assertExists()
        compose.onRoot().captureRoboImage("build/screens/88-begruessung.png")
        compose.mainClock.advanceTimeBy(5000)
        compose.onNodeWithText("Schön, dass du da bist!").assertDoesNotExist()
        assertTrue(!com.terminalwidget.app.ui.Greeting.take())
    }

    @Test fun greetingCanBeSwitchedOff() {
        com.terminalwidget.app.ui.Greeting.again()
        Display.save(app, Display.style.copy(greet = false))
        assertTrue(!com.terminalwidget.app.ui.Greeting.take())
    }

    /** Six moments of every trick, on a strong day and on a bad one. */
    @Test fun tricks() {
        compose.setContent { TerminalTheme { Column(Modifier.background(TwColors.Bg).padding(8.dp)) {
            for (figure in PulsFigure.entries) for (mood in listOf(PulsMood.DANCE, PulsMood.SHIVER)) Row {
                for (k in 0..5) Canvas(Modifier.padding(4.dp).width(56.dp).height(74.dp)) { with(PulsTrick) { draw(figure, mood, length(figure, mood) * (0.08f + k * 0.16f)) } }
            }
        } } }
        compose.onRoot().captureRoboImage("build/screens/79-puls-kunststuecke.png")
    }

    @Test fun designs() {
        for (i in 0..9) assertTrue(Display.schemes[i].isNotBlank())
        assertEquals(Display.schemes.indices.toList(), Display.order.sorted())
    }

    private fun design(i: Int, name: String, target: String) { Display.save(app, Display.withScheme(i)); show(target); compose.mainClock.advanceTimeBy(1500); compose.waitForIdle(); compose.onRoot().captureRoboImage("build/screens/$name.png") }
    @Test fun aurora() = design(0, "80-nordlicht", "home")
    @Test fun crystal() = design(1, "81-kristall", "depot")
    @Test fun gold() = design(2, "82-schwarzgold", "home")
    @Test fun clear() = design(3, "83-klar", "watchlist")
    @Test fun newspaper() = design(8, "84-zeitung", "home")
    @Test fun terminal() = design(9, "85-terminal", "watchlist")
}
