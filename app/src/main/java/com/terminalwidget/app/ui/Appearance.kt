package com.terminalwidget.app.ui

import com.terminalwidget.core.BadDayTone
import com.terminalwidget.core.DayWords
import com.terminalwidget.core.Playfulness
import com.terminalwidget.core.PulsFigure
import com.terminalwidget.core.PulsMood
import com.terminalwidget.core.tr
import androidx.compose.foundation.Canvas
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
    REGIME(tr("Marktbreite")), RISK(tr("Depotstreuung"))
}

internal data class Appearance(
    val theme: Int = 0, val accent: Int = 0, val compact: Boolean = false,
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
) {
    val gap get() = if (compact) 8.dp else 14.dp
    val inset get() = if (compact) 10.dp else 16.dp
}

internal object Display {
    var style by mutableStateOf(Appearance())
        private set
    const val LIGHT = 3
    /** Names of the colour schemes. The first four are the calm ones, the rest has a mood of its own. */
    val schemes = listOf(tr("Nacht"), tr("Graphit"), "OLED", tr("Hell"), tr("Abendrot"), tr("Ozean"), tr("Wald"), tr("Pfirsich"))
    const val CALM = 4
    /** Accent that follows the scheme. */
    const val OWN = 4
    fun isLight(shade: Int) = shade == LIGHT || shade == 7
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
    private val lightAccents = listOf(Color(0xFF0B6BCB), Color(0xFF0F7F6E), Color(0xFF7443C7), Color(0xFF8F5A00))
    fun own(shade: Int) = when (shade) {
        4 -> Color(0xFFFF9E7A)
        5 -> Color(0xFF5EEAD4)
        6 -> Color(0xFFD3EE74)
        7 -> Color(0xFFB3401F)
        else -> (if (isLight(shade)) lightAccents else darkAccents)[0]
    }
    val accents get() = (if (light) lightAccents else darkAccents) + own(shade)
    /** [style] with another scheme: a colourful one comes with its own accent, a calm one goes back to blue. */
    fun withScheme(shade: Int) = style.copy(theme = shade, accent = when {
        shade >= CALM -> OWN
        style.accent == OWN -> 0
        else -> style.accent
    })
    fun load(context: Context) {
        val p = context.getSharedPreferences("tw_ui", 0)
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        systemDark = night != android.content.res.Configuration.UI_MODE_NIGHT_NO
        val order = p.getString("modules", null)?.split(',')?.mapNotNull { name ->
            Module.entries.find { it.name == name }
        }?.distinct().orEmpty()
        style = Appearance(p.getInt("theme", 0).coerceIn(schemes.indices), p.getInt("accent", 0).coerceIn(0, OWN),
            p.getBoolean("compact", false), p.getBoolean("theme_auto", false), order.ifEmpty { Module.entries },
            p.getBoolean("haptic", true), p.getBoolean("puls", true),
            PulsFigure.restore(p.getString("puls_figure", null)),
            p.getBoolean("glance", true), Playfulness.entries.find { it.name == p.getString("play", null) } ?: Playfulness.CLEAR,
            BadDayTone.entries.find { it.name == p.getString("bad_days", null) } ?: BadDayTone.CHEER,
            chartPuls = p.getBoolean("chart_puls", true),
            watchPuls = p.getBoolean("watch_puls", true),
            weekStory = p.getBoolean("week_story", true))
    }
    fun save(context: Context, next: Appearance) {
        style = next
        context.getSharedPreferences("tw_ui", 0).edit().putInt("theme", next.theme)
            .putInt("accent", next.accent).putBoolean("compact", next.compact).putBoolean("theme_auto", next.auto)
            .putBoolean("haptic", next.haptic).putBoolean("puls", next.puls)
            .putBoolean("chart_puls", next.chartPuls)
            .putBoolean("watch_puls", next.watchPuls)
            .putBoolean("week_story", next.weekStory)
            .putString("puls_figure", next.figure.name).putBoolean("glance", next.glance)
            .putString("play", next.play.name).putString("bad_days", next.badDays.name)
            .putString("modules", next.modules.joinToString(",") { it.name }).apply()
    }
}

@Composable
internal fun AppearanceSettings() {
    val context = LocalContext.current
    val s = Display.style
    Group(TwIcons.Widget, tr("Darstellung")) {
        LanguageChoice()
        Text(tr("Farbschema"), style = TwType.Label)
        SchemePicker(s.theme) { Display.save(context, Display.withScheme(it)) }
        SwitchRow(tr("Hell, wenn Android hell ist"), s.auto, tr("Tagsüber hell, abends dunkel, so wie es in Android eingestellt ist. Im Dunkeln gilt das Farbschema oben.")) { Display.save(context, s.copy(auto = it)) }
        Text(tr("Akzent"), style = TwType.Label)
        Segmented(listOf(tr("Blau"), tr("Mint"), tr("Flieder"), "Gold", "Design"), s.accent, { Display.save(context, s.copy(accent = it)) })
        Text(tr("Informationsdichte"), style = TwType.Label)
        Segmented(listOf(tr("Komfort"), tr("Kompakt")), if (s.compact) 1 else 0, { Display.save(context, s.copy(compact = it == 1)) })
        Text(tr("Startseite"), style = TwType.Label)
        Segmented(listOf(tr("Ein Blick"), tr("Übersicht")), if (s.glance) 0 else 1, { Display.save(context, s.copy(glance = it == 0)) })
        Text(tr("Depot und Watchlist auf einer Seite. „Übersicht“ zeigt die Kacheln wie bisher."), style = TwType.Caption, color = TwColors.Muted)
        Text(tr("Wie verspielt?"), style = TwType.Label)
        Segmented(Playfulness.entries.map { it.label }, s.play.ordinal, { Display.save(context, s.copy(play = Playfulness.entries[it])) })
        Text(tr("Gilt für Sprüche, Animationen und Puls. Benachrichtigungen bleiben sachlich."), style = TwType.Caption, color = TwColors.Muted)
        Text(tr("An schlechten Tagen"), style = TwType.Label)
        Segmented(BadDayTone.entries.map { it.label }, s.badDays.ordinal, { Display.save(context, s.copy(badDays = BadDayTone.entries[it])) })
        // a weekday, so the sample is about a bad day and not about the weekend
        val sample = DayWords.of(-2.0, s.play, s.badDays, java.time.LocalDate.of(2026, 1, 5))
        Text(if (sample == null) tr("An schlechten Tagen gibt es keinen Spruch.") else tr("So klingt das: {0}", sample), style = TwType.Caption, color = TwColors.Muted)
        SwitchRow(tr("Maskottchen Puls"), s.puls, tr("Tanzt, döst oder zittert mit deinem Depot.")) { Display.save(context, s.copy(puls = it)) }
        if (s.puls) {
            SwitchRow(tr("Puls im Chart"), s.chartPuls, tr("Für einen Spruch auf Puls tippen.")) { Display.save(context, s.copy(chartPuls = it)) }
            SwitchRow(tr("Mini-Puls in der Watchlist"), s.watchPuls, tr("Zeigt die Tagesstimmung neben dem Namen, ganz ohne Bewegung.")) { Display.save(context, s.copy(watchPuls = it)) }
            FigurePicker(s.figure) { Display.save(context, s.copy(figure = it)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (mood in listOf(PulsMood.DANCE, PulsMood.DOZE, PulsMood.SHIVER)) Puls(mood, width = 84.dp)
            }
        }
        SwitchRow(tr("Wochenstory am Sonntag (Test)"), s.weekStory, tr("Drei Seiten zu Depot und Watchlist. Die Kurstage bleiben auf diesem Gerät.")) { Display.save(context, s.copy(weekStory = it)) }
        SwitchRow(tr("Feine Vibration"), s.haptic, tr("Beim Tippen und beim Ziehen über Kurven.")) { Display.save(context, s.copy(haptic = it)) }
    }
}

/** Two rows of small pages in the colours of each scheme. */
@Composable
private fun SchemePicker(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Display.schemes.indices.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in row) {
                    val on = i == selected
                    val look = TwColors.look(i)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .border(if (on) 2.dp else 1.dp, if (on) TwColors.Accent else TwColors.Stroke, RoundedCornerShape(12.dp))
                        .semantics { this.selected = on; role = Role.RadioButton }.pressable({ onSelect(i) }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.fillMaxWidth().height(44.dp).clipToBounds()) {
                            drawRect(Brush.verticalGradient(listOf(look[0], look[1])))
                            drawRoundRect(look[2], Offset(size.width * 0.12f, size.height * 0.3f), Size(size.width * 0.76f, size.height * 0.9f), CornerRadius(6.dp.toPx()))
                            val line = Path().apply {
                                listOf(0.75f, 0.6f, 0.7f, 0.45f, 0.5f).forEachIndexed { n, y ->
                                    val x = size.width * (0.22f + n * 0.14f)
                                    if (n == 0) moveTo(x, size.height * y) else lineTo(x, size.height * y)
                                }
                            }
                            drawPath(line, look[3], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        Text(Display.schemes[i], Modifier.padding(vertical = 6.dp), style = TwType.Caption, maxLines = 1,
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
                    if (i >= 0) for (delta in listOf(-1, 1)) {
                        val target = i + delta
                        IconButton(onClick = {
                            order = order.toMutableList().apply { add(target, removeAt(i)) }
                        }, enabled = target in order.indices, modifier = Modifier.semantics {
                            contentDescription = module.label + if (delta < 0) tr(" nach oben") else tr(" nach unten")
                        }) { Text(if (delta < 0) "↑" else "↓", style = TwType.Title) }
                    }
                }
            }
        }
    }, confirmButton = {
        Button(onClick = { Display.save(context, Display.style.copy(modules = order)); close() }) { Text(tr("Speichern")) }
    }, dismissButton = { TextButton(onClick = { order = Module.entries }) { Text(tr("Standard")) } })
}
