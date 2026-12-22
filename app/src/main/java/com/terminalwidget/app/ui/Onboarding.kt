package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.R

/** First run: what the app does, then how to start (sample watchlist, desktop data, or empty). */
@Composable
fun Onboarding(onSample: () -> Unit, onImport: () -> Unit, onEmpty: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(TwColors.AccentDeep.copy(alpha = 0.18f), TwColors.Bg, TwColors.Bg))),
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            LanguageChoice()
            Spacer(Modifier.height(24.dp))
            AnimatedVisibility(shown, enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { it / 4 }) {
                Column {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(TwColors.Card), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(64.dp))
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(64.dp))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(tr("Dein Markt.\nAuf einen Blick."), style = TwType.Hero.copy(lineHeight = TwType.Hero.fontSize * 1.15f), color = TwColors.Text)
                    Spacer(Modifier.height(10.dp))
                    Text(tr("TerminalWidget bringt Watchlist, Charts, Depot und Alarme vom Desktop auf dein Handy."),
                        style = TwType.Body, color = TwColors.Muted)
                }
            }
            Spacer(Modifier.height(32.dp))
            AnimatedVisibility(shown, enter = fadeIn(tween(500, delayMillis = 200)) + slideInVertically(tween(500, delayMillis = 200)) { it / 4 }) {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Feature(TwIcons.Watchlist, tr("Live-Watchlist"), tr("Kurse, Vor- und Nachbörse, RSI und 52-Wochen-Abstand wie am Desktop."))
                    Feature(TwIcons.Chart, tr("Profi-Charts"), tr("Linie oder Kerzen, SMA, VWAP, Bollinger, RSI und Volumen."))
                    Feature(TwIcons.Depot, tr("Depot und Analyse"), tr("Wert, Gewinn, Rendite, Dividenden und Cash-Konto."))
                    Feature(TwIcons.Bell, tr("Alarme"), tr("Benachrichtigung bei Kursmarken, Tagesänderung oder Depotwert."))
                }
            }
            Spacer(Modifier.weight(1f, fill = true))
            Spacer(Modifier.height(32.dp))
            PrimaryButton(tr("Mit Beispiel-Watchlist starten"), onSample, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            SecondaryButton(tr("Daten vom Desktop übernehmen"), onImport, Modifier.fillMaxWidth(), icon = TwIcons.Import)
            Spacer(Modifier.height(6.dp))
            Text(tr("Leer beginnen"), style = TwType.Label, color = TwColors.Muted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onEmpty).padding(vertical = 14.dp))
            Text(tr("Kurse von Yahoo Finance, teils verzögert. Keine Anlageberatung."), style = TwType.Caption, color = TwColors.Faint,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(TwColors.Accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = TwColors.Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = TwType.BodyStrong, color = TwColors.Text)
            Text(text, style = TwType.Caption.copy(lineHeight = TwType.Caption.fontSize * 1.4f), color = TwColors.Muted)
        }
    }
}

/** Thin warning strip under the app bar while no quotes can be loaded. */
@Composable
fun OfflineBanner(updated: String, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(TwColors.Warn.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(TwColors.Warn))
        Spacer(Modifier.width(10.dp))
        Text(tr("Keine Verbindung") + if (updated.isNotEmpty()) " · $updated" else "", style = TwType.Label, color = TwColors.Warn, modifier = Modifier.weight(1f))
        Text(tr("Erneut"), style = TwType.Label, color = TwColors.Text, modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable(onRetry).padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
