package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.widget.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WidgetSettings() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var instances by remember { mutableStateOf(emptyList<Pair<WidgetKind, Int>>()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        val job = scope.launch { instances = withContext(Dispatchers.IO) { WidgetOptions.installed(context) } }
        onPauseOrDispose { job.cancel() }
    }
    instances.forEach { (kind, id) ->
        key(id) {
            Spacer(Modifier.height(12.dp))
            var saved by remember { mutableStateOf(WidgetOptions.read(context, id, kind)) }
            var options by remember { mutableStateOf(saved) }
            var input by remember { mutableStateOf(options.symbols.joinToString(", ")) }
            val valid = options.symbols.size <= 8 && options.symbols.all(WidgetOptions.symbolPattern::matches)
            Group(TwIcons.Widget, "${kind.title} · #$id") {
                OutlinedTextField(input, {
                    input = it
                    options = options.copy(symbols = WidgetOptions.parse(it))
                }, Modifier.fillMaxWidth(), label = { Text(tr("Symbole · leer für Standard")) }, isError = !valid,
                    supportingText = { Text(if (!valid) tr("Bis zu 8 Yahoo-Symbole, z. B. AAPL, ^GDAXI")
                        else when (kind) {
                            WidgetKind.DEPOT, WidgetKind.REPORT -> tr("Filter für Einzelwerte. Depotsummen bleiben vollständig.")
                            WidgetKind.MOVERS -> tr("Leer für Widget-Liste · nach Tagesänderung")
                            WidgetKind.FAVORITES -> tr("Leer für Favoriten")
                            WidgetKind.ALERTS -> tr("Filter für Alarme")
                            else -> tr("Bis zu 8 Yahoo-Symbole in Anzeigereihenfolge")
                        }) })
                Text(tr("Kennzahl / Auswahl"), style = TwType.Label)
                Segmented(kind.metrics, options.metric, { options = options.copy(metric = it) })
                Text(tr("Hintergrund"), style = TwType.Label)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(tr("Nacht"), "Petrol", tr("Schwarz"), "Transparent").forEachIndexed { index, name ->
                        Chip(name, options.palette == index) { options = options.copy(palette = index) }
                    }
                }
                Segmented(listOf(tr("Standard"), tr("Kompakt")), if (options.compact) 1 else 0, { options = options.copy(compact = it == 1) })
                if (kind != WidgetKind.REPORT) {
                    Text(tr("Maximale Zeilen · passend zur Widgetgröße"), style = TwType.Label)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (count in 1..8) Chip("$count", options.limit == count) { options = options.copy(limit = count) }
                    }
                }
                Button(onClick = {
                    options.save(context, id)
                    saved = options
                    scope.launch { TickerWidget.updateAll(context) }
                    if (options.symbols.isNotEmpty()) RefreshWorker.request(context)
                }, enabled = valid && options != saved) { Text(if (options == saved) tr("Gespeichert") else tr("Widget aktualisieren")) }
            }
        }
    }
}
