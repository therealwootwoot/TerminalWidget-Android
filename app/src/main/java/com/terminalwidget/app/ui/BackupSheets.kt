package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.terminalwidget.core.BackupFile
import com.terminalwidget.core.tr

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) }, visualTransformation = PasswordVisualTransformation())

/** Format and password of a backup made by hand. The password is used for this file only and is not stored. */
@Composable
internal fun BackupSheet(onDismiss: () -> Unit, onSave: (BackupFile.Form, String) -> Unit) {
    var zip by remember { mutableStateOf(true) }
    var lock by remember { mutableStateOf(true) }
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    TwSheet(onDismissRequest = onDismiss, title = { Text(tr("Sicherung speichern")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segmented(listOf("ZIP", "JSON"), if (zip) 0 else 1, { zip = it == 0 })
            SwitchRow(tr("Mit Passwort verschlüsseln"), lock, tr("AES-256. Ohne das Passwort lässt sich die Datei nicht mehr öffnen.")) { lock = it }
            if (lock) {
                PasswordField(pass, tr("Passwort")) { pass = it }
                PasswordField(again, tr("Passwort wiederholen")) { again = it }
                if (again.isNotEmpty() && again != pass) Text(tr("Die Passwörter sind verschieden."), style = TwType.Caption, color = TwColors.Down)
            } else Text(if (zip) tr("Enthält zusätzlich Buchungen und Positionen als CSV für Excel. Jeder mit der Datei kann dein Depot lesen.")
                else tr("Jeder mit der Datei kann dein Depot lesen."), style = TwType.Caption, color = TwColors.Warn)
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(if (zip) BackupFile.Form.ZIP else BackupFile.Form.JSON, if (lock) pass else "") },
            enabled = !lock || (pass.isNotEmpty() && pass == again)) { Text(tr("Speicherort wählen")) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } })
}

/** Asks for the password of an encrypted backup that the stored one does not open. */
@Composable
internal fun UnlockBackupSheet(wrong: Boolean, busy: Boolean, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var pass by remember { mutableStateOf("") }
    TwSheet(onDismissRequest = onDismiss, title = { Text(tr("Sicherung ist verschlüsselt")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PasswordField(pass, tr("Passwort der Sicherung")) { pass = it }
            if (wrong) Text(tr("Das Passwort passt nicht oder die Datei ist beschädigt."), style = TwType.Caption, color = TwColors.Down)
        }
    }, confirmButton = { TextButton(onClick = { onOpen(pass) }, enabled = pass.isNotEmpty() && !busy) { Text(if (busy) tr("Wird geöffnet …") else tr("Öffnen")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } })
}
