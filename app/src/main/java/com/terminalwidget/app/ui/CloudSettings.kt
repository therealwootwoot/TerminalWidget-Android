package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.core.*

@Composable
fun CloudSettings(vm: AppViewModel) {
    val context = LocalContext.current.applicationContext
    val status by CloudManager.status.collectAsState()
    LaunchedEffect(Unit) { CloudManager.observe(context) }
    Group(TwIcons.Globe, "Cloud-Sync · Supabase", tr("Mit dem Konto des PCs verbinden. Der erste Stand muss vom PC kommen. Der Ordner-Sync bleibt separat.")) {
        if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.message.isNotBlank()) Text(status.message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = TwType.Label, color = TwColors.Text)
        if (!status.connected) {
            var show by remember { mutableStateOf(false) }
            if (!show) SecondaryButton(tr("Anmelden"), { show = true }, Modifier.fillMaxWidth())
            else CloudAccount(vm, status.busy)
        } else {
            val stamp = if (status.last == 0L) tr("noch nie") else java.time.Instant.ofEpochMilli(status.last).atZone(java.time.ZoneId.systemDefault()).format(com.terminalwidget.core.I18n.dates("dd.MM.yyyy HH:mm"))
            Text(tr("Depot {0} · Revision {1}\nLetzter Abgleich: {2}", status.depot, status.revision, stamp),
                style = TwType.Label, color = TwColors.Text)
            Text(tr("Wartend: ") + status.pending.joinToString().ifEmpty { tr("keine Änderungen") } +
                tr(" · Fehlversuche: {0}", status.retries), style = TwType.Caption, color = TwColors.Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Automatisch herunterladen und hochladen · beim Start und ca. alle 15 Min."), Modifier.weight(1f), color = TwColors.Text, style = TwType.Label)
                var confirmAuto by remember { mutableStateOf(false) }
                Switch(status.auto, { if (it) confirmAuto = true else vm.cloudAuto(false) },
                    Modifier.semantics { contentDescription = tr("Automatischen Abgleich erlauben") },
                    enabled = !status.busy && status.revision > 0 && (status.auto || !status.paused))
                if (confirmAuto) AlertDialog(
                    onDismissRequest = { confirmAuto = false },
                    title = { Text(tr("Automatische Uploads erlauben?")) },
                    text = { Text(tr("Lokale Änderungen können ohne weitere Nachfrage in die Cloud geschrieben werden. Konflikte und Löschungen erfordern eine Prüfung.")) },
                    confirmButton = { TextButton(onClick = {
                        confirmAuto = false
                        vm.cloudAuto(true)
                    }, enabled = !status.busy && !status.paused) { Text(tr("Erlauben")) } },
                    dismissButton = { TextButton(onClick = { confirmAuto = false }) { Text(tr("Abbrechen")) } },
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = { vm.cloudCheck() }, enabled = !status.busy) { Text(tr("Jetzt prüfen")) }
                TextButton(onClick = vm::cloudLogout, enabled = !status.busy) { Text(tr("Lokal abmelden")) }
            }
        }
        if (status.last > 0) TextButton(onClick = vm::cloudRecovery, enabled = !status.busy) {
            Text(tr("Kopie vor letztem Cloud-Schreibvorgang laden"))
        }
        if (status.paused && status.review == null && status.connected) {
            Text(tr("Automatik pausiert. Bitte erneut prüfen."), style = TwType.Caption, color = TwColors.Warn)
        }
        status.review?.let { plan ->
            if (plan.notes.isNotEmpty()) Text(tr("Nach der Bestätigung: ") + plan.notes.joinToString(" "), style = TwType.Label, color = TwColors.Text)
            if (plan.changes.isEmpty()) {
                Text((if (plan.notes.isEmpty()) tr("Keine Unterschiede") else tr("Sonst keine Unterschiede")) + " · Revision ${plan.revision.number}", color = TwColors.Up, style = TwType.BodyStrong)
                Text(tr("Der Stand wird erneut geprüft und lokal bestätigt.") + if (plan.notes.isEmpty()) tr(" Kein Upload.") else "", style = TwType.Caption, color = TwColors.Muted)
                Button(onClick = { vm.cloudCheck(Approval(plan.fingerprint, emptyMap(), plan.depot)) }, enabled = !status.busy) {
                    Text(tr("Stand bestätigen"))
                }
                return@let
            }
            val depotName = vm.state.collectAsState().value.takeIf { it.depots.isNotEmpty() }?.depotName(plan.depot)
            var choices by remember(plan.fingerprint) { mutableStateOf(emptyMap<Dataset, Direction>()) }
            var confirm by remember(plan.fingerprint) { mutableStateOf(false) }
            val merges = plan.changes.count { (choices[it.dataset] ?: it.direction) == Direction.MERGE }
            // a merged list is written to the cloud as well
            val uploads = merges + plan.changes.count { (choices[it.dataset] ?: it.direction) == Direction.UPLOAD }
            val unresolved = plan.changes.count { (choices[it.dataset] ?: it.direction) == Direction.REVIEW }
            Text((depotName?.let { "$it · " } ?: "") + (if (plan.first) tr("Erster Vergleich") else tr("Vorschau")) + tr(" · Cloud-Revision {0}", plan.revision.number), color = TwColors.Text, style = TwType.BodyStrong)
            Text(tr("Die gewählte Seite ersetzt die andere pro Bereich. Fehlende Einträge werden entfernt. Beim Upload kommen Gruppensymbole auch in die Hauptliste. Vor Änderungen wird eine lokale Kopie erstellt. Bei offener Vorschau pausiert die Automatik."),
                color = TwColors.Warn, style = TwType.Caption)
            OutlinedButton(onClick = {
                choices = plan.keepCloud()
                confirm = false
            }, enabled = !status.busy) { Text(tr("Alle Cloud-Daten behalten")) }
            Text(tr("Ersetzt abweichende Bereiche auf dem Handy erst nach Bestätigung. Kein Upload bei dieser Auswahl."),
                style = TwType.Caption, color = TwColors.Muted)
            plan.changes.forEach { change ->
                Hairline()
                val selected = choices[change.dataset] ?: change.direction
                Text(change.dataset.label, color = TwColors.Text, style = TwType.BodyStrong)
                Text(tr("Handy {0} · Cloud {1} · nur Handy {2} · nur Cloud {3}\n{4}", change.local, change.cloud, change.onlyLocal, change.onlyCloud, change.changed),
                    color = TwColors.Muted, style = TwType.Caption)
                val gone = change.removal
                if (gone != null) Text(if (gone.onPhone) tr("{0} am Handy gelöscht. Auch in der Cloud löschen?", gone.what) else tr("{0} in der Cloud gelöscht. Auch am Handy löschen?", gone.what),
                    color = TwColors.Text, style = TwType.Label)
                // the plain words only fit when the choice does nothing else
                val simple = gone != null && (if (gone.onPhone) change.onlyLocal else change.onlyCloud) == 0
                if (selected == Direction.MERGE) Text(tr("Änderungen beider Geräte werden zusammengeführt. Alternativ eine Seite wählen."), color = TwColors.Up, style = TwType.Caption)
                if (selected == Direction.REVIEW) Text(tr("Auswahl erforderlich"), color = TwColors.Warn, style = TwType.Caption)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (dir in listOf(Direction.DOWNLOAD, Direction.UPLOAD)) {
                        FilterChip(selected == dir, onClick = {
                            choices = choices + (change.dataset to dir)
                            confirm = false
                        }, label = { Text(when {
                            simple && gone != null -> if ((dir == Direction.UPLOAD) == gone.onPhone) tr("Auch löschen") else tr("Zurückholen")
                            dir == Direction.UPLOAD -> tr("Handy behalten")
                            else -> tr("Cloud behalten")
                        }) })
                    }
                }
            }
            Text(tr("{0} offen · {1} Uploads · {2} Downloads", unresolved, uploads, plan.changes.size - unresolved - uploads) +
                if (merges > 0) tr(" · {0} zusammengeführt", merges) else "",
                color = if (uploads > 0) TwColors.Warn else TwColors.Text, style = TwType.Label)
            Button(onClick = { confirm = true }, enabled = unresolved == 0 && !status.busy) { Text(tr("Auswahl prüfen")) }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(if (uploads > 0) tr("{0} Bereiche in die Cloud schreiben?", uploads) else tr("Ohne Upload abgleichen?")) },
                text = { Text(plan.changes.joinToString("\n") {
                    it.dataset.label + when (choices[it.dataset] ?: it.direction) {
                        Direction.UPLOAD -> tr(" → Cloud (−{0})", it.onlyCloud)
                        Direction.MERGE -> tr(" ↔ zusammengeführt")
                        else -> tr(" → Handy (−{0})", it.onlyLocal)
                    }
                }.ifEmpty { tr("Gemeinsamen Stand bestätigen") }, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton(onClick = {
                    confirm = false
                    vm.cloudCheck(Approval(plan.fingerprint, choices, plan.depot))
                }) { Text(if (uploads > 0) tr("Upload bestätigen") else tr("Übernehmen")) } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Abbrechen")) } },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    SyncHistoryGroup()
}

@Composable
private fun CloudAccount(vm: AppViewModel, busy: Boolean) {
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var depot by remember { mutableStateOf("main") }
    var recovery by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    val projectReady = publicEndpoint(projectOrigin(url), key.trim())
    val accountReady = !busy && projectReady && android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text(tr("Projekt-ID oder HTTPS-URL")) }, singleLine = true)
    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(tr("Publishable- oder anon-Key")) }, singleLine = true)
    if (!projectReady && key.isNotBlank()) Text(tr("20-stellige Projekt-ID und öffentlichen Schlüssel des PCs eingeben. Keine Admin-Schlüssel."),
        style = TwType.Caption, color = TwColors.Warn)
    TextButton(onClick = { vm.cloudSetup(CloudManager.Setup.TEST, url, key, email) }, enabled = projectReady && !busy) {
        Text(tr("Verbindung testen"))
    }
    OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(tr("E-Mail des PC-Kontos")) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    if (recovery) {
        Text(tr("Der Code gilt nur für die Passwortänderung. Bei einer E-Mail mit Link die eingerichtete Wiederherstellungsseite des Projekts verwenden."),
            color = TwColors.Muted, style = TwType.Caption)
        OutlinedButton(onClick = { vm.cloudSetup(CloudManager.Setup.SEND, url, key, email) }, enabled = accountReady) {
            Text(tr("Einmalcode per E-Mail anfordern"))
        }
        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(10) }, Modifier.fillMaxWidth(), label = { Text(tr("Einmalcode")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true,
            visualTransformation = PasswordVisualTransformation())
    }
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
        label = { Text(if (recovery) tr("Neues Passwort · min. 8 Zeichen") else tr("Passwort")) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) TwIcons.EyeOff else TwIcons.Eye, if (visible) tr("Passwort verbergen") else tr("Passwort anzeigen"))
            }
        }, singleLine = true, visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation())
    if (!recovery) OutlinedTextField(depot, { depot = it }, Modifier.fillMaxWidth(),
        label = { Text(tr("Hauptdepot am Handy · Depot-ID, sonst main")) }, singleLine = true)
    if (!recovery) Text(tr("Die übrigen Depots vom PC kommen automatisch dazu."), style = TwType.Caption, color = TwColors.Muted)
    Button(onClick = {
        if (recovery) vm.cloudSetup(CloudManager.Setup.RESET, url, key, email, code, password)
        else vm.cloudLogin(url, key, email, password, depot)
        password = ""
        code = ""
        visible = false
    }, enabled = accountReady && if (recovery) password.length >= 8 && code.length >= 6 else password.isNotEmpty()) {
        Text(if (recovery) tr("Code prüfen und Passwort ändern") else tr("Anmelden und vergleichen"))
    }
    TextButton(onClick = {
        password = ""
        code = ""
        visible = false
        recovery = !recovery
    }, enabled = !busy) { Text(if (recovery) tr("Zurück zur Anmeldung") else tr("Passwort vergessen?")) }
}
