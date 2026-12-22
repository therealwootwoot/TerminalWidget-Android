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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.Puls
import com.terminalwidget.app.ui.PulsFigure
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.core.Position
import com.terminalwidget.core.PulsMood
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("settings:0")) } }
        compose.waitForIdle()
        val option = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onNode(option and hasText("Rakete")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(option and hasText("Rakete")).assertIsSelected()
        compose.onRoot().captureRoboImage("build/screens/59-figur-waehlen.png")
        Display.load(app)
        assertEquals(PulsFigure.ROCKET, Display.style.figure)
    }
}
