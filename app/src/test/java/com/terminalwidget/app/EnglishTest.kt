package com.terminalwidget.app

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.core.I18n
import com.terminalwidget.core.Language
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The app in English. Labels are created once per process, so this class needs classes of its own:
 * the extra instrumented package gives it a separate Robolectric sandbox.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = EnglishApp::class, sdk = [34], qualifiers = "en-w411dp-h891dp-xhdpi", instrumentedPackages = ["com.terminalwidget.englishtest"])
class EnglishTest {
    @get:Rule val compose = createComposeRule()

    @Before fun seed() {
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        store.watchlist = listOf("NVDA", "MSFT")
        store.quotes = listOf(Quote("NVDA", "NVIDIA Corporation", "USD", 1129.54, 1130.83), Quote("MSFT", "Microsoft Corporation", "USD", 467.32, 458.75)).associateBy { it.symbol }
        store.positions = listOf(Position("NVDA", 40.0, 98.2, "USD"))
        store.lastUpdate = System.currentTimeMillis()
    }

    private fun shot(name: String, target: String, expect: String) {
        assertEquals(Language.EN, I18n.language)
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow(target)) } }
        compose.waitForIdle()
        compose.onAllNodesWithText(expect).onFirst().assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun depot() = shot("40-english-portfolio", "depot", "Portfolio")
    @Test fun alerts() = shot("41-english-alerts", "alerts", "Alerts")
    @Test fun settings() = shot("42-english-settings", "settings:3", "Notifications")
    @Test fun widgetName() = assertEquals("Terminal Portfolio", ApplicationProvider.getApplicationContext<Application>().getString(R.string.depot_widget_name))
}

class EnglishApp : Application() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        I18n.language = Language.EN
    }
}
