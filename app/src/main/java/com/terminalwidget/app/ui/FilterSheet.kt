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
import com.terminalwidget.core.CustomScreen
import com.terminalwidget.core.Fmt

@Composable
internal fun FilterSheet(initial: CustomScreen, apply: (CustomScreen) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("screeners", 0) }
    var presets by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var name by remember { mutableStateOf("") }
    val labels = listOf(tr("Tag mindestens (%)"), tr("RSI höchstens"), tr("Relatives Volumen mindestens"), tr("Mindestkurs in Kurswährung"))
    fun fields(filter: CustomScreen) = listOf(filter.minChange, filter.maxRsi, filter.minVolume, filter.minPrice)
        .map { it?.toString().orEmpty() }
    var values by remember { mutableStateOf(fields(initial)) }
    var sort by remember { mutableStateOf(initial.sort) }
    var desc by remember { mutableStateOf(initial.descending) }
    val numbers = values.map { Fmt.input(it)?.takeIf(Double::isFinite) }
    fun valid(i: Int) = values[i].isBlank() || numbers[i]?.let {
        when (i) { 1 -> it in 0.0..100.0; 2, 3 -> it >= 0; else -> true }
    } == true
    val ready = labels.indices.all(::valid)
    val result = CustomScreen(numbers[0], numbers[1], numbers[2], numbers[3], sort, desc)
    TwSheet(onDismissRequest = close, title = { Text(tr("Eigener Screener")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (presets.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { key ->
                        Chip(key, name == key) {
                            CustomScreen.decode(prefs.getString(key, "").orEmpty())?.let {
                                name = key
                                values = fields(it)
                                sort = it.sort
                                desc = it.descending
                            }
                        }
                    }
                }
            }
            Text(tr("Leere Felder ignorieren. Fehlende Kennzahlen erfüllen keinen gesetzten Filter."), style = TwType.Caption)
            labels.forEachIndexed { index, label ->
                OutlinedTextField(values[index], { v -> values = values.toMutableList().apply { set(index, v) } },
                    Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) }, isError = !valid(index))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("", "Ticker", tr("Tag %"), tr("Kurs"), "RSI", "Gap", "52W-H").forEach { column ->
                    Chip(column.ifEmpty { tr("Listenfolge") }, column == sort) { sort = column }
                }
            }
            if (sort.isNotEmpty()) Segmented(listOf(tr("Aufsteigend"), tr("Absteigend")), if (desc) 1 else 0, { desc = it == 1 })
            OutlinedTextField(name, { name = it.take(35) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Vorlage (optional)")) })
            Row {
                TextButton(onClick = {
                    prefs.edit().putString(name.trim(), result.encode()).apply()
                    presets = prefs.all.keys.sorted()
                }, enabled = ready && name.isNotBlank()) { Text(if (name.trim() in presets) tr("Vorlage ersetzen") else tr("Speichern")) }
                if (name.trim() in presets) TextButton(onClick = {
                    prefs.edit().remove(name.trim()).apply()
                    presets = prefs.all.keys.sorted()
                    name = ""
                }) { Text(tr("Löschen")) }
            }
        }
    }, confirmButton = { Button(onClick = { apply(result); close() }, enabled = ready) { Text(tr("Anwenden")) } },
        dismissButton = { TextButton(onClick = close) { Text(tr("Abbrechen")) } })
}
