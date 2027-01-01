package com.terminalwidget.app.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.google.mlkit.genai.common.FeatureStatus
import com.terminalwidget.app.data.AiClient
import com.terminalwidget.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private val pretty = Json { prettyPrint = true }

private fun failure(e: Exception): String = when (e) {
    is AiClient.Problem -> e.description
    is TimeoutCancellationException, is java.net.SocketTimeoutException -> tr("Zeitlimit erreicht. Später erneut versuchen.")
    is CancellationException -> throw e
    else -> tr("KI nicht verfügbar. Verbindung und Einstellungen prüfen.")
}

@Composable
internal fun AiSettings(onSaved: ((AiConfig) -> Unit)? = null) {
    val context = LocalContext.current.applicationContext
    val current by produceState<AiConfig?>(null) { value = AiClient.config(context) }
    val initial = current ?: return
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf(initial) }
    var provider by remember { mutableStateOf(initial.provider) }
    var model by remember { mutableStateOf(initial.model) }
    var origin by remember { mutableStateOf(initial.origin.ifEmpty { "http://127.0.0.1:11434" }) }
    var token by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(emptyList<String>()) }
    var info by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var work by remember { mutableStateOf<Job?>(null) }
    var canDownload by remember { mutableStateOf(false) }
    val busy = work != null
    val config = when (provider) {
        AiProvider.GEMINI -> AiConfig(provider, model.trim())
        AiProvider.OLLAMA -> AiConfig(provider, model.trim(), origin.trim())
        else -> AiConfig(provider)
    }
    val hasKey = provider != AiProvider.GEMINI ||
        (token.isNotEmpty() && token.all { it.code in 33..126 }) || (token.isEmpty() && saved.provider == AiProvider.GEMINI)

    fun reset() {
        choices = emptyList()
        info = ""
        error = ""
        canDownload = false
    }
    fun runTask(action: suspend () -> Unit) {
        if (work != null) return
        reset()
        work = scope.launch {
            try { action() }
            catch (e: Exception) { error = failure(e) }
            finally { work = null }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { token = ""; work?.cancel() }

    Group(TwIcons.Shield, tr("KI-Analyse"), tr("Optional. Lokale Kennzahlen bleiben verfügbar. Jede Analyse startet erst nach deiner Bestätigung.")) {
        Text(tr("Aktiv · {0}", saved.provider.label), style = TwType.Label, color = TwColors.Accent)
        AiProvider.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { option ->
                    Chip(option.label, option == provider, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        if (!busy && option != provider) {
                            reset()
                            token = ""
                            provider = option
                            model = if (option == saved.provider) saved.model else ""
                        }
                    }
                }
            }
        }
        when (provider) {
            AiProvider.OFF -> Text(tr("Beim Speichern werden die KI-Konfiguration und ein gespeicherter Schlüssel entfernt."), style = TwType.Body)
            AiProvider.NANO -> {
                Text(tr("Verarbeitung auf unterstützten Geräten mit Android AICore. Der einmalige Modelldownload kann mehrere GB benötigen."), style = TwType.Body)
                OutlinedButton(enabled = !busy, onClick = {
                    val download = canDownload
                    runTask {
                        val status = AiClient.nanoStatus(download)
                        canDownload = status == FeatureStatus.DOWNLOADABLE
                        info = when (status) {
                            FeatureStatus.AVAILABLE -> tr("Modell bereit")
                            FeatureStatus.DOWNLOADABLE -> tr("Download erforderlich")
                            FeatureStatus.DOWNLOADING -> tr("Download läuft. Status später erneut prüfen.")
                            else -> tr("Gemini Nano auf diesem Gerät nicht verfügbar.")
                        }
                    }
                }) { Text(if (canDownload) tr("Modell herunterladen") else tr("Verfügbarkeit prüfen")) }
            }
            AiProvider.GEMINI -> {
                Text(tr("Anfragen gehen an Google. Für deinen API-Schlüssel können Kosten und Limits gelten. Schlüssel nur für die Gemini API freigeben."), style = TwType.Body)
                OutlinedTextField(token, { token = it.trim().take(512); reset() }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text(if (saved.provider == provider) tr("Neuer Schlüssel (optional)") else tr("API-Schlüssel")) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Text(tr("Verschlüsselt auf diesem Gerät. Ein Anbieterwechsel löscht den Schlüssel beim Speichern."), style = TwType.Caption, color = TwColors.Muted)
            }
            AiProvider.OLLAMA -> {
                Text(tr("Nur einen vertrauenswürdigen HTTPS-Server oder 127.0.0.1 verwenden. Das Modell muss bereits installiert sein."), style = TwType.Body)
                OutlinedTextField(origin, { origin = it; reset() }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text(tr("Serveradresse ohne Pfad")) }, singleLine = true, isError = !config.validOrigin())
            }
        }
        if (config.remote) {
            OutlinedTextField(model, { model = it; info = ""; error = "" }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text(tr("Modell-ID")) }, isError = model.isNotBlank() && !config.validModel(), singleLine = true)
            OutlinedButton(enabled = !busy && hasKey && config.validOrigin(), onClick = {
                runTask { choices = AiClient.models(context, config, token) }
            }) { Text(tr("Modelle abrufen")) }
            if (choices.isNotEmpty()) {
                Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                    choices.forEach { id ->
                        TextButton(onClick = { model = id; choices = emptyList() }) { Text(id) }
                    }
                }
            }
        }
        if (info.isNotEmpty()) Text(info, style = TwType.Label)
        if (error.isNotEmpty()) Text(error, style = TwType.Label, color = TwColors.Warn)
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { work?.cancel() }) { Text(tr("Abbrechen")) }
        } else PrimaryButton(tr("Speichern"), {
            runTask {
                AiClient.save(context, config, token)
                token = ""
                saved = config
                info = tr("Gespeichert")
                onSaved?.invoke(config)
            }
        }, Modifier.fillMaxWidth(), enabled = hasKey && config.validModel() && config.validOrigin())
    }
}

/** Freeze the projection at the tap, so a background refresh cannot change what was approved. */
@Composable
internal fun AiAction(label: String, subject: String, input: () -> AiAnalysis?) {
    val context = LocalContext.current.applicationContext
    var open by remember(subject) { mutableStateOf(false) }
    var snapshot by remember(subject) { mutableStateOf<AiAnalysis?>(null) }
    TextButton(onClick = { snapshot = input(); open = true }) { Text(label) }
    if (!open) return
    var config by remember { mutableStateOf<AiConfig?>(null) }
    LaunchedEffect(Unit) { config = AiClient.config(context) }
    val scope = rememberCoroutineScope()
    var work by remember { mutableStateOf<Job?>(null) }
    var editing by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val analysis = snapshot
    val selected = config
    fun close() { work?.cancel(); snapshot = null; open = false }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { close() }
    TwSheet(onDismissRequest = ::close, title = { Text(label) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                analysis == null -> Text(tr("Für diese Analyse fehlen verlässliche Daten."))
                selected == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                editing || selected.provider == AiProvider.OFF -> AiSettings { config = it; editing = false }
                else -> {
                    Text(listOf(selected.provider.label, selected.model).filter { it.isNotBlank() }.joinToString(" · "),
                        color = TwColors.Accent, style = TwType.BodyStrong)
                    Text(if (selected.remote) tr("Ziel · {0}", selected.endpoint) else tr("Auf diesem Gerät"), style = TwType.Label)
                    if (analysis.task == AiAnalysis.Task.NEWS) {
                        Text(tr("Bis zu sechs Schlagzeilen und verfügbare Auszüge. Keine Volltexte."), style = TwType.Caption)
                    }
                    if (answer.isNotEmpty()) {
                        Text(if (analysis.extractive) tr("KI-Auswahl · Originalzitate") else tr("KI-generierte Einschätzung"), style = TwType.BodyStrong)
                        Text(answer, style = TwType.Body)
                    }
                    Text(tr("KI kann sich irren. Angaben prüfen. Keine Anlageberatung oder Orderausführung."), style = TwType.Caption, color = TwColors.Muted)
                    if (error.isNotEmpty()) Text(error, color = TwColors.Warn)
                    if (work != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (answer.isEmpty() && work == null) {
                        TextButton(onClick = { editing = true; error = "" }) { Text(tr("KI-Einstellungen")) }
                    }
                    Text(tr("Daten für diese Anfrage"), style = TwType.BodyStrong)
                    Text(remember(analysis) { pretty.encodeToString(JsonObject.serializer(), analysis.facts) }, style = TwType.Caption)
                }
            }
        }
    }, dismissButton = { TextButton(onClick = ::close) { Text(if (work == null) tr("Schließen") else tr("Abbrechen")) } },
        confirmButton = {
            if (analysis != null && selected != null && !editing && selected.provider != AiProvider.OFF && answer.isEmpty() && work == null) {
                Button(onClick = {
                    error = ""
                    work = scope.launch {
                        try {
                            answer = withTimeout(90_000) { AiClient.analyze(context, selected, analysis) }
                        } catch (e: Exception) { error = failure(e) }
                        finally { work = null }
                    }
                }) { Text(if (selected.remote) tr("Daten senden") else tr("Lokal analysieren")) }
            }
        })
}
