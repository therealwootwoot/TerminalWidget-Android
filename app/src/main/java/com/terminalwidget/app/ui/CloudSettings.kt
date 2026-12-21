package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.core.*
import java.text.DateFormat
import java.util.Date

@Composable
fun CloudSettings(vm: AppViewModel) {
    val context = LocalContext.current.applicationContext
    val status by CloudManager.status.collectAsState()
    LaunchedEffect(Unit) { CloudManager.observe(context) }
    Group(TwIcons.Globe, "Cloud-Sync · Supabase", "Mit dem Konto des PCs verbinden. Der erste Stand muss vom PC kommen. Der Ordner-Sync bleibt separat.") {
        if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!status.connected) {
            var show by remember { mutableStateOf(false) }
            if (!show) SecondaryButton("Anmelden", { show = true }, Modifier.fillMaxWidth())
            else {
                var url by remember { mutableStateOf("") }
                var key by remember { mutableStateOf("") }
                var email by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                var depot by remember { mutableStateOf("main") }
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Projekt-URL") }, singleLine = true)
                OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("Publishable- oder anon-Key") }, singleLine = true)
                OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("E-Mail") }, singleLine = true)
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Passwort") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(depot, { depot = it }, Modifier.fillMaxWidth(), label = { Text("Depot-ID · main für Hauptdepot") }, singleLine = true)
                Button(onClick = {
                    vm.cloudLogin(url, key, email, password, depot)
                    password = ""
                }, enabled = !status.busy && email.isNotBlank() && password.isNotBlank() && key.isNotBlank() && url.isNotBlank()) {
                    Text("Anmelden und vergleichen")
                }
            }
        } else {
            val stamp = if (status.last == 0L) "noch nie" else DateFormat.getDateTimeInstance().format(Date(status.last))
            Text("Depot ${status.depot} · Revision ${status.revision}\nLetzter Abgleich: $stamp",
                style = TwType.Label, color = TwColors.Text)
            Text("Wartend: " + status.pending.joinToString { it.label }.ifEmpty { "keine Änderungen" } +
                " · Fehlversuche: ${status.retries}", style = TwType.Caption, color = TwColors.Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Beim Start und etwa alle 15 Minuten", Modifier.weight(1f), color = TwColors.Text, style = TwType.Label)
                Switch(status.auto, vm::cloudAuto, enabled = !status.busy && status.revision > 0)
            }
            Row {
                Button(onClick = { vm.cloudCheck() }, enabled = !status.busy) { Text("Jetzt prüfen") }
                TextButton(onClick = vm::cloudLogout, enabled = !status.busy) { Text("Lokal abmelden") }
            }
        }
        if (status.last > 0) TextButton(onClick = vm::cloudRecovery, enabled = !status.busy) {
            Text("Kopie vor letztem Cloud-Schreibvorgang laden")
        }
        if (status.paused && status.review == null && status.connected) {
            Text("Automatik pausiert. Bitte erneut prüfen.", style = TwType.Caption, color = TwColors.Warn)
        }
        if (status.message.isNotBlank()) Text(status.message, style = TwType.Label, color = TwColors.Text)
        status.review?.let { plan ->
            var choices by remember(plan.fingerprint) { mutableStateOf(emptyMap<Dataset, Direction>()) }
            var confirm by remember(plan.fingerprint) { mutableStateOf(false) }
            Text("Vorschau · Cloud-Revision ${plan.revision.number}", color = TwColors.Text, style = TwType.BodyStrong)
            Text("Die gewählte Seite ersetzt die andere pro Bereich. Fehlende Einträge werden entfernt. Beim Upload kommen Gruppensymbole auch in die Hauptliste. Vor Änderungen wird eine lokale Kopie erstellt. Bei offener Vorschau pausiert die Automatik.",
                color = TwColors.Warn, style = TwType.Caption)
            if (plan.changes.isEmpty()) Text("Keine Unterschiede", color = TwColors.Text)
            plan.changes.forEach { change ->
                val selected = choices[change.dataset] ?: change.direction
                Text(change.dataset.label, color = TwColors.Text, style = TwType.BodyStrong)
                Text("Handy ${change.local} · Cloud ${change.cloud} · nur Handy ${change.onlyLocal} · nur Cloud ${change.onlyCloud}\n${change.changed}",
                    color = TwColors.Muted, style = TwType.Caption)
                if (change.direction == Direction.REVIEW) Text("Auswahl erforderlich", color = TwColors.Warn, style = TwType.Caption)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (dir in listOf(Direction.DOWNLOAD, Direction.UPLOAD)) {
                        FilterChip(selected == dir, onClick = {
                            choices = choices + (change.dataset to dir)
                            confirm = false
                        }, label = { Text(if (dir == Direction.UPLOAD) "Handy behalten" else "Cloud behalten") })
                    }
                }
            }
            val ready = plan.changes.none { (choices[it.dataset] ?: it.direction) == Direction.REVIEW }
            Button(onClick = { confirm = true }, enabled = ready && !status.busy) { Text("Auswahl prüfen") }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Abgleich bestätigen?") },
                text = { Text(plan.changes.joinToString("\n") {
                    it.dataset.label + if ((choices[it.dataset] ?: it.direction) == Direction.UPLOAD)
                        " → Cloud (−${it.onlyCloud})" else " → Handy (−${it.onlyLocal})"
                }.ifEmpty { "Gemeinsamen Stand bestätigen" }) },
                confirmButton = { TextButton(onClick = {
                    confirm = false
                    vm.cloudCheck(Approval(plan.fingerprint, choices))
                }) { Text("Synchronisieren") } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
}
