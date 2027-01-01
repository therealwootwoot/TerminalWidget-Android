package com.terminalwidget.app.ui

import com.terminalwidget.core.BadDayTone
import com.terminalwidget.core.DayWords
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.core.PulsMood
import com.terminalwidget.core.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import android.content.Context
import androidx.lifecycle.lifecycleScope
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch
import com.terminalwidget.app.Tab
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

internal enum class Module(val label: String) {
    DEPOT(tr("Depot")), MARKET(tr("Marktüberblick")), LIST("Watchlist"),
    ALERTS(tr("Alarme")), EVENTS(tr("Termine")), SYNC(tr("Synchronisierung")),
    REGIME(tr("Marktbreite")), RISK(tr("Depotstreuung")), SIGNALS(tr("Signale der Watchlist"))
}

private val destinations = Tab.entries.filter { it != Tab.Settings }

internal data class Appearance(
    val theme: Int = 0, val accent: Int = Display.OWN, val compact: Boolean = false,
    /** light while Android is in light mode, otherwise [theme] */
    val auto: Boolean = false,
    val modules: List<Module> = Module.entries,
    /** light vibration on taps and while dragging */
    val haptic: Boolean = true,
    /** the mascot */
    val puls: Boolean = true,
    val figure: PulsFigure = PulsFigure.COMET,
    /** the start page is the short one with depot and watchlist, otherwise the overview with its tiles */
    val glance: Boolean = true,
    /** texts, animations and mascot together */
    val play: Playfulness = Playfulness.CLEAR,
    val badDays: BadDayTone = BadDayTone.CHEER,
    val chartPuls: Boolean = true,
    val watchPuls: Boolean = true,
    val weekStory: Boolean = true,
    /** Puls comes in with its trick when the app opens */
    val greet: Boolean = true,
    val expert: Boolean = false,
    val font: Int = 0,
    val navigation: List<Tab> = destinations,
    val favorites: List<String> = emptyList(),
    val shortcuts: Boolean = true,
) {
    val gap get() = if (compact) 8.dp else 14.dp
    val inset get() = if (compact) 10.dp else 16.dp
}

internal object Display {
    var style by mutableStateOf(Appearance())
        private set
    const val LIGHT = 3
    /** Names of the colour schemes. The number is stored: 0 to 3 took the places of Nacht, Graphit, OLED and Hell in 3.0. */
    val schemes = listOf(tr("Nordlicht"), tr("Kristall"), tr("Schwarzgold"), tr("Klar"), tr("Abendrot"), tr("Ozean"), tr("Wald"), tr("Pfirsich"), tr("Zeitung"), "Terminal")
    /** Order in the settings: the new ones first, then the four colourful ones. */
    val order = listOf(0, 1, 2, 3, 8, 9, 4, 5, 6, 7)
    /** Accent that follows the scheme. */
    const val OWN = 4
    fun isLight(shade: Int) = shade == LIGHT || shade == 7 || shade == 8
    /** whether Android itself is in dark mode */
    private var systemDark by mutableStateOf(true)
    /** the scheme on the screen right now */
    val shade: Int get() = when {
        !style.auto -> style.theme
        !systemDark -> style.theme.takeIf(::isLight) ?: LIGHT
        else -> style.theme.takeIf { !isLight(it) } ?: 0
    }
    val light: Boolean get() = isLight(shade)
    private val darkAccents = listOf(Color(0xFF61CAFF), Color(0xFF52E2CB), Color(0xFFC7ABFF), Color(0xFFFFC56F))
    private val lightAccents = listOf(Color(0xFF0B6BCB), Color(0xFF0E7A69), Color(0xFF7443C7), Color(0xFF8F5A00))
    fun own(shade: Int) = when (shade) {
        0 -> Color(0xFF7CF0C8)
        1 -> Color(0xFFD6C6FF)
        2 -> Color(0xFFF2C75C)
        3 -> Color(0xFF1D3BF0)
        4 -> Color(0xFFFF9E7A)
        5 -> Color(0xFF5EEAD4)
        6 -> Color(0xFFD3EE74)
        7 -> Color(0xFFB3401F)
        8 -> Color(0xFF9C1C28)
        else -> Color(0xFFFFB000)
    }
    val accents get() = (if (light) lightAccents else darkAccents) + own(shade)
    /** [style] with another scheme, which brings its own accent. */
    fun withScheme(shade: Int) = style.copy(theme = shade, accent = OWN)
    fun load(context: Context) {
        val p = context.getSharedPreferences("tw_ui", 0)
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        systemDark = night != android.content.res.Configuration.UI_MODE_NIGHT_NO
        val order = p.getString("modules", null)?.split(',')?.mapNotNull { name ->
            Module.entries.find { it.name == name }
        }?.distinct().orEmpty()
        // before 3.0 blue was the accent nobody had chosen: such a phone gets the accent of the new design
        if (!p.getBoolean("designs3", false)) p.edit().putBoolean("designs3", true).apply { if (p.getInt("accent", 0) == 0) putInt("accent", OWN) }.apply()
        style = Appearance(p.getInt("theme", 0).coerceIn(schemes.indices), p.getInt("accent", OWN).coerceIn(0, OWN),
            p.getBoolean("compact", false), p.getBoolean("theme_auto", false), order.ifEmpty { Module.entries },
            p.getBoolean("haptic", true), p.getBoolean("puls", true),
            PulsFigure.restore(p.getString("puls_figure", null)),
            p.getBoolean("glance", true), Playfulness.entries.find { it.name == p.getString("play", null) } ?: Playfulness.CLEAR,
            BadDayTone.entries.find { it.name == p.getString("bad_days", null) } ?: BadDayTone.CHEER,
            chartPuls = p.getBoolean("chart_puls", true),
            watchPuls = p.getBoolean("watch_puls", true),
            weekStory = p.getBoolean("week_story", true),
            greet = p.getBoolean("greet", true),
            expert = p.getBoolean("expert", false),
            font = p.getInt("font", 0).coerceIn(0, 3),
            navigation = (p.getString("navigation", null).orEmpty().split(',').mapNotNull { name ->
                destinations.find { it.name == name }
            } + destinations).distinct(),
            favorites = p.getString("favorites", null).orEmpty().split(',').filter { it.isNotBlank() }.distinct(),
            shortcuts = p.getBoolean("shortcuts", true))
    }
    fun favorite(context: Context, symbol: String) {
        val list = style.favorites
        save(context, style.copy(favorites = if (symbol in list) list - symbol else list + symbol))
    }

    fun save(context: Context, next: Appearance) {
        val favoritesChanged = style.favorites != next.favorites
        style = next
        context.getSharedPreferences("tw_ui", 0).edit().putInt("theme", next.theme)
            .putInt("accent", next.accent).putBoolean("compact", next.compact).putBoolean("theme_auto", next.auto)
            .putBoolean("haptic", next.haptic).putBoolean("puls", next.puls)
            .putBoolean("chart_puls", next.chartPuls)
            .putBoolean("watch_puls", next.watchPuls)
            .putBoolean("week_story", next.weekStory)
            .putBoolean("greet", next.greet)
            .putBoolean("expert", next.expert).putInt("font", next.font)
            .putString("navigation", next.navigation.joinToString(",") { it.name })
            .putString("favorites", next.favorites.joinToString(","))
            .putBoolean("shortcuts", next.shortcuts)
            .putString("puls_figure", next.figure.name).putBoolean("glance", next.glance)
            .putString("play", next.play.name).putString("bad_days", next.badDays.name)
            .putString("modules", next.modules.joinToString(",") { it.name }).apply()
        if (favoritesChanged) {
            val app = context.applicationContext
            val owner = context as? androidx.lifecycle.LifecycleOwner
            owner?.lifecycleScope?.launch {
                runCatching { com.terminalwidget.app.widget.FavoritesWidget().updateAll(app) }
            }
        }
    }
}

/** A card with a small heading above it, the building block of the settings pages. */
@Composable
private fun Part(title: String, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    if (title.isNotEmpty()) Text(title, Modifier.semantics { heading() }.padding(start = 4.dp, top = if (first) 0.dp else 16.dp, bottom = 6.dp), style = TwType.Label, color = TwColors.Muted)
    else Spacer(Modifier.height(16.dp))
    TwCard { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
}

@Composable
internal fun DesignSettings() {
    val context = LocalContext.current
    val s = Display.style
    SchemePicker(s.theme) { Display.save(context, Display.withScheme(it)) }
    Part("") {
        SwitchRow(tr("Hell, wenn Android hell ist"), s.auto, tr("Tagsüber hell, abends dunkel, so wie es in Android eingestellt ist. Im Dunkeln gilt das Farbschema oben.")) { Display.save(context, s.copy(auto = it)) }
    }
    Part(tr("Akzent")) {
        Segmented(listOf(tr("Blau"), tr("Mint"), tr("Flieder"), "Gold", "Design"), s.accent, { Display.save(context, s.copy(accent = it)) })
    }
    Part(tr("Schriftart")) {
        Segmented(listOf("Design", "Inter", "News", "Mono"), s.font, { Display.save(context, s.copy(font = it)) })
    }
    Part(tr("Informationsdichte")) {
        SwitchRow(tr("Expertenmodus"), s.expert, tr("Kennzahlen und Quellen in der Watchlist, offene Trendanalyse im Chart.")) {
            Display.save(context, s.copy(expert = it))
        }
        Segmented(listOf(tr("Komfort"), tr("Kompakt")), if (s.compact) 1 else 0, { Display.save(context, s.copy(compact = it == 1)) })
    }
    Part("") {
        SwitchRow(tr("Feine Vibration"), s.haptic, tr("Beim Tippen und beim Ziehen über Kurven.")) { Display.save(context, s.copy(haptic = it)) }
    }
}

@Composable
internal fun StartSettings() {
    val context = LocalContext.current
    val s = Display.style
    TwCard { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segmented(listOf(tr("Ein Blick"), tr("Übersicht")), if (s.glance) 0 else 1, { Display.save(context, s.copy(glance = it == 0)) })
        Text(tr("Depot und Watchlist auf einer Seite. „Übersicht“ zeigt die Kacheln wie bisher."), style = TwType.Caption, color = TwColors.Muted)
    } }
    Part(tr("Navigation")) {
        SwitchRow(tr("Schnellzugriff"), s.shortcuts, tr("Buchung, Alarm und Termine auf der Startseite.")) {
            Display.save(context, s.copy(shortcuts = it))
        }
        s.navigation.forEachIndexed { index, tab ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tab.title, Modifier.weight(1f), style = TwType.Body)
                MoveButtons(tab.title, index, s.navigation.size) { target ->
                    Display.save(context, s.copy(navigation = s.navigation.toMutableList().apply { add(target, removeAt(index)) }))
                }
            }
        }
    }
    Part(tr("Favoriten")) {
        Text(tr("Wert in der Watchlist gedrückt halten, um ihn hier und auf der Startseite zu merken."), style = TwType.Caption, color = TwColors.Muted)
        s.favorites.forEachIndexed { index, symbol ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(symbol, Modifier.weight(1f), style = TwType.Body)
                MoveButtons(symbol, index, s.favorites.size) { target ->
                    Display.save(context, s.copy(favorites = s.favorites.toMutableList().apply { add(target, removeAt(index)) }))
                }
                TextButton({ Display.favorite(context, symbol) }) { Text(tr("Entfernen")) }
            }
        }
    }
    Part("") {
        SwitchRow(tr("Wochenstory am Sonntag (Test)"), s.weekStory, tr("Drei Seiten zu Depot und Watchlist. Die Kurstage bleiben auf diesem Gerät.")) { Display.save(context, s.copy(weekStory = it)) }
    }
}

@Composable
internal fun PulsSettings() {
    val context = LocalContext.current
    val s = Display.style
    // a weekday, so the samples are about a good and a bad day and not about the weekend
    val day = java.time.LocalDate.of(2026, 1, 5)
    TwCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (s.puls) Puls(PulsMood.DANCE, Modifier.padding(end = 14.dp), 104.dp)
            Column(Modifier.weight(1f)) {
                Text(DayWords.of(2.0, s.play, s.badDays, day).orEmpty(), style = TwType.BodyStrong, color = TwColors.Text)
                Text(tr("Vorschau, ändert sich sofort mit"), Modifier.padding(top = 4.dp), style = TwType.Caption, color = TwColors.Muted)
            }
        }
    }
    if (s.puls) {
        Text(tr("Figur"), Modifier.semantics { heading() }.padding(start = 4.dp, top = 16.dp, bottom = 6.dp), style = TwType.Label, color = TwColors.Muted)
        FigurePicker(s.figure) { Display.save(context, s.copy(figure = it)) }
    }
    Part(tr("Wie verspielt?")) {
        Segmented(Playfulness.entries.map { it.label }, s.play.ordinal, { Display.save(context, s.copy(play = Playfulness.entries[it])) })
        Text(tr("Gilt für Sprüche, Animationen und Puls. Benachrichtigungen bleiben sachlich."), style = TwType.Caption, color = TwColors.Muted)
    }
    Part(tr("An schlechten Tagen")) {
        Segmented(BadDayTone.entries.map { it.label }, s.badDays.ordinal, { Display.save(context, s.copy(badDays = BadDayTone.entries[it])) })
        val sample = DayWords.of(-2.0, s.play, s.badDays, day)
        Text(if (sample == null) tr("An schlechten Tagen gibt es keinen Spruch.") else tr("So klingt das: {0}", sample), style = TwType.Caption, color = TwColors.Muted)
    }
    Part(tr("Wo Puls erscheint")) {
        SwitchRow(tr("Maskottchen Puls"), s.puls, tr("Tanzt, döst oder zittert mit deinem Depot.")) { Display.save(context, s.copy(puls = it)) }
        if (s.puls) {
            SwitchRow(tr("Puls begrüßt dich"), s.greet, tr("Beim Öffnen der App kommt die Figur mit ihrem Kunststück herein.")) { Display.save(context, s.copy(greet = it)) }
            SwitchRow(tr("Puls im Chart"), s.chartPuls, tr("Für einen Spruch auf Puls tippen.")) { Display.save(context, s.copy(chartPuls = it)) }
            SwitchRow(tr("Mini-Puls in der Watchlist"), s.watchPuls, tr("Zeigt die Tagesstimmung neben dem Namen, ganz ohne Bewegung.")) { Display.save(context, s.copy(watchPuls = it)) }
        }
    }
}

/** Small pages in the colours, corners and type of each scheme, two in a row so that every name fits. */
@Composable
private fun SchemePicker(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Display.order.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in row) {
                    val on = i == selected
                    val look = remember(i) { TwColors.look(i) }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(TwColors.Card)
                        .border(if (on) 2.dp else 1.dp, if (on) TwColors.Accent else TwColors.Stroke, RoundedCornerShape(16.dp))
                        .semantics { this.selected = on; role = Role.RadioButton }.pressable({ onSelect(i) }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.fillMaxWidth().height(76.dp).clipToBounds()) {
                            drawRect(Brush.verticalGradient(listOf(look.glow, look.bg)))
                            for (b in look.lights) drawRect(Brush.radialGradient(listOf(b.color, b.color.copy(alpha = 0f)), Offset(size.width * b.x, size.width * b.y), size.width * b.r))
                            val corner = CornerRadius(look.corner.toPx() / 2)
                            val at = Offset(size.width * 0.1f, size.height * 0.24f)
                            val box = Size(size.width * 0.8f, size.height * 0.62f)
                            drawRoundRect(look.card, at, box, corner)
                            drawRoundRect(look.stroke, at, box, corner, style = Stroke(1.dp.toPx()))
                            val line = Path().apply {
                                listOf(0.72f, 0.6f, 0.66f, 0.46f, 0.52f, 0.36f).forEachIndexed { n, y ->
                                    val x = size.width * (0.18f + n * 0.128f)
                                    if (n == 0) moveTo(x, size.height * y) else lineTo(x, size.height * y)
                                }
                            }
                            drawPath(line, look.accent, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        Text(Display.schemes[i], Modifier.padding(vertical = 9.dp), style = TwType.Label.copy(fontFamily = look.font), maxLines = 1,
                            color = if (on) TwColors.Text else TwColors.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun FigurePicker(selected: PulsFigure, onSelect: (PulsFigure) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (figure in PulsFigure.entries) {
            val on = figure == selected
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .border(if (on) 2.dp else 1.dp, if (on) TwColors.Accent else TwColors.Stroke, RoundedCornerShape(12.dp))
                .semantics { this.selected = on; role = Role.RadioButton }.pressable({ onSelect(figure) }),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.padding(top = 8.dp).height(46.dp), contentAlignment = Alignment.Center) { PulsStill(figure, 56.dp) }
                Text(figure.label, Modifier.padding(vertical = 6.dp), style = TwType.Caption, maxLines = 1,
                    color = if (on) TwColors.Text else TwColors.Muted)
            }
        }
    }
}

/** Changing the language starts the app again. */
@Composable
internal fun LanguageChoice() {
    val context = LocalContext.current
    val keys = listOf("de", "en", "system")
    Text(tr("Sprache"), style = TwType.Label, color = TwColors.Text)
    Segmented(listOf("Deutsch", "English", tr("Wie Android")), keys.indexOf(com.terminalwidget.app.TwApp.setting(context)).coerceAtLeast(0), {
        com.terminalwidget.app.TwApp.switchLanguage(context, keys[it])
    })
}

@Composable
internal fun DashboardEditor(close: () -> Unit) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(Display.style.modules) }
    TwSheet(onDismissRequest = close, title = { Text(tr("Übersicht anpassen")) }, text = {
        Column {
            (order + (Module.entries - order.toSet())).forEach { module ->
                val i = order.indexOf(module)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(i >= 0, { order = if (it) order + module else order - module },
                        enabled = i < 0 || order.size > 1, modifier = Modifier.semantics { contentDescription = module.label })
                    Text(module.label, Modifier.weight(1f), style = TwType.Body)
                    if (i >= 0) MoveButtons(module.label, i, order.size) { target ->
                        order = order.toMutableList().apply { add(target, removeAt(i)) }
                    }
                }
            }
        }
    }, confirmButton = {
        Button(onClick = { Display.save(context, Display.style.copy(modules = order)); close() }) { Text(tr("Speichern")) }
    }, dismissButton = { TextButton(onClick = { order = Module.entries }) { Text(tr("Standard")) } })
}

@Composable
private fun MoveButtons(label: String, index: Int, size: Int, move: (Int) -> Unit) {
    for (delta in listOf(-1, 1)) {
        val target = index + delta
        IconButton(onClick = { move(target) }, enabled = target in 0 until size, modifier = Modifier.semantics {
            contentDescription = label + if (delta < 0) tr(" nach oben") else tr(" nach unten")
        }) { Text(if (delta < 0) "↑" else "↓", style = TwType.Title) }
    }
}
