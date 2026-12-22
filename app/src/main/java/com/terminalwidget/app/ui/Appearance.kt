package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

internal enum class Module(val label: String) {
    DEPOT(tr("Depot")), MARKET(tr("Marktüberblick")), LIST("Watchlist"),
    ALERTS(tr("Alarme")), EVENTS(tr("Termine")), SYNC(tr("Synchronisierung")),
    REGIME(tr("Marktbreite")), RISK(tr("Depotstreuung"))
}

internal data class Appearance(
    val theme: Int = 0, val accent: Int = 0, val compact: Boolean = false,
    /** light while Android is in light mode, otherwise [theme] */
    val auto: Boolean = false,
    val modules: List<Module> = Module.entries,
) {
    val gap get() = if (compact) 8.dp else 14.dp
    val inset get() = if (compact) 10.dp else 16.dp
}

internal object Display {
    var style by mutableStateOf(Appearance())
        private set
    const val LIGHT = 3
    /** whether Android itself is in dark mode */
    private var systemDark by mutableStateOf(true)
    /** the scheme on the screen right now */
    val shade: Int get() = when {
        !style.auto -> style.theme
        !systemDark -> LIGHT
        else -> style.theme.takeIf { it != LIGHT } ?: 0
    }
    val light: Boolean get() = shade == LIGHT
    private val darkAccents = listOf(Color(0xFF61CAFF), Color(0xFF52E2CB), Color(0xFFC7ABFF), Color(0xFFFFC56F))
    private val lightAccents = listOf(Color(0xFF0B6BCB), Color(0xFF0F7F6E), Color(0xFF7443C7), Color(0xFF8F5A00))
    val accents get() = if (light) lightAccents else darkAccents
    fun load(context: Context) {
        val p = context.getSharedPreferences("tw_ui", 0)
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        systemDark = night != android.content.res.Configuration.UI_MODE_NIGHT_NO
        val order = p.getString("modules", null)?.split(',')?.mapNotNull { name ->
            Module.entries.find { it.name == name }
        }?.distinct().orEmpty()
        style = Appearance(p.getInt("theme", 0).coerceIn(0, LIGHT), p.getInt("accent", 0).coerceIn(accents.indices),
            p.getBoolean("compact", false), p.getBoolean("theme_auto", false), order.ifEmpty { Module.entries })
    }
    fun save(context: Context, next: Appearance) {
        style = next
        context.getSharedPreferences("tw_ui", 0).edit().putInt("theme", next.theme)
            .putInt("accent", next.accent).putBoolean("compact", next.compact).putBoolean("theme_auto", next.auto)
            .putString("modules", next.modules.joinToString(",") { it.name }).apply()
    }
}

@Composable
internal fun AppearanceSettings() {
    val context = LocalContext.current
    val s = Display.style
    Group(TwIcons.Widget, tr("Darstellung")) {
        LanguageChoice()
        Text(tr("Farbschema"), style = TwType.Label)
        Segmented(listOf(tr("Nacht"), tr("Graphit"), "OLED", tr("Hell")), s.theme, { Display.save(context, s.copy(theme = it)) })
        SwitchRow(tr("Hell, wenn Android hell ist"), s.auto, tr("Tagsüber hell, abends dunkel, so wie es in Android eingestellt ist. Im Dunkeln gilt das Farbschema oben.")) { Display.save(context, s.copy(auto = it)) }
        Text(tr("Akzent"), style = TwType.Label)
        Segmented(listOf(tr("Blau"), tr("Mint"), tr("Flieder"), "Gold"), s.accent, { Display.save(context, s.copy(accent = it)) })
        Text(tr("Informationsdichte"), style = TwType.Label)
        Segmented(listOf(tr("Komfort"), tr("Kompakt")), if (s.compact) 1 else 0, { Display.save(context, s.copy(compact = it == 1)) })
    }
}

/** Changing the language starts the app again. */
@Composable
internal fun LanguageChoice() {
    val context = LocalContext.current
    val keys = listOf("de", "en", "system")
    Text(tr("Sprache"), style = TwType.Label, color = TwColors.Text)
    Segmented(listOf("Deutsch", "English", tr("Wie Android")), keys.indexOf(com.terminalwidget.app.TwApp.setting(context)).coerceAtLeast(0), {
        com.terminalwidget.app.TwApp.switchLanguage(context, keys[it])
    })
}

@Composable
internal fun DashboardEditor(close: () -> Unit) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(Display.style.modules) }
    TwSheet(onDismissRequest = close, title = { Text(tr("Übersicht anpassen")) }, text = {
        Column {
            (order + (Module.entries - order.toSet())).forEach { module ->
                val i = order.indexOf(module)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(i >= 0, { order = if (it) order + module else order - module },
                        enabled = i < 0 || order.size > 1, modifier = Modifier.semantics { contentDescription = module.label })
                    Text(module.label, Modifier.weight(1f), style = TwType.Body)
                    if (i >= 0) for (delta in listOf(-1, 1)) {
                        val target = i + delta
                        IconButton(onClick = {
                            order = order.toMutableList().apply { add(target, removeAt(i)) }
                        }, enabled = target in order.indices, modifier = Modifier.semantics {
                            contentDescription = module.label + if (delta < 0) tr(" nach oben") else tr(" nach unten")
                        }) { Text(if (delta < 0) "↑" else "↓", style = TwType.Title) }
                    }
                }
            }
        }
    }, confirmButton = {
        Button(onClick = { Display.save(context, Display.style.copy(modules = order)); close() }) { Text(tr("Speichern")) }
    }, dismissButton = { TextButton(onClick = { order = Module.entries }) { Text(tr("Standard")) } })
}
