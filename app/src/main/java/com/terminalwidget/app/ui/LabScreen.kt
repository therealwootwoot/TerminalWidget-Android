package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AnalysisFeature
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.LabFeature
import com.terminalwidget.core.Crisis
import com.terminalwidget.core.DepotCheck
import com.terminalwidget.core.DepotReplay
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.FuturePlan
import com.terminalwidget.core.I18n
import com.terminalwidget.core.TimeTravel
import com.terminalwidget.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Pages of the lab. The names are used as targets ("lab:NAME") by the search. */
internal enum class LabPage(val title: String) {
    Check(tr("Depot-Check")), Crisis(tr("Krisentest")), Future(tr("Finanzplanung")), Travel(tr("Zeitreise")), Replay(tr("Rückspielung"))
}

@Composable
internal fun LabView(state: AppState, vm: AppViewModel, page: LabPage, onPage: (LabPage) -> Unit) {
    Column {
        val strip = rememberScrollState()
        LaunchedEffect(page, strip.maxValue) { strip.animateScrollTo(strip.maxValue * page.ordinal / (LabPage.entries.size - 1)) }
        Row(Modifier.horizontalScroll(strip).padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabPage.entries.forEach { p -> Chip(p.title, p == page) { onPage(p) } }
        }
        when (page) {
            LabPage.Check, LabPage.Future -> {
                val risk by vm.research.risk.collectAsState()
                LaunchedEffect(state.activeDepot, state.positions.size) { vm.research.loadRisk() }
                if (page == LabPage.Check) CheckView(state, risk, onReload = { vm.research.loadRisk(force = true) }) else FutureView(state, risk)
            }
            LabPage.Crisis -> {
                val data by vm.lab.crisis.collectAsState()
                LaunchedEffect(state.activeDepot, state.positions) { vm.lab.loadCrisis() }
                CrisisView(state, data, onReload = { vm.lab.loadCrisis(true) })
            }
            LabPage.Travel -> {
                val data by vm.lab.travel.collectAsState()
                TravelView(state, data, vm.lab::loadTravel)
            }
            LabPage.Replay -> {
                val data by vm.research.analysis.collectAsState()
                LaunchedEffect(state.transactions, state.positions, state.base) { vm.research.loadAnalysis() }
                ReplayView(state, data)
            }
        }
    }
}

@Composable
private fun LabColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) { content(); Spacer(Modifier.height(40.dp)) }

@Composable
private fun Loading() = LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = TwColors.Card)

@Composable
private fun Note(text: String, color: Color = TwColors.Faint) = Text(text, style = TwType.Caption, color = color)

/** Dot in the colour of the level and a sentence. The level is also spoken. */
@Composable
private fun Finding(level: String, text: String) {
    val color = when (level) { "OK" -> TwColors.Up; "WARN" -> TwColors.Warn; "BAD" -> TwColors.Down; else -> TwColors.Accent }
    val spoken = when (level) { "OK" -> tr("In Ordnung"); "WARN" -> tr("Achtung"); "BAD" -> tr("Schlecht"); else -> tr("Hinweis") }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = spoken }) {
        Box(Modifier.padding(top = 6.dp).size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(text, style = TwType.Body, color = TwColors.Text)
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) =
    OutlinedTextField(value, onChange, modifier, singleLine = true, label = { Text(label, maxLines = 1) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done))

/** What the depot is worth per symbol today, in the base currency. */
private fun weights(state: AppState): Map<String, Double> = state.summary.positions.filter { (it.marketValue ?: 0.0) > 0 }
    .groupBy { it.position.ticker }.mapValues { e -> e.value.sumOf { it.marketValue ?: 0.0 } }

// ---- Depot check ----
@Composable
internal fun CheckView(state: AppState, data: AnalysisFeature.RiskData, onReload: () -> Unit) = LabColumn {
    val c = remember(data, state.summary) { calc(state, data) }
    if (c.values.isEmpty()) { EmptyState(TwIcons.Chart, tr("Keine Positionen"), tr("Lege Positionen an, dann bewertet der Depot-Check Streuung, Risiko und Zustand.")); return@LabColumn }
    if (data.loading) Loading()
    if (data.loadedAt == 0L) { Skeleton(Modifier.fillMaxWidth().height(160.dp)); return@LabColumn }
    val r = remember(c) { DepotCheck.check(c.values.map { DepotCheck.Holding(it.first, it.second, it.third) }, c.stats, data.prices, state.base) } ?: return@LabColumn
    TwCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.grade, style = TwType.Title, color = TwColors.Text)
                Text(tr("Punkte von 100"), style = TwType.Caption, color = TwColors.Muted)
            }
            Text(r.score.toString(), style = TwType.Hero, color = if (r.score >= 70) TwColors.Up else if (r.score >= 50) TwColors.Warn else TwColors.Down)
        }
        DepotCheck.Area.entries.forEach { a ->
            val (p, max) = r.points(a)
            if (max <= 0) return@forEach
            Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
                Row(Modifier.fillMaxWidth()) {
                    Text(a.label, Modifier.weight(1f), style = TwType.Label, color = TwColors.Text)
                    Text(tr("{0} von {1}", Fmt.number(p, 0), Fmt.number(max, 0)), style = TwType.Label, color = TwColors.Muted)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(TwColors.Elevated, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth((p / max).toFloat().coerceIn(0.01f, 1f)).height(6.dp)
                        .background(if (p / max >= 0.75) TwColors.Up else if (p / max >= 0.4) TwColors.Warn else TwColors.Down, RoundedCornerShape(3.dp)))
                }
            }
        }
    }
    if (r.actions.isNotEmpty()) {
        SectionHeader(tr("Das bringt am meisten"), Modifier.padding(top = 4.dp))
        TwCard {
            r.actions.forEachIndexed { i, l ->
                if (i > 0) Hairline(Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(l.action, Modifier.weight(1f), style = TwType.Body, color = TwColors.Text)
                    Spacer(Modifier.width(10.dp))
                    Text(tr("bis +{0}", Fmt.number(l.max - l.points, 0)), style = TwType.Label, color = TwColors.Up)
                }
            }
        }
    }
    SectionHeader(tr("Alle Prüfungen"), Modifier.padding(top = 4.dp))
    TwCard {
        r.lines.forEachIndexed { i, l -> if (i > 0) Spacer(Modifier.height(10.dp)); Finding(l.level, l.text) }
    }
    SecondaryButton(tr("Neu laden"), onReload, Modifier.fillMaxWidth())
    Note(tr("Regeln und Grenzen wie im Widget am PC. Branchen und Länder kennt das Handy nicht, deshalb zählen die übrigen Punkte auf 100 hochgerechnet. Eine Checkliste, keine Anlageberatung."))
}

// ---- Crisis test ----
@Composable
internal fun CrisisView(state: AppState, data: LabFeature.CrisisData, onReload: () -> Unit) = LabColumn {
    val held = remember(state.summary) { weights(state) }
    if (held.isEmpty()) { EmptyState(TwIcons.Chart, tr("Keine Positionen"), tr("Lege Positionen an, dann siehst du hier, wie das Depot durch die großen Krisen gekommen wäre.")); return@LabColumn }
    if (data.loading) Loading()
    if (data.loadedAt == 0L) { Skeleton(Modifier.fillMaxWidth().height(160.dp)); return@LabColumn }
    var results by remember { mutableStateOf<List<Crisis.Result>?>(null) }
    LaunchedEffect(data, held) { results = withContext(Dispatchers.Default) { Crisis.replay(data.prices, held, data.index) } }
    val list = results ?: return@LabColumn
    val known = list.filter { it.ok }
    if (known.isEmpty()) { Note(tr("Keine Kurse geladen."), TwColors.Warn); SecondaryButton(tr("Neu laden"), onReload, Modifier.fillMaxWidth()); return@LabColumn }
    TwCard { Crisis.insights(list).forEachIndexed { i, (l, t) -> if (i > 0) Spacer(Modifier.height(10.dp)); Finding(l, t) } }
    SectionHeader(tr("Das heutige Depot in den Krisen"), Modifier.padding(top = 4.dp))
    var open by rememberSaveable { mutableStateOf("") }
    val deepest = known.minOf { minOf(it.depotPct, if (it.indexPct.isNaN()) 0.0 else it.indexPct) }.coerceAtMost(-1.0)
    known.forEach { r ->
        val shown = open == r.scenario.id
        TwCard(onClick = { open = if (shown) "" else r.scenario.id }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.scenario.name, style = TwType.BodyStrong, color = TwColors.Text)
                    Text("${I18n.date(r.scenario.from)} – ${I18n.date(r.scenario.to)}", style = TwType.Caption, color = TwColors.Muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(signedPct(r.depotPct, 1), style = TwType.Num, color = TwColors.forChange(r.depotPct))
                    Text(pSignedMoney(r.money, state.base), style = TwType.Caption, color = TwColors.Muted)
                }
            }
            Spacer(Modifier.height(10.dp))
            FallBar(tr("Depot"), r.depotPct, deepest, TwColors.forChange(r.depotPct))
            if (!r.indexPct.isNaN()) { Spacer(Modifier.height(6.dp)); FallBar("S&P 500", r.indexPct, deepest, TwColors.Muted) }
            if (shown) {
                Text(r.scenario.text, Modifier.padding(top = 12.dp), style = TwType.Caption, color = TwColors.Muted)
                Text(tr("Tiefster Stand: {0} %", Fmt.number(r.lowPct, 1)), Modifier.padding(top = 4.dp), style = TwType.Caption, color = TwColors.Muted)
                r.rows.forEach { row ->
                    Hairline(Modifier.padding(vertical = 6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(row.symbol, style = TwType.Num, color = TwColors.Text)
                            Text(when (row.kind) {
                                Crisis.Kind.REAL -> tr("echte Kurse")
                                Crisis.Kind.ESTIMATED -> tr("geschätzt mit Beta {0}", Fmt.number(row.beta, 2))
                                Crisis.Kind.MISSING -> tr("keine Kurse")
                            }, style = TwType.Caption, color = if (row.kind == Crisis.Kind.REAL) TwColors.Muted else TwColors.Warn)
                        }
                        if (row.kind != Crisis.Kind.MISSING) Column(horizontalAlignment = Alignment.End) {
                            Text(signedPct(row.pct, 1), style = TwType.Num, color = TwColors.forChange(row.pct))
                            Text(pSignedMoney(row.money, state.base), style = TwType.Caption, color = TwColors.Muted)
                        }
                    }
                }
            } else Text(tr("{0} % echte Kurse, {1} % geschätzt", Fmt.number(r.real, 0), Fmt.number(r.estimated, 0)) +
                if (r.missing > 0.5) tr(", {0} % ohne Kurse", Fmt.number(r.missing, 0)) else "", Modifier.padding(top = 8.dp), style = TwType.Caption, color = TwColors.Faint)
        }
    }
    SecondaryButton(tr("Neu laden"), onReload, Modifier.fillMaxWidth())
    Note(tr("Gerechnet vom Höchststand bis zum Tiefststand des S&P 500 mit den Gewichten von heute. Werte, die es damals noch nicht gab, fallen wie der Index mal ihrem Beta."))
}

@Composable
private fun FallBar(label: String, pct: Double, deepest: Double, color: Color) = Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(64.dp), style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
    Box(Modifier.weight(1f).height(6.dp)) { Box(Modifier.fillMaxWidth((pct / deepest).toFloat().coerceIn(0.01f, 1f)).height(6.dp).background(color, RoundedCornerShape(3.dp))) }
    Text(Fmt.number(pct, 0) + " %", Modifier.width(56.dp), style = TwType.Caption, color = TwColors.Muted, textAlign = TextAlign.End)
}

// ---- Savings plan in hindsight ----
@Composable
internal fun TravelView(state: AppState, data: LabFeature.TravelData, onLoad: (String, Int) -> Unit) = LabColumn {
    var symbol by rememberSaveable { mutableStateOf(data.symbol.ifEmpty { state.savingsPlans().firstOrNull() ?: state.positions.maxByOrNull { it.shares }?.ticker ?: "URTH" }) }
    var years by rememberSaveable { mutableIntStateOf(data.years) }
    var monthly by rememberSaveable { mutableStateOf("100") }
    var lump by rememberSaveable { mutableStateOf("0") }
    var fee by rememberSaveable { mutableStateOf("0") }
    val load = { onLoad(symbol, years) }
    LaunchedEffect(Unit) { if (data.symbol.isEmpty()) load() }
    TwCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(symbol, { symbol = it }, Modifier.weight(1f), singleLine = true, label = { Text("Symbol") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { load() }))
            PrimaryButton(tr("Laden"), load, enabled = symbol.isNotBlank())
        }
        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("URTH", "^GSPC", "^GDAXI").plus(state.positions.map { it.ticker }).distinct().take(12).forEach { s -> Chip(s, s == data.symbol) { symbol = s; load() } }
        }
        Spacer(Modifier.height(10.dp))
        Segmented(TRAVEL_YEARS.map { tr("{0} J", it) }, TRAVEL_YEARS.indexOf(years).coerceAtLeast(0), { years = TRAVEL_YEARS[it]; load() })
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(monthly, { monthly = it }, tr("Pro Monat"), Modifier.weight(1f))
            NumberField(lump, { lump = it }, tr("Einmalig"), Modifier.weight(1f))
            NumberField(fee, { fee = it }, tr("Gebühr %"), Modifier.weight(1f))
        }
    }
    if (data.loading) { Loading(); return@LabColumn }
    if (data.error.isNotEmpty()) { Note(data.error, TwColors.Warn); return@LabColumn }
    val h = data.history ?: return@LabColumn
    val m = Fmt.input(monthly.ifBlank { "0" }); val l = Fmt.input(lump.ifBlank { "0" }); val f = Fmt.input(fee.ifBlank { "0" })
    val problem = if (m == null || l == null || f == null) tr("Bitte Zahlen eingeben.") else TimeTravel.problem(h, m, l, f)
    if (problem != null) { Note(problem, TwColors.Warn); return@LabColumn }
    val r = remember(h, m, l, f) { TimeTravel.run(h, m!!, l!!, f!!) } ?: return@LabColumn
    val cur = h.currency
    TwCard {
        Text(tr("{0} seit {1}", data.symbol, I18n.date(r.from)), style = TwType.Caption, color = TwColors.Muted)
        Text(money(r.endValue, cur), style = TwType.Title, color = TwColors.Text)
        Text(tr("aus {0} eingezahlt", money(r.invested, cur)), style = TwType.Body, color = TwColors.Muted)
        Spacer(Modifier.height(14.dp))
        StatGrid(listOf(
            Triple(tr("Gewinn"), signedPct(r.gainPct, 1), TwColors.forChange(r.gainPct)),
            Triple(tr("Rendite p.a. (XIRR)"), if (r.xirr.isNaN()) "–" else signedPct(r.xirr, 1), if (r.xirr.isNaN()) TwColors.Text else TwColors.forChange(r.xirr)),
            Triple(tr("Alles am Anfang"), money(r.lumpEnd, cur), TwColors.Text),
            Triple(tr("Gebühren"), money(r.fees, cur), TwColors.Text),
            Triple(tr("Tiefster Stand"), if (r.worstDate.isEmpty()) "–" else signedPct(r.worstPct, 1), if (r.worstDate.isEmpty()) TwColors.Text else TwColors.Down),
            Triple(tr("Monate im Minus"), Fmt.number(r.underwater, 0) + " %", TwColors.Text),
        ))
        if (r.worstDate.isNotEmpty()) Text(tr("Am tiefsten stand der Sparplan am {0}.", I18n.date(r.worstDate)), Modifier.padding(top = 10.dp), style = TwType.Caption, color = TwColors.Muted)
    }
    if (r.points.size > 1) {
        LineChart(r.points.map { it.date }, listOf(
            DoubleArray(r.points.size) { r.points[it].lump } to TwColors.Violet,
            DoubleArray(r.points.size) { r.points[it].invested } to TwColors.Muted,
            DoubleArray(r.points.size) { r.points[it].value } to TwColors.Accent,
        ), description = tr("Verlauf: Sparplan {0}, eingezahlt {1}, alles am Anfang {2}", money(r.endValue, cur), money(r.invested, cur), money(r.lumpEnd, cur)))
        Legend(tr("Sparplan") to TwColors.Accent, tr("Eingezahlt") to TwColors.Muted, tr("Alles am Anfang") to TwColors.Violet)
    }
    Note(tr("Gekauft am ersten Handelstag jedes Monats zu echten Schlusskursen in der Währung des Werts. Ohne Dividenden und Steuern. Die Vergangenheit sagt nichts Sicheres über die Zukunft."))
}

private val TRAVEL_YEARS = listOf(1, 3, 5, 10, 20)
private fun AppState.savingsPlans() = plans.filter { it.active }.map { it.ticker }

/** Made-up amounts of a calculation, so they stay visible when the own amounts are hidden. */
private fun money(v: Double, currency: String) = Fmt.number(v, 0) + " " + currency

@Composable
private fun Legend(vararg items: Pair<String, Color>) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    items.forEach { (t, c) -> Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(c, CircleShape)); Spacer(Modifier.width(6.dp)); Text(t, style = TwType.Caption, color = TwColors.Muted)
    } }
}

// ---- Financial planning ----
@Composable
internal fun FutureView(state: AppState, data: AnalysisFeature.RiskData) = LabColumn {
    val c = remember(data, state.summary) { calc(state, data) }
    val worth = c.values.sumOf { it.second }
    val own = remember(c) { if (c.stats.ok) FuturePlan.blocks(c.stats.portR) else DoubleArray(0) }
    var past by rememberSaveable { mutableStateOf(true) }
    var start by rememberSaveable { mutableStateOf("") }
    var monthly by rememberSaveable { mutableStateOf("200") }
    var years by rememberSaveable { mutableStateOf("20") }
    var goal by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") }
    var out by rememberSaveable { mutableStateOf("") }
    var haircut by rememberSaveable { mutableStateOf("2") }
    var growth by rememberSaveable { mutableStateOf("6") }
    var swing by rememberSaveable { mutableStateOf("16") }
    var inflation by rememberSaveable { mutableStateOf("2") }
    TwCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(start, { start = it }, tr("Startbetrag"), Modifier.weight(1f))
            NumberField(monthly, { monthly = it }, tr("Pro Monat"), Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(years, { years = it }, tr("Jahre"), Modifier.weight(1f))
            NumberField(goal, { goal = it }, tr("Ziel (optional)"), Modifier.weight(1.4f))
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(out, { out = it }, tr("Entnahme"), Modifier.weight(1f))
            NumberField(from, { from = it }, tr("Ab Jahr"), Modifier.weight(1f))
        }
        Text((if (worth > 0) tr("Ohne Startbetrag zählt dein Depotwert.") + " " else "") + tr("Entnahme: Betrag im Monat ab diesem Jahr, dann wird nicht mehr gespart."),
            Modifier.padding(top = 6.dp), style = TwType.Caption, color = TwColors.Faint)
        Spacer(Modifier.height(12.dp))
        Segmented(listOf(tr("Depot-Kurse"), tr("Eigene Annahme")), if (past) 0 else 1, { past = it == 0 })
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (past) NumberField(haircut, { haircut = it }, tr("Abschlag % p.a."), Modifier.weight(1f))
            else {
                NumberField(growth, { growth = it }, tr("Rendite %"), Modifier.weight(1f))
                NumberField(swing, { swing = it }, tr("Schwankung %"), Modifier.weight(1f))
            }
            NumberField(inflation, { inflation = it }, tr("Inflation %"), Modifier.weight(1f))
        }
    }
    if (past && own.isEmpty()) {
        if (data.loading || data.loadedAt == 0L && c.values.isNotEmpty()) Loading()
        else Note(tr("Für dein Depot gibt es noch zu wenig Kurse. Rechne solange mit einer eigenen Annahme."), TwColors.Warn)
        return@LabColumn
    }
    fun n(s: String, empty: Double = 0.0) = if (s.isBlank()) empty else Fmt.input(s)
    val numbers = listOf(n(start, worth), n(monthly), n(years), n(goal), n(from), n(out), n(haircut), n(growth), n(swing), n(inflation))
    if (numbers.any { it == null }) { Note(tr("Bitte Zahlen eingeben."), TwColors.Warn); return@LabColumn }
    val v = numbers.map { it!! }
    if (v[6] !in -20.0..20.0 || v[7] !in -50.0..50.0 || v[8] !in 0.0..100.0 || v[9] !in -5.0..30.0) { Note(tr("Bitte Abschlag, Rendite, Schwankung und Inflation prüfen."), TwColors.Warn); return@LabColumn }
    val input = FuturePlan.Input(v[0], v[1], v[2].toInt(), v[4].toInt(), v[5], v[3])
    val pool = remember(own, past, v[6], v[7], v[8], v[9]) { FuturePlan.adjust(if (past) own else FuturePlan.assumed(v[7], v[8]), if (past) v[6] else 0.0, v[9]) }
    FuturePlan.problem(pool, input)?.let { Note(it, TwColors.Warn); return@LabColumn }
    var out2 by remember { mutableStateOf<Pair<FuturePlan.Result, Double?>?>(null) }
    LaunchedEffect(pool, input) {
        delay(250) // the person is still typing
        out2 = withContext(Dispatchers.Default) { FuturePlan.run(pool, input)?.let { it to FuturePlan.neededMonthly(pool, input) } }
    }
    val (r, needed) = out2 ?: run { Skeleton(Modifier.fillMaxWidth().height(200.dp)); return@LabColumn }
    // the depot's own value is part of the result, so hidden amounts stay hidden
    val own2 = start.isBlank()
    fun m(x: Double) = money(x, state.base).let { if (own2) Privacy.mask(it) else it }
    val end = r.years
    TwCard {
        Text(tr("Nach {0} Jahren, mittlerer Verlauf", end), style = TwType.Caption, color = TwColors.Muted)
        Text(m(r.p50[end]), style = TwType.Title, color = TwColors.Text)
        Spacer(Modifier.height(14.dp))
        StatGrid(buildList {
            add(Triple(tr("Schlechter Verlauf"), m(r.p10[end]), TwColors.Down))
            add(Triple(tr("Guter Verlauf"), m(r.p90[end]), TwColors.Up))
            add(Triple(tr("Eingezahlt"), m(r.paid[end]), TwColors.Text))
            r.goalChance?.let { add(Triple(tr("Ziel erreicht"), Fmt.number(it, 0) + " %", if (it >= 80) TwColors.Up else if (it >= 50) TwColors.Warn else TwColors.Down)) }
            if (input.withdrawFrom in 1..input.years && input.withdraw > 0) add(Triple(tr("Geld reicht"), Fmt.number(r.lasts, 0) + " %", if (r.lasts >= 90) TwColors.Up else if (r.lasts >= 70) TwColors.Warn else TwColors.Down))
        })
        if (input.goal > 0) Text(
            when { needed == null -> tr("Mit keiner sinnvollen Sparrate wird das Ziel in 8 von 10 Fällen erreicht."); needed <= 0 -> tr("Das Ziel wird auch ohne Sparrate in 8 von 10 Fällen erreicht.")
                else -> tr("Für 80 % Chance auf das Ziel: etwa {0} im Monat.", m(needed)) },
            Modifier.padding(top = 12.dp), style = TwType.Body, color = TwColors.Text)
    }
    val today = remember { java.time.LocalDate.now() }
    LineChart((0..end).map { today.plusYears(it.toLong()).toString() }, listOf(
        r.p90 to TwColors.Up, r.p10 to TwColors.Down, r.paid to TwColors.Muted, r.p50 to TwColors.Accent,
    ), money = own2, description = tr("Verlauf nach {0} Jahren: schlecht {1}, mittel {2}, gut {3}", end, m(r.p10[end]), m(r.p50[end]), m(r.p90[end])))
    Legend(tr("Mittel") to TwColors.Accent, tr("Gut (1 von 10)") to TwColors.Up, tr("Schlecht (1 von 10)") to TwColors.Down, tr("Eingezahlt") to TwColors.Muted)
    Note((if (past) tr("1000 Verläufe aus zufällig gezogenen Monaten der letzten {0} Jahre deines Depots, vorsichtshalber mit Abschlag.", data.years) else tr("1000 Verläufe mit deiner Annahme.")) + " " +
        tr("Beträge in heutiger Kaufkraft, ohne Steuern. Ein Blick auf das Mögliche, keine Vorhersage."))
}

// ---- Replay of the own depot ----
@Composable
internal fun ReplayView(state: AppState, data: AnalysisFeature.AnalysisData) = LabColumn {
    if (data.loading || data.loadedAt == 0L && data.fx == null && state.positions.isNotEmpty()) { Loading(); Skeleton(Modifier.fillMaxWidth().height(200.dp)); return@LabColumn }
    var loaded by remember { mutableStateOf<Pair<AnalysisFeature.AnalysisData, DepotReplay.Film?>?>(null) }
    LaunchedEffect(data, state.base) {
        val fx = data.fx
        loaded = data to if (fx == null) null else withContext(Dispatchers.Default) { DepotReplay.film(data.transactions, data.prices, fx, state.base) }
    }
    val ready = loaded?.takeIf { it.first === data } ?: return@LabColumn
    val film = ready.second?.takeIf { it.size > 1 }
    if (film == null) { EmptyState(TwIcons.Chart, tr("Noch nichts abzuspielen"), tr("Mit Buchungen siehst du hier Tag für Tag, wie sich dein Depot entwickelt hat.")); return@LabColumn }
    var at by rememberSaveable(film.size) { mutableIntStateOf(film.size - 1) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing, film) {
        if (!playing) return@LaunchedEffect
        if (at >= film.size - 1) at = 0
        val step = maxOf(1, film.size / 300) // the whole history takes about 20 seconds
        while (at < film.size - 1) { delay(66); at = minOf(at + step, film.size - 1) }
        playing = false
    }
    val f = remember(film, at) { film.frame(at) }
    val base = state.base
    TwCard {
        Text(I18n.date(f.date), style = TwType.Caption, color = TwColors.Muted)
        Text(pMoney(f.value, base), style = TwType.Title, color = TwColors.Text)
        Spacer(Modifier.height(12.dp))
        StatGrid(listOf(
            Triple(tr("Gewinn bis dahin"), pSignedMoney(f.gain, base), TwColors.forChange(f.gain)),
            Triple(tr("Rendite (zeitgewichtet)"), signedPct(f.total, 1), TwColors.forChange(f.total)),
            Triple(tr("Eingesetzt"), pMoney(f.invested, base), TwColors.Text),
            Triple(tr("Änderung am Tag"), f.change?.let { signedPct(it) } ?: "–", f.change?.let { TwColors.forChange(it) } ?: TwColors.Text),
        ))
    }
    LineChart(film.series.dates, listOf(film.series.invested to TwColors.Muted, film.series.value to TwColors.Accent), money = true, mark = at,
        description = tr("Depotwert von {0} bis {1}", I18n.date(film.series.dates.first()), I18n.date(film.series.dates.last())))
    val slider = tr("Tag wählen"); val day = I18n.date(f.date)
    Slider(at.toFloat(), { playing = false; at = it.toInt().coerceIn(0, film.size - 1) }, Modifier.semantics { contentDescription = slider; stateDescription = day }, valueRange = 0f..(film.size - 1).toFloat())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(tr("Davor"), { playing = false; film.events.lastOrNull { it < at }?.let { at = it } }, Modifier.weight(1f))
        PrimaryButton(if (playing) tr("Pause") else tr("Abspielen"), { playing = !playing }, Modifier.weight(1.4f))
        SecondaryButton(tr("Danach"), { playing = false; film.events.firstOrNull { it > at }?.let { at = it } }, Modifier.weight(1f))
    }
    if (f.booked.isNotEmpty()) {
        SectionHeader(tr("An diesem Tag gebucht"), Modifier.padding(top = 4.dp))
        TwCard { f.booked.forEachIndexed { i, t ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("${tr(t.type)} ${t.ticker}", Modifier.weight(1f), style = TwType.Body, color = TwColors.Text)
                Text(if (t.shares > 0) pMoney(t.price, t.currency).let { p -> "${Privacy.mask(Fmt.editable(t.shares, 4, 0))} × $p" } else pMoney(t.price, t.currency), style = TwType.Num, color = TwColors.Muted)
            }
        } }
    }
    if (f.holdings.isNotEmpty()) {
        SectionHeader(tr("Das lag im Depot"), Modifier.padding(top = 4.dp))
        TwCard { f.holdings.forEachIndexed { i, h ->
            if (i > 0) Hairline(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h.symbol, style = TwType.Num, color = TwColors.Text)
                    Text(tr("{0} Stück", Privacy.mask(Fmt.editable(h.shares, 4, 0))), style = TwType.Caption, color = TwColors.Muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(pMoney(h.value, base), style = TwType.Num, color = TwColors.Text)
                    if (f.value > 0) Text(Fmt.number(h.value / f.value * 100, 0) + " %", style = TwType.Caption, color = TwColors.Muted)
                }
            }
        } }
    }
    if (data.synthetic) Note(tr("Nicht alle Stücke sind durch Buchungen belegt. Diese zählen so, als wären sie seit einem Jahr gehalten."), TwColors.Warn)
    Note(tr("Gerechnet aus deinen Buchungen und den Schlusskursen. Es wird nichts gekauft oder verkauft."))
}
