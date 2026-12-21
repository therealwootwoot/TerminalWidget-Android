package com.terminalwidget.app.ui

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
    LaunchedEffect(run) { rows = Diagnostics.check(DiagnosticsData.collect(context)) }
    DiagnosticsList(rows ?: return, onCheck = { run++ }, onCopy = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
            ClipData.newPlainText("Diagnose", Diagnostics.report(BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT, rows.orEmpty())))
    })
}

@Composable
internal fun DiagnosticsList(rows: List<HealthRow>, onCheck: () -> Unit, onCopy: () -> Unit) {
    val problems = rows.count { it.health == Health.PROBLEM }
    var copied by remember(rows) { mutableStateOf(false) }
    Group(TwIcons.Shield, if (problems == 0) "Keine Probleme gefunden" else if (problems == 1) "1 Punkt prüfen" else "$problems Punkte prüfen",
        "Prüft den Zustand auf diesem Handy. Es wird nichts gesendet.", tint = if (problems == 0) TwColors.Up else TwColors.Warn) {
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
            PrimaryButton("Neu prüfen", onCheck, Modifier.weight(1f))
            SecondaryButton(if (copied) "Kopiert" else "Kopieren", { onCopy(); copied = true }, Modifier.weight(1f))
        }
        Text("Der kopierte Text enthält keine Symbole, Beträge oder Zugangsdaten.", Modifier.padding(top = 8.dp), style = TwType.Caption, color = TwColors.Muted)
    }
}
