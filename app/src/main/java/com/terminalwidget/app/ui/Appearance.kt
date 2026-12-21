package com.terminalwidget.app.ui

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
    DEPOT("Depot"), MARKET("Marktüberblick"), LIST("Watchlist"),
    ALERTS("Alarme"), EVENTS("Termine"), SYNC("Synchronisierung"),
    REGIME("Marktbreite"), RISK("Depotstreuung")
}

internal data class Appearance(
    val theme: Int = 0, val accent: Int = 0, val compact: Boolean = false,
    val modules: List<Module> = Module.entries,
) {
    val gap get() = if (compact) 8.dp else 14.dp
    val inset get() = if (compact) 10.dp else 16.dp
}

internal object Display {
    var style by mutableStateOf(Appearance())
        private set
    val accents = listOf(Color(0xFF61CAFF), Color(0xFF52E2CB), Color(0xFFC7ABFF), Color(0xFFFFC56F))
    fun load(context: Context) {
        val p = context.getSharedPreferences("tw_ui", 0)
        val order = p.getString("modules", null)?.split(',')?.mapNotNull { name ->
            Module.entries.find { it.name == name }
        }?.distinct().orEmpty()
        style = Appearance(p.getInt("theme", 0).coerceIn(0, 2), p.getInt("accent", 0).coerceIn(accents.indices),
            p.getBoolean("compact", false), order.ifEmpty { Module.entries })
    }
    fun save(context: Context, next: Appearance) {
        style = next
        context.getSharedPreferences("tw_ui", 0).edit().putInt("theme", next.theme)
            .putInt("accent", next.accent).putBoolean("compact", next.compact)
            .putString("modules", next.modules.joinToString(",") { it.name }).apply()
    }
}

@Composable
internal fun AppearanceSettings() {
    val context = LocalContext.current
    val s = Display.style
    Group(TwIcons.Widget, "Darstellung") {
        Text("Farbschema", style = TwType.Label)
        Segmented(listOf("Nacht", "Graphit", "OLED"), s.theme, { Display.save(context, s.copy(theme = it)) })
        Text("Akzent", style = TwType.Label)
        Segmented(listOf("Blau", "Mint", "Flieder", "Gold"), s.accent, { Display.save(context, s.copy(accent = it)) })
        Text("Informationsdichte", style = TwType.Label)
        Segmented(listOf("Komfort", "Kompakt"), if (s.compact) 1 else 0, { Display.save(context, s.copy(compact = it == 1)) })
    }
}

@Composable
internal fun DashboardEditor(close: () -> Unit) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(Display.style.modules) }
    TwSheet(onDismissRequest = close, title = { Text("Übersicht anpassen") }, text = {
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
                            contentDescription = module.label + if (delta < 0) " nach oben" else " nach unten"
                        }) { Text(if (delta < 0) "↑" else "↓", style = TwType.Title) }
                    }
                }
            }
        }
    }, confirmButton = {
        Button(onClick = { Display.save(context, Display.style.copy(modules = order)); close() }) { Text("Speichern") }
    }, dismissButton = { TextButton(onClick = { order = Module.entries }) { Text("Standard") } })
}
