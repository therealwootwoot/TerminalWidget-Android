package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.SyncEntry
import com.terminalwidget.core.SyncLog
import com.terminalwidget.core.tr

@Composable
internal fun SyncHistoryGroup() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val status by CloudManager.status.collectAsState()
    val log = remember(status) { store.syncLog }
    var name by remember { mutableStateOf(store.deviceName) }
    SyncHistoryView(log, name) { store.deviceName = it; name = store.deviceName }
}

@Composable
internal fun SyncHistoryView(log: List<SyncEntry>, name: String, onName: (String) -> Unit) {
    var edit by remember(name) { mutableStateOf(name) }
    var all by remember { mutableStateOf(false) }
    Group(TwIcons.Receipt, tr("Gerät und Sync-Verlauf"), tr("Der Name steht im Verlauf und in Sicherungen dieses Handys. Der Abgleich überträgt beides nicht.")) {
        OutlinedTextField(edit, { edit = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Name dieses Geräts")) })
        if (edit.trim() != name) SecondaryButton(tr("Namen speichern"), { onName(edit) }, Modifier.fillMaxWidth())
        if (log.isEmpty()) Text(tr("Noch kein Abgleich seit Version 1.8."), style = TwType.Caption, color = TwColors.Muted)
        log.take(if (all) SyncLog.KEEP else 5).forEach { e ->
            Hairline()
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text(stamp(e.at, "dd.MM.yyyy HH:mm") + if (e.times > 1) " · ${e.times}×" else "", Modifier.weight(1f), style = TwType.Label, color = TwColors.Text)
                    Text(if (e.auto) tr("automatisch") else tr("von Hand"), style = TwType.Caption, color = TwColors.Faint)
                }
                Text(SyncLog.describe(e), style = TwType.Caption, color = if (e.ok) TwColors.Muted else TwColors.Warn)
                Text("${e.device} · Revision ${e.revision}", style = TwType.Caption, color = TwColors.Faint)
            }
        }
        if (!all && log.size > 5) SecondaryButton(tr("Ganzen Verlauf zeigen"), { all = true }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(10.dp))
}
