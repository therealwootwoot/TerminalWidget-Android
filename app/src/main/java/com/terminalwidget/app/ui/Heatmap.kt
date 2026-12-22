package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote
import com.terminalwidget.core.Treemap
import kotlin.math.abs

/** Smaller shares than this get no tile of their own: it would be too small for a finger. */
private const val MIN_SHARE = 0.05

/**
 * Heatmap: the stronger today's move, the stronger the colour. What lies in the depot is as large as its share there,
 * everything else follows in equal tiles.
 */
@Composable
internal fun Heatmap(state: AppState, symbols: List<String>, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val sum = state.summary
    val shares = remember(sum, symbols) {
        val value = sum.positions.groupBy { it.position.ticker }.mapValues { (_, lots) -> lots.sumOf { it.marketValue ?: 0.0 } }
        symbols.mapNotNull { s -> value[s]?.takeIf { it > 0 && sum.marketValue > 0 }?.let { s to it / sum.marketValue } }.sortedByDescending { it.second }
    }
    val big = remember(shares) {
        var list = shares
        // dropping the smallest makes the rest larger, so look again each time
        while (list.isNotEmpty() && list.last().second < MIN_SHARE * list.sumOf { it.second }) list = list.dropLast(1)
        list
    }
    val names = big.map { it.first }.toSet()
    val rest = shares.filter { it.first !in names }
    val others = symbols.filter { s -> shares.none { it.first == s } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (big.isNotEmpty()) {
            Text(tr("Im Depot, Größe nach Anteil"), Modifier.padding(start = 4.dp, bottom = 2.dp), style = TwType.Caption, color = TwColors.Muted)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val w = maxWidth
                val h = (w * (0.28f + 0.09f * big.size)).coerceIn(120.dp, 380.dp)
                val cells = remember(big, w, h) { Treemap.layout(big, w.value.toDouble(), h.value.toDouble()) }
                Box(Modifier.fillMaxWidth().height(h)) {
                    cells.forEach { c ->
                        HeatTile(c.item, state.quotes[c.item], big.first { it.first == c.item }.second,
                            Modifier.offset(c.x.dp, c.y.dp).size(c.w.dp, c.h.dp).padding(1.5.dp), narrow = c.w < 84, low = c.h < 78) { onOpen(c.item) }
                    }
                }
            }
        }
        if (rest.isNotEmpty()) {
            Text(tr("Kleinere Anteile"), Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp), style = TwType.Caption, color = TwColors.Muted)
            Tiles(rest.map { it.first }, state, rest.toMap(), onOpen)
        }
        if (others.isNotEmpty()) {
            if (shares.isNotEmpty()) Text(tr("Nicht im Depot"), Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp), style = TwType.Caption, color = TwColors.Muted)
            Tiles(others, state, emptyMap(), onOpen)
        }
    }
}

@Composable
private fun Tiles(symbols: List<String>, state: AppState, shares: Map<String, Double>, onOpen: (String) -> Unit) {
    symbols.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { s -> HeatTile(s, state.quotes[s], shares[s], Modifier.weight(1f).height(78.dp), narrow = false, low = false) { onOpen(s) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HeatTile(symbol: String, q: Quote?, share: Double?, modifier: Modifier, narrow: Boolean, low: Boolean, onClick: () -> Unit) {
    val pct = q?.changePct
    val base = when { pct == null || pct == 0.0 -> TwColors.Muted; pct > 0 -> TwColors.Up; else -> TwColors.Down }
    val strength = ((abs(pct ?: 0.0) / 3.0).coerceIn(0.0, 1.0) * 0.38 + 0.12).toFloat()
    val words = listOfNotNull(q?.name ?: symbol, pct?.let { signedPct(it) }, share?.let { tr("{0} % im Depot", Fmt.number(it * 100, 0)) }).joinToString(", ")
    val inset = if (narrow || low) 6.dp else 10.dp
    Column(
        modifier.clip(RoundedCornerShape(if (cardCorner > 4.dp) 12.dp else cardCorner)).background(base.copy(alpha = strength).compositeOver(TwColors.Sheet))
            .semantics(mergeDescendants = true) { contentDescription = words }.pressable(onClick).padding(inset),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(symbol, style = if (narrow) TwType.Label else TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column {
            Text(pct?.let { signedPct(it, if (narrow) 1 else 2) } ?: "–", style = if (narrow) TwType.Caption else TwType.Num.copy(fontSize = 15.sp), color = TwColors.Text, maxLines = 1)
            if (!low) Text(if (share != null) tr("{0} %", Fmt.number(share * 100, 1)) else q?.let { Fmt.price(it.price) } ?: "", style = TwType.Caption, color = TwColors.Text, maxLines = 1)
        }
    }
}
