package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.Tab
import com.terminalwidget.core.DayLine
import com.terminalwidget.core.DayWords
import com.terminalwidget.core.tr
import java.time.LocalDate

/** The short start page: Puls with a word for the day, what is going on, the depot and the whole watchlist. */
@Composable
internal fun Glance(state: AppState, vm: AppViewModel, open: (String) -> Unit, quick: (String) -> Unit, navigate: (Tab, Boolean) -> Unit) {
    val context = LocalContext.current
    val style = Display.style
    val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    Refreshable(state.refreshing, vm::refresh) {
        LazyVerticalGrid(GridCells.Adaptive(320.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            item(span = whole) { DayHeader(state) }
            item(span = whole) { QuickAccess(state, open, quick) }
            item(span = whole) { WhatsUp(state, open) }
            item(span = whole) { WeekCard(state, Modifier.padding(top = style.gap)) }
            item(span = whole) {
                Box(Modifier.padding(top = style.gap)) {
                    if (state.positions.isEmpty()) Panel(tr("Depot"), TwIcons.Depot, { navigate(Tab.Depot, false) }) {
                        Hint(tr("Position anlegen oder Buchungen importieren"))
                    } else DepotHeroCard(state, { navigate(Tab.Depot, false) }, chart = if (style.compact) 56.dp else 72.dp)
                }
            }
            item(span = whole) {
                SectionHeader(state.lists.find { it.id == state.activeList }?.name ?: "Watchlist", action = tr("Bearbeiten"), onAction = { navigate(Tab.Watchlist, false) })
            }
            if (state.watchlist.isEmpty()) item(span = whole) { Hint(tr("Ersten Wert zur Watchlist hinzufügen")) }
            else if (state.quotes.isEmpty() && state.refreshing) items(4) { Skeleton(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(36.dp)) }
            else items(state.watchlist, key = { it }) { symbol ->
                Column {
                    QuoteRow(symbol, state.quotes[symbol], open, Modifier.padding(horizontal = 4.dp, vertical = if (style.compact) 0.dp else 4.dp), name = !style.compact)
                    Hairline()
                }
            }
            item(span = whole) {
                TextButton(onClick = { Display.save(context, style.copy(glance = false)) }, Modifier.padding(top = 8.dp, bottom = 24.dp)) { Text(tr("Übersicht mit allen Kacheln")) }
            }
        }
    }
}

@Composable
private fun DayHeader(state: AppState) {
    val style = Display.style
    val today = LocalDate.now()
    val words = remember(state.summary, state.watchlist, state.quotes, style.play, style.badDays, today) {
        DayWords.of(state.dayChange(), style.play, style.badDays, today, depot = state.positions.isNotEmpty())
    }
    // once per opening the figure comes in with its trick and says hello before the words for the day
    val hello = remember { Greeting.take() }
    val stay = remember { androidx.compose.animation.core.Animatable(if (hello) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { stay.animateTo(1f, androidx.compose.animation.core.tween(3200, easing = androidx.compose.animation.core.LinearEasing)) }
    val greeting = stay.value < 1f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PulsOf(state, Modifier.padding(end = 14.dp), 104.dp, enter = hello)
        Column(Modifier.weight(1f)) {
            androidx.compose.animation.Crossfade(if (greeting) tr("Schön, dass du da bist!") else words, label = "hello") { text ->
                if (text != null) Text(text, style = TwType.BodyStrong, color = TwColors.Text)
            }
            Text(todayLabel(), Modifier.padding(top = 2.dp), style = TwType.Label, color = TwColors.Muted)
        }
    }
}

/** One line: the biggest move, else the next date, else a quiet day. */
@Composable
private fun WhatsUp(state: AppState, open: (String) -> Unit) {
    val dates = nextDates(state)
    val line = remember(state.quotes, state.watchlist, state.positions, dates) {
        val symbols = (state.positions.map { it.ticker } + state.watchlist).distinct()
        DayLine.of(symbols.mapNotNull { state.quotes[it] }, dates, state.dayChange())
    } ?: return
    TwCard(Modifier.padding(top = Display.style.gap), onClick = line.symbol?.let { s -> { open(s) } }, padding = 0.dp) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line.text, Modifier.weight(1f), style = TwType.Label, color = TwColors.Text)
            if (line.changePct != null) ChangePill(line.changePct)
            if (line.symbol != null) Text("›", Modifier.padding(start = 10.dp), style = TwType.Headline, color = TwColors.Muted)
        }
    }
}
