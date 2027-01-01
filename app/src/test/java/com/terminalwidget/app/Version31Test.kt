package com.terminalwidget.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.Module
import com.terminalwidget.app.widget.WidgetKind
import com.terminalwidget.app.widget.WidgetOptions
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class Version31Test {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val ui get() = context.getSharedPreferences("tw_ui", 0)

    @After fun reset() {
        ui.edit().clear().commit()
        Display.load(context)
    }

    @Test fun existingDashboardRemainsIntactAndNavigationCannotLoseATab() {
        ui.edit().clear().putString("modules", "LIST,DEPOT").putBoolean("compact", true)
            .putString("navigation", "Depot,Settings,Depot,obsolete").commit()
        Display.load(context)
        val before = Display.style
        assertEquals(listOf(Module.LIST, Module.DEPOT), before.modules)
        assertTrue(before.compact)
        assertFalse(before.expert)
        assertEquals(Tab.Depot, before.navigation.first())
        assertEquals(Tab.entries - Tab.Settings, before.navigation.sortedBy { it.ordinal })
        Display.save(context, before.copy(font = 3, expert = true, shortcuts = false))
        Display.favorite(context, "ABC")
        Display.favorite(context, "XYZ")
        Display.favorite(context, "ABC")
        Display.load(context)
        assertEquals(before.copy(font = 3, expert = true, shortcuts = false, favorites = listOf("XYZ")), Display.style)
    }

    @Test fun newWidgetsKeepIndependentContentAndLayout() {
        val pinned = WidgetOptions(listOf("ABC"), compact = true, metric = 1, limit = 2)
        val losers = WidgetOptions(listOf("DEF", "XYZ"), palette = 2, metric = 2, limit = 1)
        pinned.save(context, 41)
        losers.save(context, 42)
        assertEquals(pinned, WidgetOptions.read(context, 41, WidgetKind.FAVORITES))
        assertEquals(losers, WidgetOptions.read(context, 42, WidgetKind.MOVERS))
    }
}
