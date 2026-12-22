package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.BuildConfig
import com.terminalwidget.app.data.DiagnosticsData
import com.terminalwidget.core.Diagnostics
import com.terminalwidget.core.Health
import com.terminalwidget.core.HealthRow

@Composable
internal fun DiagnosticsPage() {
    val context = LocalContext.current
    var run by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<HealthRow>?>(null) }
    LaunchedEffect(run) { rows = Diagnostics.check(DiagnosticsData.collect(context)) + com.terminalwidget.app.data.Measure.rows(context) }
    DiagnosticsList(rows ?: return, onCheck = { run++ }, onCopy = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
            ClipData.newPlainText(tr("Diagnose"), Diagnostics.report(BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT, rows.orEmpty())))
    })
}

@Composable
internal fun DiagnosticsList(rows: List<HealthRow>, onCheck: () -> Unit, onCopy: () -> Unit) {
    val problems = rows.count { it.health == Health.PROBLEM }
    var copied by remember(rows) { mutableStateOf(false) }
    Group(TwIcons.Shield, if (problems == 0) tr("Keine Probleme gefunden") else if (problems == 1) tr("1 Punkt prüfen") else tr("{0} Punkte prüfen", problems),
        tr("Prüft den Zustand auf diesem Handy. Es wird nichts gesendet."), tint = if (problems == 0) TwColors.Up else TwColors.Warn) {
        rows.forEach { r ->
            Hairline()
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(r.area, Modifier.weight(1f), style = TwType.BodyStrong, color = TwColors.Text)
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
            PrimaryButton(tr("Neu prüfen"), onCheck, Modifier.weight(1f))
            SecondaryButton(if (copied) tr("Kopiert") else tr("Kopieren"), { onCopy(); copied = true }, Modifier.weight(1f))
        }
        Text(tr("Der kopierte Text enthält keine Symbole, Beträge oder Zugangsdaten."), Modifier.padding(top = 8.dp), style = TwType.Caption, color = TwColors.Muted)
    }
}
