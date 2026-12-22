package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.terminalwidget.app.AppState
import com.terminalwidget.app.data.WeekPrices
import com.terminalwidget.core.*
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun WeekCard(state: AppState, modifier: Modifier = Modifier) {
    val style = Display.style
    if (!style.weekStory) return
    val app = LocalContext.current.applicationContext
    val prefs = remember { app.getSharedPreferences("tw_ui", 0) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        day = LocalDate.now()
        onPauseOrDispose { }
    }
    LaunchedEffect(day) {
        val now = ZonedDateTime.now()
        delay(Duration.between(now, day.plusDays(1).atStartOfDay(now.zone)).toMillis().coerceAtLeast(1))
        day = LocalDate.now()
    }
    val sunday = storySunday(day)
    var seen by remember(sunday) { mutableStateOf(prefs.getString("week_seen", null)) }
    var open by rememberSaveable(sunday.toString(), state.activeDepot, state.activeList) { mutableStateOf(false) }
    if (!open && !storyAvailable(day, seen, style.weekStory)) return
    var story by remember(sunday, state.activeDepot, state.activeList) { mutableStateOf<WeekStory?>(null) }
    LaunchedEffect(sunday, state.lastUpdate, state.positions, state.watchlist, state.activeDepot, state.activeList) {
        story = withContext(Dispatchers.IO) {
            WeekStory(sunday, state.positions.map { it.ticker }, state.watchlist, WeekPrices.load(app))
        }
    }
    val week = story?.takeIf { it.available } ?: return
    val dates = I18n.dates("d.M.")
    val period = week.monday.format(dates) + " – " + week.friday.format(dates)
    TwCard(modifier, onClick = { open = true }) {
        Text(tr("Wochenstory · {0}", period), style = TwType.BodyStrong, color = TwColors.Text)
        Text(tr("Depot und Watchlist auf drei Seiten ansehen ›"), style = TwType.Label, color = TwColors.Accent)
    }
    if (open) WeekPages(week, onClose = { open = false }, onRead = {
        seen = sunday.toString()
        prefs.edit().putString("week_seen", seen).apply()
    })
}

@Composable
internal fun WeekPages(week: WeekStory, onClose: () -> Unit, onRead: () -> Unit) {
    val style = Display.style
    val pages = remember(week, style.play, style.badDays) { week.pages(style.play, style.badDays) }
    // Buttons and swipes share a single page index, also when the sheet is still opening.
    var index by rememberSaveable(week.sunday.toString()) { mutableIntStateOf(0) }
    val last = index == pages.lastIndex
    var read by rememberSaveable(week.sunday.toString()) { mutableStateOf(false) }
    LaunchedEffect(last) {
        if (last && !read) {
            read = true
            onRead()
        }
    }
    TwSheet(
        onDismissRequest = onClose,
        title = { Text(tr("Wochenstory") + "  ·  ${index + 1} / ${pages.size}", color = TwColors.Text) },
        text = {
            Column(Modifier.fillMaxWidth().pointerInput(pages.size) {
                val threshold = 44.dp.toPx()
                var distance = 0f
                detectHorizontalDragGestures(
                    onDragStart = { distance = 0f },
                    onHorizontalDrag = { change, dx -> change.consume(); distance += dx },
                    onDragEnd = {
                        if (distance <= -threshold && index < pages.lastIndex) index++
                        if (distance >= threshold && index > 0) index--
                    },
                )
            }) {
                val page = pages[index]
                Text(page.title, style = TwType.BodyStrong, color = TwColors.Text)
                Text(page.text, Modifier.padding(top = 8.dp), style = TwType.Body, color = TwColors.Text)
                Text(tr("Vom ersten bis zum letzten erfassten Kurs der Woche. Aktuelle Zusammensetzung, ohne Gewichtung."),
                    Modifier.padding(top = 16.dp), style = TwType.Caption, color = TwColors.Muted)
                if (week.partial) Text(tr("Für einzelne Werte oder Tage fehlen Kurse."), style = TwType.Caption, color = TwColors.Muted)
            }
        },
        dismissButton = {
            if (index > 0) TextButton(onClick = { index-- }) { Text(tr("Zurück")) }
            else TextButton(onClick = onClose) { Text(tr("Später")) }
        },
        confirmButton = {
            TextButton(onClick = { if (last) onClose() else index++ }) {
                Text(if (last) tr("Fertig") else tr("Weiter"))
            }
        },
    )
}
