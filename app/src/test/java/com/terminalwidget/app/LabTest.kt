package com.terminalwidget.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.FxHistory
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** The pages of the lab with made-up prices, and their pictures in app/build/screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class LabTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val today = LocalDate.now()

    @Before fun seed() {
        val store = Store(app)
        store.positions = listOf(Position("NVDA", 40.0, 98.2, "USD"), Position("MSFT", 12.0, 380.0, "USD"), Position("SAP.DE", 25.0, 180.5, "EUR"))
        store.quotes = listOf(Quote("NVDA", "NVIDIA", "USD", 129.5, 130.8), Quote("MSFT", "Microsoft", "USD", 467.3, 458.7), Quote("SAP.DE", "SAP", "EUR", 241.1, 238.2)).associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08))
        store.transactions = listOf(
            Transaction("t1", today.minusDays(600).toString(), "NVDA", Transaction.BUY, 40.0, 98.2, 4.9, "USD"),
            Transaction("t2", today.minusDays(400).toString(), "MSFT", Transaction.BUY, 12.0, 380.0, 4.9, "USD"),
            Transaction("t3", today.minusDays(200).toString(), "SAP.DE", Transaction.BUY, 25.0, 180.5, 4.9, "EUR"))
    }

    private fun prices(seed: Long, from: LocalDate, vol: Double, currency: String = "USD", end: Double = 100.0): DailyHistory {
        val own = java.util.Random(seed); val market = java.util.Random(99)
        val dates = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.filter { it.dayOfWeek.value <= 5 }.map { it.toString() }.toList()
        var p = 100.0
        val closes = dates.map { p *= 1 + 0.0004 + vol * (0.6 * market.nextGaussian() + 0.8 * own.nextGaussian()); p }
        return DailyHistory(dates, closes.map { it / p * end }, currency)
    }

    private fun risk() = today.minusYears(3).let { d -> AnalysisFeature.RiskData(false, 3, "URTH",
        mapOf("NVDA" to prices(1, d, 0.02), "MSFT" to prices(2, d, 0.012), "SAP.DE" to prices(3, d, 0.011)), prices(5, d, 0.008), 1, listOf("MSFT", "NVDA", "SAP.DE")) }

    private fun show(content: @Composable (AppState) -> Unit) {
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { Box(Modifier.background(TwColors.Bg)) { content(vm.state.collectAsState().value) } } }
    }

    /** Results are worked out in the background. */
    private fun waitFor(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun picture(name: String) { compose.waitForIdle(); compose.onRoot().captureRoboImage("build/screens/$name.png") }

    @Test fun check() {
        show { com.terminalwidget.app.ui.CheckView(it, risk()) {} }
        waitFor("Punkte von 100"); picture("40-depot-check")
        compose.onNodeWithText("Wirksam etwa", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun crisis() {
        val d = LocalDate.of(2000, 3, 1)
        // SAP is old enough for every crisis, NVIDIA only starts in 2015 and has to be estimated before
        val data = LabFeature.CrisisData(false, mapOf("NVDA" to prices(1, LocalDate.of(2015, 1, 1), 0.02), "SAP.DE" to prices(3, d, 0.011, "EUR"), "MSFT" to prices(2, d, 0.012)),
            prices(5, d, 0.008), 1, listOf("MSFT", "NVDA", "SAP.DE"))
        show { com.terminalwidget.app.ui.CrisisView(it, data) {} }
        waitFor("Finanzkrise"); picture("41-krisentest")
        compose.onAllNodesWithText("Finanzkrise").onFirst().performScrollTo().performClick()
        waitFor("geschätzt mit Beta"); picture("41b-krisentest-offen")
        compose.onNodeWithText("geschätzt mit Beta", substring = true).assertExists()
    }

    @Test fun travel() {
        val h = prices(5, today.minusYears(10), 0.008)
        show { com.terminalwidget.app.ui.TravelView(it, LabFeature.TravelData("URTH", 10, history = h)) { _, _ -> } }
        waitFor("Alles am Anfang"); picture("42-zeitreise")
        compose.onNodeWithText("Gebühr %").performTextInput("60")
        waitFor("Die Gebühr muss")
    }

    @Test fun future() {
        show { com.terminalwidget.app.ui.FutureView(it, risk()) }
        compose.onNodeWithText("Ziel (optional)").performTextInput("300000")
        waitFor("Für 80 % Chance"); picture("43-finanzplanung")
        compose.onNodeWithText("Eigene Annahme").performScrollTo().performClick()
        waitFor("1000 Verläufe mit deiner Annahme")
    }

    @Test fun replay() {
        val d = today.minusDays(620)
        val store = Store(app)
        val data = AnalysisFeature.AnalysisData(false, mapOf("NVDA" to prices(1, d, 0.02, end = 129.0), "MSFT" to prices(2, d, 0.012, end = 467.0), "SAP.DE" to prices(3, d, 0.011, "EUR", 241.0)),
            FxHistory(mapOf("USD" to prices(8, d, 0.002, "USD", 1.08)), store.fx), transactions = store.transactions, loadedAt = 1)
        show { com.terminalwidget.app.ui.ReplayView(it, data) }
        waitFor("DAS LAG IM DEPOT"); picture("44-rueckspielung")
        compose.onNodeWithText("Davor").performScrollTo().performClick()
        waitFor("AN DIESEM TAG GEBUCHT")
        compose.onNodeWithText("Kauf SAP.DE").assertExists()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Abspielen").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Pause").assertExists().performClick()
        compose.mainClock.autoAdvance = true
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun lightSmallLargeFont() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        app.getSharedPreferences("tw_ui", 0).edit().putInt("theme", 3).commit()
        com.terminalwidget.app.ui.Display.load(app)
        try {
            show { com.terminalwidget.app.ui.FutureView(it, risk()) }
            waitFor("Schlechter Verlauf"); picture("46-hell-finanzplanung")
        } finally {
            app.getSharedPreferences("tw_ui", 0).edit().clear().commit()
            com.terminalwidget.app.ui.Display.load(app)
        }
    }

    /** The search opens a page of the lab directly. */
    @Test fun target() {
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("lab:Travel")) } }
        waitFor("Einmalig")
        compose.onAllNodesWithText("Zeitreise").onFirst().assertExists()
        picture("45-labor")
    }
}
