package com.terminalwidget.app

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.ui.ChartPuls
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.WeekPages
import com.terminalwidget.core.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Version26Test {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = app.getSharedPreferences("tw_ui", 0)

    @After fun reset() {
        prefs.edit().clear().commit()
        Display.load(app)
    }

    @Test fun previousLineAndDisabledMasterSurviveUpdate() {
        prefs.edit().putString("puls_figure", "LINE").putBoolean("puls", false).commit()
        Display.load(app)
        assertEquals(PulsFigure.ROCKET, Display.style.figure)
        assertFalse(Display.style.puls)
        assertTrue(Display.style.watchPuls && Display.style.weekStory)
        Display.save(app, Display.style.copy(watchPuls = false, weekStory = false))
        Display.load(app)
        assertFalse(Display.style.watchPuls || Display.style.weekStory)
        assertTrue(Display.style.chartPuls)
        compose.setContent { TerminalTheme { ChartPuls("TEST", 5.0) } }
        compose.onNodeWithContentDescription(TickerMood.SOAR.label).assertDoesNotExist()
    }

    @Test fun chartOnlySpeaksOnTap() {
        Display.save(app, Display.style.copy(puls = true, figure = PulsFigure.ROCKET, play = Playfulness.CLEAR))
        val saying = PulsFigure.ROCKET.saying(5.0, Playfulness.CLEAR, BadDayTone.CHEER)!!
        compose.setContent { TerminalTheme { ChartPuls("TEST", 5.0) } }
        compose.onNodeWithText(saying).assertDoesNotExist()
        compose.onNodeWithContentDescription(TickerMood.SOAR.label).performClick()
        compose.onNodeWithText(saying).assertIsDisplayed()
    }

    @Test fun onlyLastPageCountsAsRead() {
        val sunday = LocalDate.of(2027, 1, 3)
        val week = WeekStory(sunday, emptyList(), listOf("TEST"),
            mapOf("TEST" to (2L..6L).map { DayRange(sunday.toEpochDay() - it, 1.0, 1.0) }))
        var seen = false
        compose.setContent { TerminalTheme { WeekPages(week, onClose = {}, onRead = { seen = true }) } }
        fun next() = compose.onNodeWithText(tr("Weiter")).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText(tr("Dein Depot")).assertExists()
        next()
        compose.onNodeWithText(tr("Deine Watchlist")).assertExists()
        compose.runOnIdle { assertFalse(seen) }
        next()
        compose.onNodeWithText(tr("Fazit zur Watchlist")).assertExists()
        compose.onNodeWithText(tr("Fertig")).assertExists()
        compose.runOnIdle { assertTrue(seen) }
    }
}
