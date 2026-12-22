package com.terminalwidget.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.data.NoteChecks
import com.terminalwidget.app.data.Notifier
import com.terminalwidget.app.data.ReportWorker
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Health
import com.terminalwidget.core.HealthRow
import com.terminalwidget.core.I18n
import com.terminalwidget.core.NoteCheck
import com.terminalwidget.core.NoteEntry
import com.terminalwidget.core.NoteKind
import com.terminalwidget.core.NoteResult
import com.terminalwidget.core.QuietHours
import com.terminalwidget.core.tr
import java.time.Instant
import java.time.ZoneId

/** A label with a switch, read as one control by a screen reader. */
@Composable
internal fun SwitchRow(label: String, on: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = TwType.Label, color = TwColors.Text)
            if (hint != null) Text(hint, style = TwType.Caption, color = TwColors.Muted)
        }
        Spacer(Modifier.width(8.dp))
        Switch(on, onChange, Modifier.semantics { contentDescription = label })
    }
}

/** Value with a button to lower and one to raise it. */
@Composable
internal fun StepRow(label: String, value: String, onDown: () -> Unit, onUp: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = TwType.Label, color = TwColors.Muted)
        IconCircle(TwIcons.Minus, tr("{0} früher", label), onDown)
        Text(value, style = TwType.Num, color = TwColors.Text)
        IconCircle(TwIcons.Plus, tr("{0} später", label), onUp)
    }
}

internal fun stamp(at: Long, pattern: String = "dd.MM. HH:mm"): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(I18n.dates(pattern))

private fun openAndroidSettings(context: Context, channel: String? = null) {
    val i = if (channel == null) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        else Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
    i.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** One switch per kind. Sound and vibration belong to Android, so each kind links to its page there. */
@Composable
internal fun NoteKindsGroup() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var off by remember { mutableStateOf(store.notesOff) }
    Group(TwIcons.Bell, tr("Was gemeldet wird"), tr("Jede Art lässt sich einzeln abschalten. Ton und Vibration stellst du je Art in Android ein.")) {
        NoteKind.entries.forEach { k ->
            SwitchRow(k.label, k !in off, k.hint) { on ->
                off = if (on) off - k else off + k
                store.notesOff = off
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NoteKind.entries.filter { it !in off }.forEach { k ->
                Chip(tr("Ton: {0}", k.label), false) { Notifier.ensureChannel(context); openAndroidSettings(context, k.channel) }
            }
        }
    }
}

@Composable
internal fun NoteCheckGroup() {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<HealthRow>?>(null) }
    var run by remember { mutableIntStateOf(0) }
    var planned by remember { mutableStateOf(false) }
    val logged by Notifier.logged.collectAsState()
    val log = remember(logged) { Store(context).noteLog }
    // coming back from the Android settings has to show the new state
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { run++; onPauseOrDispose { } }
    LaunchedEffect(run, logged) { rows = NoteCheck.rows(NoteChecks.collect(context)) }
    NoteCheckView(rows ?: return, log, planned,
        onTest = { NoteChecks.send(context) },
        onLater = { NoteChecks.sendLater(context); planned = true },
        onSettings = { openAndroidSettings(context) })
}

@Composable
internal fun NoteCheckView(rows: List<HealthRow>, log: List<NoteEntry>, planned: Boolean, onTest: () -> Unit, onLater: () -> Unit, onSettings: () -> Unit) {
    val ok = NoteCheck.ok(rows)
    Group(TwIcons.Shield, if (ok) tr("Benachrichtigungen kommen durch") else tr("Benachrichtigungen kommen nicht sicher an"),
        tr("Prüft, ob Android etwas zurückhält, und sendet auf Wunsch einen Test."), tint = if (ok) TwColors.Up else TwColors.Warn) {
        rows.forEach { r ->
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    Text(r.area, Modifier.weight(1f), style = TwType.Label, color = TwColors.Text)
                    Text(r.health.label, style = TwType.Label, color = when (r.health) {
                        Health.OK -> TwColors.Up
                        Health.INFO -> TwColors.Muted
                        Health.PROBLEM -> TwColors.Warn
                    })
                }
                Text(r.text, style = TwType.Caption, color = TwColors.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(tr("Test jetzt"), onTest, Modifier.weight(1f))
            SecondaryButton(tr("Test in 1 Min."), onLater, Modifier.weight(1f))
        }
        if (planned) Text(tr("Geplant. Schließ jetzt die App und warte. Der Test läuft wie ein echter Alarm und kann im Energiesparmodus einige Minuten später kommen."),
            style = TwType.Caption, color = TwColors.Text)
        if (!ok) PrimaryButton(tr("Android-Einstellungen öffnen"), onSettings, Modifier.fillMaxWidth())
        if (log.isNotEmpty()) {
            var all by remember { mutableStateOf(false) }
            Text(tr("Letzte Benachrichtigungen"), style = TwType.Label, color = TwColors.Text)
            log.take(if (all) NoteCheck.KEEP else 4).forEach { e ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = TwType.Caption, color = TwColors.Text)
                        Text(stamp(e.at), style = TwType.Caption, color = TwColors.Faint)
                    }
                    Text(NoteCheck.label(e.result), style = TwType.Caption, color = when (e.result) {
                        NoteResult.SHOWN -> TwColors.Up
                        NoteResult.OFF -> TwColors.Muted
                        else -> TwColors.Warn
                    })
                }
            }
            if (!all && log.size > 4) SecondaryButton(tr("Alle zeigen"), { all = true })
        }
    }
}

/** When the two daily reports are sent. */
@Composable
internal fun ReportTimes(morning: Boolean, evening: Boolean) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var times by remember { mutableStateOf(store.reportTime(false) to store.reportTime(true)) }
    fun move(late: Boolean, steps: Int) {
        val next = NoteCheck.shift(if (late) times.second else times.first, steps, if (late) NoteCheck.EVENING else NoteCheck.MORNING)
        store.setReportTime(late, next)
        times = if (late) times.first to next else next to times.second
        ReportWorker.schedule(context)
    }
    if (morning) StepRow(tr("Morgenbericht"), NoteCheck.clock(times.first), { move(false, -1) }, { move(false, 1) })
    if (evening) StepRow(tr("Abendbericht"), NoteCheck.clock(times.second), { move(true, -1) }, { move(true, 1) })
}

/** Quiet hours: alerts that fire then show up silently. */
@Composable
fun QuietHoursGroup(spec: String, onChange: (String) -> Unit) {
    val own = spec.isNotEmpty() && QuietHours.PRESETS.none { it.first == spec }
    var open by remember { mutableStateOf(own) }
    Group(TwIcons.Bell, tr("Ruhezeit für Alarme"), tr("In dieser Zeit erscheinen Alarme weiterhin, aber ohne Ton und Vibration.")) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuietHours.PRESETS.forEach { (key, label) -> Chip(label, !open && key == spec) { open = false; onChange(key) } }
            Chip(tr("Eigene"), open) { open = true; if (QuietHours.parse(spec) == null) onChange("22-7") }
        }
        val (from, to) = QuietHours.parse(spec) ?: return@Group
        if (open) {
            fun set(a: Int, b: Int) = onChange("${(a + 24) % 24}-${(b + 24) % 24}")
            // equal hours would mean "never", so that hour is skipped
            StepRow(tr("Von"), "$from:00", { set(if ((from + 23) % 24 == to) from - 2 else from - 1, to) }, { set(if ((from + 1) % 24 == to) from + 2 else from + 1, to) })
            StepRow(tr("Bis"), "$to:00", { set(from, if ((to + 23) % 24 == from) to - 2 else to - 1) }, { set(from, if ((to + 1) % 24 == from) to + 2 else to + 1) })
        }
    }
}
