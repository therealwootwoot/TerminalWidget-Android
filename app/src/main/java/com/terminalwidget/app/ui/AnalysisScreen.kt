package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.AnalysisFeature
import com.terminalwidget.core.Analysis
import com.terminalwidget.core.Fmt
import kotlin.math.abs

private val RANGES = listOf("1M", "3M", "YTD", tr("1J"), tr("3J"), "MAX")
private val BENCHMARKS = listOf("" to tr("Kein Vergleich"), "URTH" to "MSCI World", "^GSPC" to "S&P 500", "^GDAXI" to "DAX")

/** Portfolio analysis (desktop: P): performance, return, drawdown, allocation, months, dividends. */
@Composable
fun AnalysisView(state: AppState, data: AnalysisFeature.AnalysisData, onLoad: (String, Boolean) -> Unit, modifier: Modifier = Modifier) {
    var range by rememberSaveable { mutableStateOf(tr("1J")) }
    LaunchedEffect(state.transactions, state.positions, state.base) { onLoad(data.benchSymbol, false) }
    val base = state.base
    val fx = data.fx
    val vs = remember(data, base) {
        if (fx == null) null else Analysis.valueSeries(data.transactions, data.prices, base, fx, data.bench)
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(Display.style.gap)) {
        Segmented(RANGES, RANGES.indexOf(range), { range = RANGES[it] })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BENCHMARKS.forEach { (sym, label) -> Chip(label, sym == data.benchSymbol, color = BENCH) { onLoad(sym, false) } }
            Chip(tr("Neu laden"), false) { onLoad(data.benchSymbol, true) }
        }
        if (data.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = TwColors.Card)
        if (data.synthetic) {
            Text(tr("Nicht alle Stücke sind durch Buchungen belegt. Diese zählen so, als wären sie seit einem Jahr gehalten (Kurs von damals). Vollständige Buchungen ergeben echte Renditen."),
                style = TwType.Caption, color = TwColors.Warn)
        }
        if (vs == null || vs.dates.size < 2) {
            if (data.loading) {
                Skeleton(Modifier.fillMaxWidth().height(140.dp)); Skeleton(Modifier.fillMaxWidth().height(200.dp))
            } else EmptyState(TwIcons.Chart, tr("Noch nichts auszuwerten"), tr("Lege Positionen an oder importiere Buchungen, dann siehst du hier Rendite, Rückgang, Aufteilung und Dividenden."))
            return@Column
        }
        val start = Analysis.rangeStart(vs.dates, range)
        val end = vs.dates.size - 1
        val twr = remember(vs, start) { Analysis.twrIndex(vs.value, vs.invested, vs.dividends, start) }
        val bench = remember(vs, start) { vs.bench?.let { Analysis.twrIndex(it, null, null, start) } }
        val dd = remember(vs, start) { Analysis.drawdown(vs.dates, vs.value, vs.invested, vs.dividends, start) }
        // XIRR is annualised: over a few weeks it blows small moves up to absurd values
        val spanDays = runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(vs.dates[start]), java.time.LocalDate.parse(vs.dates.last())) }.getOrDefault(0L)
        val xirr = remember(vs, start, fx, base, data.transactions) { if (spanDays < 90) Double.NaN else Analysis.xirrOf(vs, data.transactions, fx!!, base, start) }
        val gain = (vs.value[end] - vs.value[start]) - (vs.invested[end] - vs.invested[start]) + (vs.dividends[end] - vs.dividends[start])
        val twrPct = twr[end] - 100
        val benchPct = bench?.get(end)?.minus(100)

        TwCard {
            Text(tr("Gewinn im Zeitraum"), style = TwType.Caption, color = TwColors.Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pSignedMoney(gain, base), style = TwType.Title, color = TwColors.forChange(gain), modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(10.dp))
                ChangePill(twrPct)
            }
            Spacer(Modifier.height(16.dp))
            Tiles(
            listOf(
                Triple(tr("Depotwert"), pMoney(vs.value[end], base), null),
                Triple(tr("Investiert (netto)"), pMoney(vs.invested[end], base), null),
                Triple(tr("Gewinn im Zeitraum"), pSignedMoney(gain, base), gain),
                Triple(tr("Rendite (zeitgewichtet)"), Fmt.pct(twrPct), twrPct),
                Triple(tr("Rendite p.a. (XIRR)"), if (xirr.isNaN()) "–" else Fmt.pct(xirr * 100), if (xirr.isNaN()) null else xirr),
                Triple(tr("Max. Rückgang"), dd?.let { Fmt.pct(it.max) } ?: "–", dd?.max),
                Triple(tr("Abstand zum Hoch"), dd?.let { Fmt.pct(it.current) } ?: "–", dd?.current),
                Triple(if (benchPct != null) tr("Vergleich") else tr("Dividenden"), if (benchPct != null) Fmt.pct(benchPct) else pMoney(vs.dividends[end] - vs.dividends[start], base), benchPct),
            ).filter { it.first != tr("Gewinn im Zeitraum") },
        )
        }

        Section(tr("Wertentwicklung (Index 100)"))
        LineChart(
            dates = vs.dates.subList(start, end + 1),
            series = listOfNotNull(
                twr.copyOfRange(start, end + 1) to (if (twrPct >= 0) TwColors.Up else TwColors.Down),
                bench?.copyOfRange(start, end + 1)?.let { it to BENCH },
            ),
        )
        Section(tr("Depotwert und Einsatz"))
        LineChart(
            dates = vs.dates.subList(start, end + 1),
            series = listOf(
                vs.value.copyOfRange(start, end + 1) to TwColors.Accent,
                vs.invested.copyOfRange(start, end + 1) to TwColors.Muted,
            ),
            money = true,
        )

        // allocation
        val sum = state.summary
        // the cash account is its own slice (desktop v5.0)
        val cashBase = state.cashInBase?.takeIf { it > 0 }
        val cashCur = state.cashInfo?.currency ?: base
        val byPos = Analysis.allocation(sum.positions.map { it.position.ticker to (it.marketValue ?: 0.0) } + listOfNotNull(cashBase?.let { "Cash" to it }))
        val byCur = Analysis.allocation(sum.positions.map { (it.quote?.currency ?: it.position.currency) to (it.marketValue ?: 0.0) } + listOfNotNull(cashBase?.let { cashCur to it }))
        if (byPos.isNotEmpty()) {
            Section(tr("Aufteilung nach Position"))
            TwCard {
                StackBar(byPos.map { (if (it.key == "Cash") TwColors.Faint else TwColors.forKey(it.key)) to it.pct }, height = 10.dp)
                Spacer(Modifier.height(14.dp))
                Bars(byPos.take(12).map { it.key to it.pct })
                val top = byPos.first()
                if (top.pct >= 25 && top.key != "Cash") Text(tr("Klumpenrisiko: {0} macht {1} % des Depots aus.", top.key, Fmt.number(top.pct, 1)),
                    style = TwType.Caption, color = TwColors.Warn, modifier = Modifier.padding(top = 10.dp))
            }
            Section(tr("Aufteilung nach Währung"))
            TwCard { Bars(byCur.map { it.key to it.pct }) }
        }

        // months
        val months = remember(vs) { Analysis.monthlyReturns(vs.dates, vs.value, vs.invested, vs.dividends) }
        if (months.isNotEmpty()) {
            Section(tr("Monatsrenditen"))
            TwCard(padding = 12.dp) { MonthGrid(months) }
        }

        // dividends
        val divYears = remember(data, base) { if (fx == null) emptyList() else Analysis.dividendsByYear(data.transactions, fx, base) }
        val proj = remember(state.positions, data.prices, state.fx, base) { Analysis.dividendProjection(state.positions, data.prices, state.fx, base) }
        if (divYears.isNotEmpty() || proj.isNotEmpty()) {
            Section(tr("Dividenden"))
            TwCard {
            divYears.forEach { y ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(y.year.toString(), color = TwColors.Muted, fontSize = 12.sp, modifier = Modifier.width(48.dp))
                    Text(tr("netto ") + pMoney(y.net, base), fontFamily = TwFonts.Num, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(tr("brutto ") + pMoney(y.gross, base), color = TwColors.Muted, fontFamily = TwFonts.Num, fontSize = 12.sp)
                }
            }
            if (proj.isNotEmpty()) {
                Text(tr("Erwartet in 12 Monaten (brutto, aus den Zahlungen des letzten Jahres): ") + pMoney(proj.sumOf { it.second }, base),
                    fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                proj.take(8).forEach { (t, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(t, fontFamily = TwFonts.Num, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(pMoney(v, base), fontFamily = TwFonts.Num, fontSize = 12.sp, color = TwColors.Muted)
                    }
                }
            }
            }
        }
        if (vs.missing.isNotEmpty()) Text(tr("Ohne Kurshistorie: ") + vs.missing.joinToString(", "), style = TwType.Caption, color = TwColors.Warn)
        if (vs.approx) Text(tr("Teilweise mit heutigen Wechselkursen gerechnet."), style = TwType.Caption, color = TwColors.Faint)
        Text(tr("Nur zur Information, keine Anlageberatung."), style = TwType.Caption, color = TwColors.Faint)
        Spacer(Modifier.height(40.dp))
    }
}

private val BENCH get() = TwColors.Pink

@Composable
private fun Section(t: String) = SectionHeader(t, Modifier.padding(top = 4.dp))

@Composable
private fun Tiles(items: List<Triple<String, String, Double?>>) =
    StatGrid(items.map { (k, v, sign) -> Triple(k, v, sign?.let { TwColors.forChange(it) } ?: TwColors.Text) })

@Composable
private fun Bars(items: List<Pair<String, Double>>) {
    val max = items.maxOfOrNull { it.second } ?: 1.0
    items.forEachIndexed { i, (k, pct) ->
        if (i > 0) Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (k == "Cash") TwColors.Faint else TwColors.forKey(k), androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(k, style = TwType.Label, color = TwColors.Text, modifier = Modifier.width(76.dp), maxLines = 1)
            Box(Modifier.weight(1f).height(6.dp).background(TwColors.Elevated, RoundedCornerShape(3.dp))) {
                Box(Modifier.fillMaxWidth((pct / max).toFloat().coerceIn(0.01f, 1f)).height(6.dp)
                    .background(if (k == "Cash") TwColors.Faint else TwColors.forKey(k), RoundedCornerShape(3.dp)))
            }
            Text(Fmt.number(pct, 1) + " %", style = TwType.Label, color = TwColors.Muted, textAlign = TextAlign.End, modifier = Modifier.width(60.dp))
        }
    }
}

/** Years x months, coloured like the desktop heatmap. */
@Composable
private fun MonthGrid(months: List<com.terminalwidget.core.MonthReturn>) {
    val byYear = months.groupBy { it.year }.toSortedMap(compareByDescending { it })
    val names = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
    Row {
        Spacer(Modifier.width(40.dp))
        names.forEach { Text(it, color = TwColors.Muted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    }
    byYear.forEach { (y, list) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(y.toString(), color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.width(40.dp))
            for (m in 1..12) {
                val r = list.firstOrNull { it.month == m }
                val c = r?.let { TwColors.forChange(it.pct).copy(alpha = (0.15 + minOf(abs(it.pct), 10.0) / 10 * 0.6).toFloat()) } ?: Color.Transparent
                Box(Modifier.weight(1f).height(24.dp).padding(1.5.dp).background(c, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                    Text(r?.let { Fmt.number(it.pct, if (abs(it.pct) >= 10) 0 else 1) } ?: "", fontSize = 9.sp, fontFamily = TwFonts.Num)
                }
            }
        }
    }
}

/** Simple multi-line chart with a value axis and start/end dates. [mark] draws a line at that date, [description] is spoken. */
@Composable
internal fun LineChart(dates: List<String>, series: List<Pair<DoubleArray, Color>>, money: Boolean = false, mark: Int? = null, description: String = "") {
    val tm = rememberTextMeasurer()
    val axis = androidx.compose.ui.text.TextStyle(color = TwColors.Muted, fontSize = 10.sp, fontFamily = TwFonts.Num, fontFeatureSettings = TwFonts.FEATURES)
    Canvas(Modifier.fillMaxWidth().height(200.dp).background(TwColors.Card, RoundedCornerShape(16.dp)).padding(top = 6.dp, bottom = 4.dp)
        .then(if (description.isEmpty()) Modifier else Modifier.semantics { contentDescription = description })) {
        val vals = series.flatMap { s -> s.first.filter { !it.isNaN() } }
        if (vals.isEmpty() || dates.size < 2) return@Canvas
        val lo = vals.min()
        val hi = vals.max()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val padR = 58.dp.toPx()
        val padT = 8.dp.toPx()
        val padB = 18.dp.toPx()
        val w = size.width - padR - 6
        val h = size.height - padT - padB
        fun x(i: Int) = 6 + w * i / (dates.size - 1)
        fun y(v: Double) = (padT + h * (1 - (v - lo) / span)).toFloat()
        for (k in 0..3) {
            val v = lo + span * k / 3
            drawLine(TwColors.GridSoft, Offset(6f, y(v)), Offset(6 + w, y(v)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 4f)))
            val t = tm.measure(if (money) Privacy.mask(Fmt.compact(v)) else Fmt.number(v, 0), axis)
            drawText(t, topLeft = Offset(6 + w + 6, y(v) - t.size.height / 2))
        }
        series.forEach { (arr, col) ->
            val p = Path()
            var open = false
            arr.forEachIndexed { i, v ->
                if (v.isNaN()) { open = false; return@forEachIndexed }
                if (!open) { p.moveTo(x(i), y(v)); open = true } else p.lineTo(x(i), y(v))
            }
            drawPath(p, col, style = Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        mark?.takeIf { it in dates.indices }?.let { i ->
            drawLine(TwColors.Text, Offset(x(i), padT), Offset(x(i), padT + h), 1.dp.toPx())
            series.last().first.getOrNull(i)?.takeIf { !it.isNaN() }?.let { drawCircle(series.last().second, 4.dp.toPx(), Offset(x(i), y(it))) }
        }
        val d0 = tm.measure(com.terminalwidget.core.I18n.date(dates.first(), short = true), axis)
        val d1 = tm.measure(com.terminalwidget.core.I18n.date(dates.last(), short = true), axis)
        drawText(d0, topLeft = Offset(6f, size.height - padB + 3))
        drawText(d1, topLeft = Offset(6 + w - d1.size.width, size.height - padB + 3))
    }
}
