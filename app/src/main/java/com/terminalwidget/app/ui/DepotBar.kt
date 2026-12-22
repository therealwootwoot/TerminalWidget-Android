package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Portfolio

/** The depots above the depot tab: tap to switch, "Verwalten" for new, rename, sync and delete. */
@Composable
internal fun DepotBar(state: AppState, vm: AppViewModel) {
    var manage by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.depots.isNotEmpty()) (listOf(Store.HOME) + state.depots.map { it.id }).forEach { id ->
            Chip(state.depotName(id), id == state.activeDepot) { vm.switchDepot(id) }
        }
        Chip(if (state.depots.isEmpty()) tr("+ Weiteres Depot") else tr("Verwalten"), false) { manage = true }
    }
    if (manage) DepotSheet(state, vm) { manage = false }
}

@Composable
private fun DepotSheet(state: AppState, vm: AppViewModel, onDismiss: () -> Unit) {
    val connected = CloudManager.status.collectAsState().value.connected
    var name by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(tr("Depots")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (listOf(Store.HOME) + state.depots.map { it.id }).forEach { id ->
                    val ref = state.depots.firstOrNull { it.id == id }
                    val synced = id in state.syncedDepots
                    val sum = remember(state.positionsOf(id), state.quotes, state.fx, state.base) { Portfolio.summarize(state.positionsOf(id), state.quotes, state.fx, state.base) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.depotName(id), Modifier.weight(1f), style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(pMoney(sum.marketValue, sum.base), style = TwType.Label, color = TwColors.Text)
                    }
                    Text(when {
                        ref == null -> tr("Widgets, Berichte und Depot-Alarme zeigen dieses Depot.")
                        synced -> tr("Mit dem PC abgeglichen. Umbenennen und Löschen geht am PC.")
                        ref.cloudId != null -> tr("Wird beim nächsten Abgleich am PC angelegt.")
                        else -> tr("Nur auf diesem Handy.")
                    }, style = TwType.Caption, color = TwColors.Muted)
                    if (ref != null && !synced) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (connected && ref.cloudId == null) Chip(tr("Mit PC abgleichen"), false) { vm.linkDepot(id) }
                        Chip(tr("Umbenennen"), renaming == id) { deleting = null; name = ref.name; renaming = id }
                        Chip(tr("Löschen"), deleting == id, color = TwColors.Down) { renaming = null; name = ""; deleting = id }
                    }
                    if (deleting == id && ref != null) {
                        Text(tr("„{0}“ mit allen Positionen, Buchungen, Cash und Sparplänen löschen?", ref.name), style = TwType.Label, color = TwColors.Warn)
                        Row {
                            TextButton(onClick = { deleting = null; vm.deleteDepot(id) }) { Text(tr("Endgültig löschen"), color = TwColors.Down) }
                            TextButton(onClick = { deleting = null }) { Text(tr("Behalten"), color = TwColors.Muted) }
                        }
                    }
                    Hairline()
                }
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
                    label = { Text(if (renaming == null) tr("Neues Depot") else tr("Neuer Name")) }, placeholder = { Text(tr("z. B. Zweitbroker"), color = TwColors.Faint) })
                if (connected && renaming == null) Text(tr("Neue Depots werden beim nächsten Abgleich auch am PC angelegt."), style = TwType.Caption, color = TwColors.Muted)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val id = renaming
                if (id == null) { vm.createDepot(name); onDismiss() } else { vm.renameDepot(id, name); renaming = null; name = "" }
            }) { Text(if (renaming == null) tr("Anlegen") else tr("Speichern")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Schließen"), color = TwColors.Muted) } },
    )
}
