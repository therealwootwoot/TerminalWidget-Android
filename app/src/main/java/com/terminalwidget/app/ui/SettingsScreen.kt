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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.BuildConfig
import com.terminalwidget.core.Currency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The pages of the settings. [HUB] lists all others with their present value. */
enum class SettingsPage(val title: String, val part: Part?) {
    HUB(tr("Einstellungen"), null),
    DESIGN(tr("Design"), Part.LOOK), START(tr("Startseite"), Part.LOOK), PULS(tr("Puls und Stimmung"), Part.LOOK), LANGUAGE(tr("Sprache"), Part.LOOK),
    CURRENCY(tr("Währung"), Part.DATA), IMPORT(tr("Import und Sicherung"), Part.DATA), SYNC(tr("PC und Cloud"), Part.DATA),
    IBKR("Interactive Brokers", Part.DATA), SOURCES(tr("Kursquellen"), Part.DATA), AI(tr("KI-Analyse"), Part.DATA),
    NOTES(tr("Benachrichtigungen"), Part.NOTES), LOCK(tr("App-Sperre"), Part.NOTES), WIDGETS("Widgets", Part.NOTES), DIAGNOSTICS(tr("Diagnose"), Part.NOTES);

    enum class Part(val title: String) { LOOK(tr("Aussehen")), DATA(tr("Depot und Daten")), NOTES(tr("Meldungen und Schutz")) }

    internal val icon: ImageVector get() = when (this) {
        HUB, DESIGN, WIDGETS -> TwIcons.Widget
        START, AI -> TwIcons.Chart
        PULS -> TwIcons.Watchlist
        LANGUAGE, SOURCES -> TwIcons.Globe
        CURRENCY -> TwIcons.Wallet
        IMPORT -> TwIcons.Import
        SYNC -> TwIcons.Link
        IBKR -> TwIcons.Receipt
        NOTES -> TwIcons.Bell
        LOCK -> TwIcons.Shield
        DIAGNOSTICS -> TwIcons.Search
    }
}

@Composable
fun SettingsScreen(
    state: AppState, onBase: (String) -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier,
    onExport: () -> Unit = {},
    onWidgetList: (String) -> Unit = {},
    ibkr: @Composable () -> Unit = {},
    backup: @Composable () -> Unit = {},
    sync: @Composable () -> Unit = {},
    report: @Composable () -> Unit = {},
    page: SettingsPage = SettingsPage.HUB, onPage: (SettingsPage) -> Unit = {},
    appLock: Boolean = false,
    onAppLock: (Boolean) -> Unit = {},
    ibkrOn: Boolean = false,
    lastBackup: Long = 0,
) {
    // saved per page: the overview is where it was on the way back
    val places = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    androidx.compose.animation.AnimatedContent(page, modifier.fillMaxSize(), label = "settings",
        transitionSpec = { glide(targetState != SettingsPage.HUB) }) { shown -> places.SaveableStateProvider(shown.name) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp)) {
            when (shown) {
                SettingsPage.HUB -> SettingsHub(state, appLock, ibkrOn, lastBackup, onPage)
                SettingsPage.DESIGN -> DesignSettings()
                SettingsPage.START -> StartSettings()
                SettingsPage.PULS -> PulsSettings()
                SettingsPage.LANGUAGE -> TwCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { LanguageChoice() } }
                SettingsPage.CURRENCY -> Group(TwIcons.Globe, tr("Depotwährung"), tr("Alle Summen, G/V und Auswertungen in dieser Währung")) {
                    Segmented(Currency.BASE_CHOICES, Currency.BASE_CHOICES.indexOf(state.base).coerceAtLeast(0), { onBase(Currency.BASE_CHOICES[it]) })
                }
                SettingsPage.IMPORT -> {
                    Group(TwIcons.Import, tr("Daten übernehmen"), tr("Dateien vom Desktop (portfolio, transactions, alerts, cash, config), eine Broker-CSV, ein IBKR-Bericht oder eine Sicherung. Vorhandenes bleibt, eine Sicherung ersetzt alles.")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(tr("Datei wählen"), onImport, Modifier.weight(1f))
                            SecondaryButton(tr("Sicherung"), onExport, Modifier.weight(1f), icon = TwIcons.Shield)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    backup()
                }
                SettingsPage.SYNC -> sync()
                SettingsPage.IBKR -> Group(TwIcons.Link, "Interactive Brokers", tr("Trades, Cash und Positionen per Flex-Abfrage, nur lesend")) { ibkr() }
                SettingsPage.SOURCES -> SourceSettings()
                SettingsPage.AI -> AiSettings()
                SettingsPage.NOTES -> {
                    NoteCheckGroup()
                    Spacer(Modifier.height(10.dp))
                    NoteKindsGroup()
                    Spacer(Modifier.height(10.dp))
                    report()
                }
                SettingsPage.LOCK -> Group(TwIcons.Shield, tr("App-Sperre"), tr("Beim Öffnen und nach 30 Sekunden im Hintergrund mit Fingerabdruck, Gesicht oder Displaysperre entsperren. Das Widget bleibt sichtbar.")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (appLock) tr("An") else tr("Aus"), style = TwType.Label, color = if (appLock) TwColors.Text else TwColors.Muted, modifier = Modifier.weight(1f))
                        androidx.compose.material3.Switch(appLock, onAppLock, Modifier.named(tr("App-Sperre")))
                    }
                }
                SettingsPage.WIDGETS -> {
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
                SettingsPage.DIAGNOSTICS -> DiagnosticsPage()
            }
            Spacer(Modifier.height(40.dp))
        }
    } }
}

/** All pages on one screen, each with what is set there now, and a search for a single setting. */
@Composable
private fun SettingsHub(state: AppState, appLock: Boolean, ibkrOn: Boolean, lastBackup: Long, onPage: (SettingsPage) -> Unit) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
        placeholder = { Text(tr("Einstellung suchen")) }, leadingIcon = { Icon(TwIcons.Search, null, tint = TwColors.Muted) },
        trailingIcon = if (query.isEmpty()) null else ({ IconCircle(TwIcons.Close, tr("Eingabe löschen"), { query = "" }) }),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedBorderColor = TwColors.Stroke, unfocusedContainerColor = TwColors.Card, focusedContainerColor = TwColors.Card))
    if (query.isNotBlank()) {
        val hits = androidx.compose.runtime.remember(query) { com.terminalwidget.core.GlobalSearch.find(query, SearchIndex.settings, 20).flatMap { it.second } }
        Spacer(Modifier.height(12.dp))
        if (hits.isEmpty()) Text(tr("Nichts gefunden."), style = TwType.Body, color = TwColors.Muted)
        else TwCard(padding = 0.dp) {
            hits.forEachIndexed { i, hit ->
                val target = settingsPage(hit.target.substringAfter(':')) ?: return@forEachIndexed
                SettingsRow(target.icon, TwColors.Accent, hit.title, if (hit.title == target.title) "" else target.title, i == hits.lastIndex) { onPage(target) }
            }
        }
        return
    }
    val store = androidx.compose.runtime.remember { com.terminalwidget.app.data.Store(context) }
    val cloud by com.terminalwidget.app.data.CloudManager.status.collectAsState()
    val widgets by androidx.compose.runtime.produceState<Int?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.terminalwidget.app.widget.WidgetOptions.installed(context).size }
    }
    val style = Display.style
    fun onOff(on: Boolean) = if (on) tr("An") else tr("Aus")
    for (part in SettingsPage.Part.entries) {
        Text(part.title, Modifier.semantics { heading() }.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), style = TwType.Label, color = TwColors.Muted)
        val tint = when (part) { SettingsPage.Part.LOOK -> TwColors.Sky; SettingsPage.Part.DATA -> TwColors.Up; SettingsPage.Part.NOTES -> TwColors.Warn }
        TwCard(padding = 0.dp) {
            val rows = SettingsPage.entries.filter { it.part == part }
            rows.forEachIndexed { i, p ->
                val value = when (p) {
                    SettingsPage.HUB, SettingsPage.DIAGNOSTICS -> ""
                    SettingsPage.DESIGN -> Display.schemes[Display.shade]
                    SettingsPage.START -> if (style.glance) tr("Ein Blick") else tr("Übersicht")
                    SettingsPage.PULS -> if (style.puls) style.figure.label + ", " + style.play.label else style.play.label
                    SettingsPage.LANGUAGE -> when (com.terminalwidget.app.TwApp.setting(context)) { "de" -> "Deutsch"; "en" -> "English"; else -> tr("Wie Android") }
                    SettingsPage.CURRENCY -> state.base
                    SettingsPage.IMPORT -> if (lastBackup > 0) stamp(lastBackup) else ""
                    SettingsPage.SYNC -> if (cloud.connected) tr("Verbunden") else onOff(store.syncDir.isNotEmpty())
                    SettingsPage.IBKR -> if (ibkrOn) tr("Verbunden") else tr("Aus")
                    SettingsPage.SOURCES -> "Yahoo"
                    SettingsPage.AI -> "Gemini · Ollama"
                    SettingsPage.NOTES -> com.terminalwidget.core.NoteKind.entries.let { all -> tr("{0} von {1} an", all.size - store.notesOff.size, all.size) }
                    SettingsPage.LOCK -> onOff(appLock)
                    SettingsPage.WIDGETS -> widgets?.takeIf { it > 0 }?.let { tr("{0} aktiv", it) } ?: ""
                }
                SettingsRow(p.icon, tint, p.title, value, i == rows.lastIndex) { onPage(p) }
            }
        }
    }
    val t = if (state.lastUpdate > 0) java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("dd.MM.yyyy HH:mm"), com.terminalwidget.core.I18n.locale).format(Date(state.lastUpdate)) else tr("noch nie")
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("TerminalWidget", style = TwType.BodyStrong, color = TwColors.Muted)
        Text("Version ${BuildConfig.VERSION_NAME}", style = TwType.Caption, color = TwColors.Faint)
        Spacer(Modifier.height(10.dp))
        Text(tr("Marktdaten je Quelle, teils verzögert. Zuletzt geladen: {0}\nNur zur persönlichen Information, keine Anlageberatung.", t),
            style = TwType.Caption, color = TwColors.Faint, textAlign = TextAlign.Center)
    }
}

/** Page for the part of a "settings:…" target after the colon. Numbers are the six tabs from before 3.0. */
internal fun settingsPage(id: String): SettingsPage? = when (id) {
    "0" -> SettingsPage.HUB; "1" -> SettingsPage.SYNC; "2" -> SettingsPage.IMPORT; "3" -> SettingsPage.NOTES; "4" -> SettingsPage.WIDGETS; "5" -> SettingsPage.DIAGNOSTICS
    else -> SettingsPage.entries.firstOrNull { it.name == id }
}

@Composable
private fun SettingsRow(icon: ImageVector, tint: Color, title: String, value: String, last: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick).heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(title, Modifier.padding(horizontal = 12.dp).weight(1f), style = TwType.BodyStrong, color = TwColors.Text)
        // the value gives way first when the font is large
        if (value.isNotEmpty()) Text(value, Modifier.widthIn(max = 140.dp), style = TwType.Label, color = TwColors.Muted, maxLines = 2, textAlign = TextAlign.End)
        Text("›", Modifier.padding(start = 8.dp), style = TwType.Headline, color = TwColors.Faint)
    }
    if (!last) Hairline(start = 58.dp)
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
