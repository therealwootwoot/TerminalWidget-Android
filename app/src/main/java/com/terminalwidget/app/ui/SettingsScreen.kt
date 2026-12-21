package com.terminalwidget.app.ui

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
        TabStrip(listOf("Anzeige", "Sync", "Daten", "Hinweise & Schutz", "Widgets", "Diagnose"), page, onPage)
        androidx.compose.runtime.key(page) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp)) {
                if (page == 0) {
                    AppearanceSettings()
                    SourceSettings()
                    SectionHeader("Depot", Modifier.padding(top = 0.dp))
                    Group(TwIcons.Globe, "Depotwährung", "Alle Summen, G/V und Auswertungen in dieser Währung") {
                        Segmented(Currency.BASE_CHOICES, Currency.BASE_CHOICES.indexOf(state.base).coerceAtLeast(0), { onBase(Currency.BASE_CHOICES[it]) })
                    }
                }
                if (page == 1) sync()
                if (page == 2) {
                    Group(TwIcons.Import, "Daten übernehmen", "Dateien vom Desktop (portfolio, transactions, alerts, cash, config), eine Broker-CSV, ein IBKR-Bericht oder eine Sicherung. Vorhandenes bleibt, eine Sicherung ersetzt alles.") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Datei wählen", onImport, Modifier.weight(1f))
                            SecondaryButton("Sicherung", onExport, Modifier.weight(1f), icon = TwIcons.Shield)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    backup()
                    Spacer(Modifier.height(10.dp))
                    Group(TwIcons.Link, "Interactive Brokers", "Trades, Cash und Positionen per Flex-Abfrage, nur lesend") { ibkr() }
                }
                if (page == 3) {
                    SectionHeader("Benachrichtigungen")
                    NotificationsBlockedHint()
                    report()

                    SectionHeader("Sicherheit")
                    Group(TwIcons.Shield, "App-Sperre", "Beim Öffnen und nach 30 Sekunden im Hintergrund mit Fingerabdruck, Gesicht oder Displaysperre entsperren. Das Widget bleibt sichtbar.") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (appLock) "An" else "Aus", style = TwType.Label, color = if (appLock) TwColors.Text else TwColors.Muted, modifier = Modifier.weight(1f))
                            androidx.compose.material3.Switch(appLock, onAppLock)
                        }
                    }
                }
                if (page == 4) {
                    Group(TwIcons.Widget, "Homescreen", "Auf dem Startbildschirm lange drücken, dann Widgets → TerminalWidget. Die Größe lässt sich dort anpassen. Installierte Widgets sind unten einzeln einstellbar. Die Standardliste gilt für Ticker und Mini-Charts ohne eigene Symbole.") {
                        if (state.lists.size > 1) {
                            Text("Watchlist im Widget", style = TwType.Caption, color = TwColors.Muted)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.lists.forEach { w -> Chip(w.name, w.id == state.widgetList) { onWidgetList(w.id) } }
                            }
                        }
                    }

                    WidgetSettings()
                }
                if (page == 5) DiagnosticsPage()
                val t = if (state.lastUpdate > 0) SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(state.lastUpdate)) else "noch nie"
                Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TerminalWidget", style = TwType.BodyStrong, color = TwColors.Muted)
                    Text("Version ${BuildConfig.VERSION_NAME}", style = TwType.Caption, color = TwColors.Faint)
                    Spacer(Modifier.height(10.dp))
                    Text("Marktdaten je Quelle, teils verzögert. Zuletzt geladen: $t\nNur zur persönlichen Information, keine Anlageberatung.",
                        style = TwType.Caption, color = TwColors.Faint, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

/**
 * Shown only while Android blocks the app's notifications (permission denied or switched off):
 * alarms, savings-plan bookings and the daily report would otherwise be dropped without a trace.
 */
@Composable
private fun NotificationsBlockedHint() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var enabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        enabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    if (enabled) return
    Group(TwIcons.Bell, "Benachrichtigungen sind blockiert", "Alarme, Sparplan-Buchungen und der Tagesbericht erscheinen erst, wenn Android sie erlaubt.", tint = TwColors.Warn) {
        PrimaryButton("In den Einstellungen erlauben", {
            val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(i) }.onFailure {
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", context.packageName, null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(10.dp))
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
fun AutoBackupGroup(conn: com.terminalwidget.app.AppViewModel.BackupConn, onPick: () -> Unit, onNow: () -> Unit, onOff: () -> Unit,
                    passSet: Boolean = false, onPass: (String) -> Unit = {}) {
    val on = conn.folder.isNotEmpty()
    Group(TwIcons.Shield, "Automatische Sicherung", "Legt täglich eine Sicherung in einem Ordner deiner Wahl ab, z. B. Google Drive oder Downloads. Die letzten ${com.terminalwidget.app.data.AutoBackup.KEEP} bleiben erhalten.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (on) {
                    Text("Ordner: ${conn.folder}", style = TwType.Label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val last = if (conn.last > 0) SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(conn.last)) else "noch keine"
                    Text(if (conn.error.isNotEmpty()) "Fehler: ${conn.error}" else "Letzte Sicherung: $last", style = TwType.Caption,
                        color = if (conn.error.isNotEmpty()) TwColors.Down else TwColors.Muted, maxLines = 2)
                } else Text("Aus", style = TwType.Label, color = TwColors.Muted)
            }
            androidx.compose.material3.Switch(on, { if (it) onPick() else onOff() })
        }
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Jetzt sichern", onNow, Modifier.weight(1f))
                SecondaryButton("Ordner ändern", onPick, Modifier.weight(1f))
            }
            var pass by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(pass, { pass = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (passSet) "Verschlüsselt: neues Passwort setzen" else "Passwort zum Verschlüsseln (optional)") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Passwort speichern", { onPass(pass); pass = "" }, Modifier.weight(1f))
                if (passSet) SecondaryButton("Verschlüsselung aus", { onPass("") }, Modifier.weight(1f))
            }
            Text("Neue automatische Sicherungen (AES-256) sind dann ohne das Passwort nicht lesbar, auch nicht in OneDrive oder Drive. Passwort vergessen = Sicherung verloren. Beim Wiederherstellen dasselbe Passwort hier eintragen.", style = TwType.Caption, color = TwColors.Faint)
        }
    }
}

/** Desktop -> phone: reads the desktop's daily copy (KOPIE) from a shared folder such as OneDrive. */
@Composable
fun DesktopSyncGroup(conn: com.terminalwidget.app.AppViewModel.SyncConn, onPick: () -> Unit, onNow: () -> Unit, onOff: () -> Unit, onAuto: (Boolean) -> Unit, onExport: () -> Unit = {}) {
    val on = conn.folder.isNotEmpty()
    Group(TwIcons.Import, "Desktop-Sync", "Übernimmt Depot, Buchungen, Alarme, Cash, Sparpläne, Watchlist, Zielkurse und Notizen vom PC. Am PC mit KOPIE eine Zweitkopie in einen Cloud-Ordner (z. B. OneDrive) einrichten und hier denselben Ordner wählen. Vor dem Übernehmen siehst du, was sich ändert.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (on) {
                    Text("Ordner: ${conn.folder}", style = TwType.Label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val seen = if (conn.seen.isNotEmpty()) "Stand vom PC: " + com.terminalwidget.core.DesktopSync.stampLabel(conn.seen) else "noch nichts übernommen"
                    Text(if (conn.error.isNotEmpty()) "Fehler: ${conn.error}" else if (conn.busy) "Wird geprüft …" else seen, style = TwType.Caption,
                        color = if (conn.error.isNotEmpty()) TwColors.Down else TwColors.Muted, maxLines = 2)
                } else Text("Aus", style = TwType.Label, color = TwColors.Muted)
            }
            androidx.compose.material3.Switch(on, { if (it) onPick() else onOff() })
        }
        if (on) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Beim Öffnen der App prüfen", style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(conn.auto, onAuto)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Jetzt prüfen", onNow, Modifier.weight(1f))
                SecondaryButton("Ordner ändern", onPick, Modifier.weight(1f))
            }
            SecondaryButton("Handy-Daten in den Ordner schreiben", onExport, Modifier.fillMaxWidth())
            Text("Legt eine neue Datei TerminalWidget_Handy_….json im Ordner ab (Backup-Format der App). Vorhandene Dateien, auch die des PCs, werden nie überschrieben. Es bleiben die letzten 5.", style = TwType.Caption, color = TwColors.Faint)
        }
    }
}

/** Review before the desktop data replaces parts of the phone's data. */
@Composable
fun SyncReviewSheet(r: com.terminalwidget.app.AppViewModel.SyncReview, onToggle: (String) -> Unit, onApply: (Boolean) -> Unit) {
    TwSheet(
        onDismissRequest = { onApply(false) },
        title = { Text("Stand vom Desktop übernehmen?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val src = r.bundle.stamp.takeIf { it.isNotEmpty() }?.let { com.terminalwidget.core.DesktopSync.stampLabel(it) }
                val pc = com.terminalwidget.core.DesktopSync.pcOf(r.bundle.source)
                Text(listOfNotNull(src?.let { "Stand $it" }, pc.takeIf { it.isNotEmpty() }?.let { "PC $it" }).joinToString(" · ").ifEmpty { r.bundle.source },
                    style = TwType.Caption, color = TwColors.Muted)
                Spacer(Modifier.height(6.dp))
                r.parts.forEach { p ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(p.key in r.use, { onToggle(p.key) })
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = TwType.Label, color = TwColors.Text)
                            Text(p.detail + if (p.changed) "" else " · gleich wie hier", style = TwType.Caption, color = if (p.changed) TwColors.Muted else TwColors.Faint)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Gewählte Teile ersetzen die Daten auf dem Handy. Der jetzige Stand wird vorher in der App zwischengespeichert. Zugangsdaten (IBKR, Push) kommen nicht mit.",
                    style = TwType.Caption, color = TwColors.Faint)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onApply(true) }, enabled = r.use.isNotEmpty()) { Text("Übernehmen") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { onApply(false) }) { Text("Diesen Stand überspringen") } },
    )
}

/** Morning / evening depot report switches. */
@Composable
fun ReportGroup(morning: Boolean, evening: Boolean, onChange: (Boolean, Boolean) -> Unit, onTest: () -> Unit, exDays: Boolean = true, onExDays: (Boolean) -> Unit = {}) {
    Group(TwIcons.Bell, "Tagesbericht", "Montag bis Freitag als Benachrichtigung: Depot-Ergebnis, größte Bewegungen im Depot und in der Watchlist. Freitagabend mit Wochenergebnis.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Morgens, 8:30", style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(morning, { onChange(it, evening) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Abends nach US-Schluss, 22:15", style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(evening, { onChange(morning, it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ex-Tage der nächsten 3 Tage im Morgenbericht", style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(exDays, onExDays)
        }
        SecondaryButton("Jetzt Probe senden", onTest)
    }
}

/** Quiet hours: alerts that fire then show up silently. */
@Composable
fun QuietHoursGroup(spec: String, onChange: (String) -> Unit) {
    Group(TwIcons.Bell, "Ruhezeit für Alarme", "In dieser Zeit erscheinen Alarme weiterhin, aber ohne Ton und Vibration.") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.terminalwidget.core.QuietHours.PRESETS.forEach { (key, label) -> Chip(label, key == spec) { onChange(key) } }
        }
    }
}
