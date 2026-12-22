package com.terminalwidget.app

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.app.data.CloudStatus
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.Puls
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.app.ui.pressable
import com.terminalwidget.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class Version20Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun quote(sym: String, name: String, cur: String, price: Double, prev: Double) =
        Quote(sym, name, cur, price, prev, spark = List(40) { prev + (price - prev) * it / 39 + sin(it / 3.0) * prev / 150 } + price)

    @Before fun seed() {
        val store = Store(app)
        store.watchlist = listOf("NVDA", "MSFT", "SAP.DE")
        store.quotes = listOf(quote("NVDA", "NVIDIA", "USD", 135.5, 130.8), quote("MSFT", "Microsoft", "USD", 467.3, 458.7), quote("SAP.DE", "SAP", "EUR", 241.1, 238.2)).associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08))
        store.positions = listOf(Position("NVDA", 40.0, 98.2, "USD"), Position("MSFT", 12.0, 380.0, "USD"), Position("SAP.DE", 25.0, 180.5, "EUR"))
        store.cash = CashAccount(true, "USD", entries = listOf(CashEntry("c1", "2026-01-02", CashAccount.START, 1080.0, "USD")))
        store.lastUpdate = System.currentTimeMillis()
    }

    @After fun reset() {
        app.getSharedPreferences("tw_ui", 0).edit().clear().commit()
        Display.load(app)
        CloudManager.status.value = CloudStatus()
    }

    private fun show(tab: String?) {
        val vm = AppViewModel(app)
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow(tab)) } }
        compose.waitForIdle()
    }

    private fun scheme(i: Int, name: String, tab: String) {
        Display.save(app, Display.withScheme(i))
        show(tab)
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun sunset() = scheme(4, "50-abendrot", "home")
    @Test fun ocean() = scheme(5, "51-ozean", "depot")
    @Test fun forest() = scheme(6, "52-wald", "watchlist")
    @Test fun peach() = scheme(7, "53-pfirsich", "home")

    @Test fun choosesASchemeInTheSettings() {
        show("settings:DESIGN")
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onNode(option and hasText("Ozean")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(option and hasText("Ozean")).assertIsSelected()
        assertEquals(5, Display.shade)
        assertEquals(Display.OWN, Display.style.accent)
        compose.onRoot().captureRoboImage("build/screens/54-darstellung.png")
        // every design brings its own accent
        compose.onNode(option and hasText("Kristall")).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Display.OWN, Display.style.accent)
        Display.load(app)
        assertEquals(1, Display.shade)
    }

    @Test fun mascotCanBeSwitchedOff() {
        show("home")
        compose.onAllNodesWithContentDescription("Puls tanzt").assertCountEquals(1)
        Display.save(app, Display.style.copy(puls = false))
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Puls tanzt").assertCountEquals(0)
        Display.load(app)
        assertFalse(Display.style.puls)
    }

    @Test fun mascotFaces() {
        compose.setContent { TerminalTheme { Column(Modifier.background(TwColors.Card).padding(16.dp)) { PulsMood.entries.forEach { Puls(it, Modifier.padding(8.dp), 180.dp, PulsFigure.ROCKET); Text(it.label, color = TwColors.Muted) } } } }
        compose.onRoot().captureRoboImage("build/screens/55-puls.png")
    }

    @Test fun vibrationCanBeSwitchedOff() {
        var ticks = 0
        val device = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { ticks++ } }
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalHapticFeedback provides device) {
                TerminalTheme { Text("Tippen", Modifier.pressable({})) }
            }
        }
        compose.onNodeWithText("Tippen").performClick()
        assertEquals(1, ticks)
        Display.save(app, Display.style.copy(haptic = false))
        compose.waitForIdle()
        compose.onNodeWithText("Tippen").performClick()
        assertEquals(1, ticks)
    }

    @Test fun lastQuotesAreThereBeforeTheNetwork() {
        Store(app).prefs.edit().putString("market.cache", StateCodec.encodeQuotes(listOf(quote("^GSPC", "S&P 500", "USD", 6800.0, 6750.0)))).commit()
        val vm = AppViewModel(app)
        assertEquals(6800.0, vm.markets.market.value.quotes.getValue("^GSPC").price, 0.0)
        assertEquals(135.5, vm.state.value.quotes.getValue("NVDA").price, 0.0)
    }

    /** Cash of a dollar account stands in euros like every figure beside it, nothing floats over the values. */
    @Test fun depotCard() {
        show("depot")
        compose.onAllNodesWithText("1.000,00 €").onFirst().assertExists()
        compose.onAllNodesWithText("1.080,00 $").onFirst().assertExists()
        compose.onAllNodesWithContentDescription("Hinzufügen").assertCountEquals(0)
        compose.onAllNodesWithText("Hinzufügen").assertCountEquals(1)
    }

    @Test fun syncPreviewAsksAboutDeletions() {
        val revision = Revision(110, "a".repeat(64))
        Store(app).prefs.edit().putBoolean("cloud.connected", true).putLong("cloud.revision", 103).putString("cloud.message", "Bitte Vorschau prüfen").commit()
        CloudManager.status.value = CloudStatus(connected = true, revision = 103, review = SyncPlan(revision, "f", listOf(
            Difference(Dataset.ACCOUNT, Direction.REVIEW, 9, 11, 0, 2, "Buchungen", Removal(true, "2 Buchungen"))), false))
        show("sync")
        compose.onNodeWithText("2 Buchungen am Handy gelöscht. Auch in der Cloud löschen?").performScrollTo()
        compose.onNodeWithText("Auch löschen").assertExists()
        compose.onNodeWithText("Zurückholen").performScrollTo()
        assertTrue(compose.onAllNodesWithText("Handy behalten").fetchSemanticsNodes().isEmpty())
        compose.onRoot().captureRoboImage("build/screens/56-sync-geloescht.png")
    }
}
