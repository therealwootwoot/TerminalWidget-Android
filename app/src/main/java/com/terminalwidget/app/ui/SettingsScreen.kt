package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.BuildConfig
import com.terminalwidget.core.Currency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    state: AppState, onBase: (String) -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier,
    onExport: () -> Unit = {},
    onWidgetList: (String) -> Unit = {},
    ibkr: @Composable () -> Unit = {},
    backup: @Composable () -> Unit = {},
    sync: @Composable () -> Unit = {},
    report: @Composable () -> Unit = {},
    page: Int = 0, onPage: (Int) -> Unit = {},
    appLock: Boolean = false,
    onAppLock: (Boolean) -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        TabStrip(listOf(tr("Anzeige"), "Sync", tr("Daten"), tr("Hinweise & Schutz"), "Widgets", tr("Diagnose")), page, onPage)
        androidx.compose.runtime.key(page) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp)) {
                if (page == 0) {
                    AppearanceSettings()
                    SourceSettings()
                    SectionHeader(tr("Depot"), Modifier.padding(top = 0.dp))
                    Group(TwIcons.Globe, tr("Depotwährung"), tr("Alle Summen, G/V und Auswertungen in dieser Währung")) {
                        Segmented(Currency.BASE_CHOICES, Currency.BASE_CHOICES.indexOf(state.base).coerceAtLeast(0), { onBase(Currency.BASE_CHOICES[it]) })
                    }
                }
                if (page == 1) sync()
                if (page == 2) {
                    Group(TwIcons.Import, tr("Daten übernehmen"), tr("Dateien vom Desktop (portfolio, transactions, alerts, cash, config), eine Broker-CSV, ein IBKR-Bericht oder eine Sicherung. Vorhandenes bleibt, eine Sicherung ersetzt alles.")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(tr("Datei wählen"), onImport, Modifier.weight(1f))
                            SecondaryButton(tr("Sicherung"), onExport, Modifier.weight(1f), icon = TwIcons.Shield)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    backup()
                    Spacer(Modifier.height(10.dp))
                    Group(TwIcons.Link, "Interactive Brokers", tr("Trades, Cash und Positionen per Flex-Abfrage, nur lesend")) { ibkr() }
                }
                if (page == 3) {
                    SectionHeader(tr("Benachrichtigungen"))
                    NoteCheckGroup()
                    Spacer(Modifier.height(10.dp))
                    NoteKindsGroup()
                    Spacer(Modifier.height(10.dp))
                    report()

                    SectionHeader(tr("Sicherheit"))
                    Group(TwIcons.Shield, tr("App-Sperre"), tr("Beim Öffnen und nach 30 Sekunden im Hintergrund mit Fingerabdruck, Gesicht oder Displaysperre entsperren. Das Widget bleibt sichtbar.")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (appLock) tr("An") else tr("Aus"), style = TwType.Label, color = if (appLock) TwColors.Text else TwColors.Muted, modifier = Modifier.weight(1f))
                            androidx.compose.material3.Switch(appLock, onAppLock, Modifier.named(tr("App-Sperre")))
                        }
                    }
                }
                if (page == 4) {
                    Group(TwIcons.Widget, tr("Homescreen"), tr("Auf dem Startbildschirm lange drücken, dann Widgets → TerminalWidget. Die Größe lässt sich dort anpassen. Installierte Widgets sind unten einzeln einstellbar. Die Standardliste gilt für Ticker und Mini-Charts ohne eigene Symbole.")) {
                        if (state.lists.size > 1) {
                            Text(tr("Watchlist im Widget"), style = TwType.Caption, color = TwColors.Muted)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.lists.forEach { w -> Chip(w.name, w.id == state.widgetList) { onWidgetList(w.id) } }
                            }
                        }
                    }

                    WidgetSettings()
                }
                if (page == 5) DiagnosticsPage()
                val t = if (state.lastUpdate > 0) java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("dd.MM.yyyy HH:mm"), com.terminalwidget.core.I18n.locale).format(Date(state.lastUpdate)) else tr("noch nie")
                Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TerminalWidget", style = TwType.BodyStrong, color = TwColors.Muted)
                    Text("Version ${BuildConfig.VERSION_NAME}", style = TwType.Caption, color = TwColors.Faint)
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Marktdaten je Quelle, teils verzögert. Zuletzt geladen: {0}\nNur zur persönlichen Information, keine Anlageberatung.", t),
                        style = TwType.Caption, color = TwColors.Faint, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

/** A settings block on a card: icon, title, hint, then its controls. */
@Composable
internal fun Group(icon: ImageVector, title: String, hint: String? = null, tint: Color = TwColors.Accent, content: (@Composable ColumnScope.() -> Unit)? = null) {
    TwCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = TwType.BodyStrong, color = TwColors.Text)
                if (hint != null) Text(hint, style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (content != null) {
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

/** Daily backup into a folder of the user's choice (e.g. Google Drive), the newest 14 are kept. */
@Composable
fun AutoBackupGroup(conn: com.terminalwidget.app.SettingsFeature.BackupConn, onPick: () -> Unit, onNow: () -> Unit, onOff: () -> Unit,
                    passSet: Boolean = false, onPass: (String) -> Unit = {}) {
    val on = conn.folder.isNotEmpty()
    Group(TwIcons.Shield, tr("Automatische Sicherung"), tr("Legt täglich eine Sicherung in einem Ordner deiner Wahl ab, z. B. Google Drive oder Downloads. Die letzten {0} bleiben erhalten.", com.terminalwidget.app.data.AutoBackup.KEEP)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (on) {
                    Text(tr("Ordner: {0}", conn.folder), style = TwType.Label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val last = if (conn.last > 0) java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("dd.MM. HH:mm"), com.terminalwidget.core.I18n.locale).format(Date(conn.last)) else tr("noch keine")
                    Text(if (conn.error.isNotEmpty()) tr("Fehler: {0}", conn.error) else tr("Letzte Sicherung: {0}", last), style = TwType.Caption,
                        color = if (conn.error.isNotEmpty()) TwColors.Down else TwColors.Muted, maxLines = 2)
                } else Text(tr("Aus"), style = TwType.Label, color = TwColors.Muted)
            }
            androidx.compose.material3.Switch(on, { if (it) onPick() else onOff() }, Modifier.named(tr("Automatische Sicherung")))
        }
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(tr("Jetzt sichern"), onNow, Modifier.weight(1f))
                SecondaryButton(tr("Ordner ändern"), onPick, Modifier.weight(1f))
            }
            var pass by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(pass, { pass = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (passSet) tr("Verschlüsselt: neues Passwort setzen") else tr("Passwort zum Verschlüsseln (optional)")) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(tr("Passwort speichern"), { onPass(pass); pass = "" }, Modifier.weight(1f))
                if (passSet) SecondaryButton(tr("Verschlüsselung aus"), { onPass("") }, Modifier.weight(1f))
            }
            Text(tr("Neue automatische Sicherungen (AES-256) sind dann ohne das Passwort nicht lesbar, auch nicht in OneDrive oder Drive. Passwort vergessen = Sicherung verloren. Beim Wiederherstellen dasselbe Passwort hier eintragen."), style = TwType.Caption, color = TwColors.Faint)
        }
    }
}

/** Desktop -> phone: reads the desktop's daily copy (KOPIE) from a shared folder such as OneDrive. */
@Composable
fun DesktopSyncGroup(conn: com.terminalwidget.app.DesktopSyncFeature.SyncConn, onPick: () -> Unit, onNow: () -> Unit, onOff: () -> Unit, onAuto: (Boolean) -> Unit, onExport: () -> Unit = {}) {
    val on = conn.folder.isNotEmpty()
    Group(TwIcons.Import, tr("Desktop-Sync"), tr("Übernimmt Depot, Buchungen, Alarme, Cash, Sparpläne, Watchlist, Zielkurse und Notizen vom PC. Am PC mit KOPIE eine Zweitkopie in einen Cloud-Ordner (z. B. OneDrive) einrichten und hier denselben Ordner wählen. Vor dem Übernehmen siehst du, was sich ändert.")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (on) {
                    Text(tr("Ordner: {0}", conn.folder), style = TwType.Label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val seen = if (conn.seen.isNotEmpty()) tr("Stand vom PC: ") + com.terminalwidget.core.DesktopSync.stampLabel(conn.seen) else tr("noch nichts übernommen")
                    Text(if (conn.error.isNotEmpty()) tr("Fehler: {0}", conn.error) else if (conn.busy) tr("Wird geprüft …") else seen, style = TwType.Caption,
                        color = if (conn.error.isNotEmpty()) TwColors.Down else TwColors.Muted, maxLines = 2)
                } else Text(tr("Aus"), style = TwType.Label, color = TwColors.Muted)
            }
            androidx.compose.material3.Switch(on, { if (it) onPick() else onOff() }, Modifier.named(tr("Desktop-Sync")))
        }
        if (on) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Beim Öffnen der App prüfen"), style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(conn.auto, onAuto, Modifier.named(tr("Beim Öffnen der App prüfen")))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(tr("Jetzt prüfen"), onNow, Modifier.weight(1f))
                SecondaryButton(tr("Ordner ändern"), onPick, Modifier.weight(1f))
            }
            SecondaryButton(tr("Handy-Daten in den Ordner schreiben"), onExport, Modifier.fillMaxWidth())
            Text(tr("Legt eine neue Datei TerminalWidget_Handy_….json im Ordner ab (Backup-Format der App). Vorhandene Dateien, auch die des PCs, werden nie überschrieben. Es bleiben die letzten 5."), style = TwType.Caption, color = TwColors.Faint)
        }
    }
}

/** Review before the desktop data replaces parts of the phone's data. */
@Composable
fun SyncReviewSheet(r: com.terminalwidget.app.DesktopSyncFeature.SyncReview, onToggle: (String) -> Unit, onApply: (Boolean) -> Unit) {
    TwSheet(
        onDismissRequest = { onApply(false) },
        title = { Text(tr("Stand vom Desktop übernehmen?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val src = r.bundle.stamp.takeIf { it.isNotEmpty() }?.let { com.terminalwidget.core.DesktopSync.stampLabel(it) }
                val pc = com.terminalwidget.core.DesktopSync.pcOf(r.bundle.source)
                Text(listOfNotNull(src?.let { tr("Stand {0}", it) }, pc.takeIf { it.isNotEmpty() }?.let { "PC $it" }).joinToString(" · ").ifEmpty { r.bundle.source },
                    style = TwType.Caption, color = TwColors.Muted)
                Spacer(Modifier.height(6.dp))
                r.parts.forEach { p ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(p.key in r.use, { onToggle(p.key) }, Modifier.named(p.label))
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = TwType.Label, color = TwColors.Text)
                            Text(p.detail + if (p.changed) "" else tr(" · gleich wie hier"), style = TwType.Caption, color = if (p.changed) TwColors.Muted else TwColors.Faint)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(tr("Gewählte Teile ersetzen die Daten auf dem Handy. Der jetzige Stand wird vorher in der App zwischengespeichert. Zugangsdaten (IBKR, Push) kommen nicht mit."),
                    style = TwType.Caption, color = TwColors.Faint)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onApply(true) }, enabled = r.use.isNotEmpty()) { Text(tr("Übernehmen")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { onApply(false) }) { Text(tr("Diesen Stand überspringen")) } },
    )
}

/** Morning / evening depot report switches. */
@Composable
fun ReportGroup(morning: Boolean, evening: Boolean, onChange: (Boolean, Boolean) -> Unit, onTest: () -> Unit, exDays: Boolean = true, onExDays: (Boolean) -> Unit = {}) {
    Group(TwIcons.Bell, tr("Tagesbericht"), tr("Montag bis Freitag als Benachrichtigung: Depot-Ergebnis, größte Bewegungen im Depot und in der Watchlist. Freitagabend mit Wochenergebnis.")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Morgens"), style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(morning, { onChange(it, evening) }, Modifier.named(tr("Morgens")))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Abends"), style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(evening, { onChange(morning, it) }, Modifier.named(tr("Abends")))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Ex-Tage der nächsten 3 Tage im Morgenbericht"), style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(exDays, onExDays, Modifier.named(tr("Ex-Tage der nächsten 3 Tage im Morgenbericht")))
        }
        ReportTimes(morning, evening)
        SecondaryButton(tr("Jetzt Probe senden"), onTest)
    }
}
