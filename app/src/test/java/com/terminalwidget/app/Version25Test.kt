package com.terminalwidget.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.Puls
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class Version25Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @After fun reset() {
        app.getSharedPreferences("tw_ui", 0).edit().clear().commit()
        Display.load(app)
    }

    private fun faces(name: String) {
        compose.setContent {
            TerminalTheme {
                Column(Modifier.background(TwColors.Card).padding(8.dp)) {
                    for (mood in PulsMood.entries) Row {
                        for (figure in listOf(PulsFigure.COMET, PulsFigure.ROBOT, PulsFigure.ROCKET)) Puls(mood, Modifier.padding(6.dp), 118.dp, figure)
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun figuresInTheDark() = faces("57-figuren")

    @Test fun figuresInTheLight() {
        Display.save(app, Display.withScheme(Display.LIGHT))
        faces("58-figuren-hell")
    }

    @Test fun choosesAFigureInTheSettings() {
        assertEquals(PulsFigure.COMET, Display.style.figure)
        Store(app).positions = listOf(Position("NVDA", 40.0, 98.2, "USD"))
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("settings:PULS")) } }
        compose.waitForIdle()
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onNode(option and hasText("Rakete")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(option and hasText("Rakete")).assertIsSelected()
        compose.onRoot().captureRoboImage("build/screens/59-figur-waehlen.png")
        Display.load(app)
        assertEquals(PulsFigure.ROCKET, Display.style.figure)
    }

    private fun quote(sym: String, name: String, price: Double, prev: Double) =
        Quote(sym, name, "USD", price, prev, spark = List(40) { prev + (price - prev) * it / 39 + sin(it / 3.0) * prev / 150 } + price)

    /** A depot whose positions all moved by [pct] today. */
    private fun home(pct: Double) {
        val store = Store(app)
        val move = 1 + pct / 100
        store.watchlist = listOf("NVDA", "MSFT", "AAPL")
        store.quotes = listOf(quote("NVDA", "NVIDIA", 130.0 * move, 130.0), quote("MSFT", "Microsoft", 450.0 * move, 450.0), quote("AAPL", "Apple", 210.0, 210.0)).associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08))
        store.positions = listOf(Position("NVDA", 40.0, 98.2, "USD"), Position("MSFT", 12.0, 380.0, "USD"))
        store.lastUpdate = System.currentTimeMillis()
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("home")) } }
        compose.waitForIdle()
    }

    private fun words(pct: Double) = DayWords.of(pct, Display.style.play, Display.style.badDays, LocalDate.now())

    @Test fun oneGlanceShowsDepotAndWatchlist() {
        home(4.0)
        compose.onNodeWithText("Größte Bewegung: NVDA").assertIsDisplayed()
        compose.onNodeWithText(words(4.0)!!).assertIsDisplayed()
        compose.onNodeWithText("Apple").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screens/60-ein-blick.png")
    }

    @Test fun theOverviewStaysAndComesBack() {
        home(1.0)
        compose.onAllNodesWithText("Marktüberblick").assertCountEquals(0)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Übersicht mit allen Kacheln"))
        compose.onNodeWithText("Übersicht mit allen Kacheln").performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Marktüberblick"))
        Display.load(app)
        assertFalse(Display.style.glance)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Zur Startseite „Ein Blick“"))
        compose.onNodeWithText("Zur Startseite „Ein Blick“").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Apple").assertIsDisplayed()
    }

    @Test fun badDayWithHumor() {
        Display.save(app, Display.withScheme(Display.LIGHT).copy(figure = PulsFigure.ROCKET, badDays = BadDayTone.HUMOR, play = Playfulness.CRAZY))
        home(-2.4)
        compose.onNodeWithText(words(-2.4)!!).assertIsDisplayed()
        compose.onAllNodesWithText("Alles ruhig").assertCountEquals(0)
        compose.onRoot().captureRoboImage("build/screens/61-schlechter-tag.png")
    }

    @Test fun badDayWithNumbersOnly() {
        Display.save(app, Display.style.copy(badDays = BadDayTone.NUMBERS))
        home(-2.4)
        val said = Playfulness.entries.flatMap { p -> listOf(BadDayTone.CHEER, BadDayTone.HUMOR).mapNotNull { DayWords.of(-2.4, p, it, LocalDate.now()) } }
        for (text in said) compose.onAllNodesWithText(text).assertCountEquals(0)
    }

    @Test fun choosesTheFunInTheSettings() {
        Store(app).positions = listOf(Position("NVDA", 40.0, 98.2, "USD"))
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("settings:PULS")) } }
        compose.waitForIdle()
        for (choice in listOf("Verrückt", "Humor", "Nur Zahlen")) { compose.onNodeWithText(choice).performScrollTo().performClick(); compose.waitForIdle() }
        compose.onNodeWithText("An schlechten Tagen gibt es keinen Spruch.").assertExists()
        compose.onRoot().captureRoboImage("build/screens/62-verspielt.png")
        Display.load(app)
        assertEquals(Playfulness.CRAZY, Display.style.play)
        assertEquals(BadDayTone.NUMBERS, Display.style.badDays)
    }
}
