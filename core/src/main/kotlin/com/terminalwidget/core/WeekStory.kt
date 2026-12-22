package com.terminalwidget.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** The Sunday on which the preceding Monday–Friday becomes available, in device time. */
fun storySunday(today: LocalDate): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

fun storyAvailable(today: LocalDate, seen: String?, enabled: Boolean): Boolean =
    enabled && seen != storySunday(today).toString()

/** First and last observed regular price of one exchange day. No holdings or transaction data. */
data class DayRange(val day: Long, val first: Double, val last: Double)

fun storyRanges(series: ChartSeries): List<DayRange> = series.bars.asSequence()
    .filter { !it.ext && it.open.isFinite() && it.open > 0 && it.close.isFinite() && it.close > 0 }
    .groupBy { series.tp?.day(it.time) ?: Math.floorDiv(it.time + series.gmtOffset, 86400L) }
    .map { (day, bars) -> DayRange(day, bars.first().open, bars.last().close) }

data class WeekMove(val symbol: String, val pct: Double, val days: Int)
data class StoryPage(val title: String, val text: String)

class WeekStory(
    val sunday: LocalDate, holdings: List<String>, watchlist: List<String>, prices: Map<String, List<DayRange>>,
) {
    val monday: LocalDate = sunday.minusDays(6)
    val friday: LocalDate = sunday.minusDays(2)
    private fun moves(symbols: List<String>, prices: Map<String, List<DayRange>>): List<WeekMove> = symbols.distinct().mapNotNull { symbol ->
        val days = prices[symbol].orEmpty().filter {
            it.day in monday.toEpochDay()..friday.toEpochDay() && it.first.isFinite() && it.first > 0 && it.last.isFinite() && it.last > 0
        }.distinctBy { it.day }.sortedBy { it.day }
        if (days.size < 2) return@mapNotNull null
        val pct = (days.last().last - days.first().first) / days.first().first * 100
        if (pct.isFinite()) WeekMove(symbol, pct, days.size) else null
    }

    private val depot = moves(holdings, prices)
    private val list = moves(watchlist, prices)
    val leader = list.maxByOrNull { abs(it.pct) }
    private val summary = depot.ifEmpty { list }
    val up = summary.count { it.pct > 0 }
    val down = summary.count { it.pct < 0 }
    val partial = depot.size < holdings.distinct().size || list.size < watchlist.distinct().size ||
        (depot + list).any { it.days < 5 }
    val available = summary.isNotEmpty()

    fun pages(play: Playfulness, tone: BadDayTone): List<StoryPage> {
        val missing = tr("Für diese Woche liegen zu wenige Kurstage vor.")
        val counts = tr("Gestiegen {0} · Gefallen {1} · Unverändert {2}", up, down, summary.size - up - down)
        val factsOnly = play == Playfulness.SUBTLE || tone == BadDayTone.NUMBERS && (down > 0 || (leader?.pct ?: 0.0) < 0)
        val first = when {
            depot.isEmpty() -> missing
            factsOnly -> counts
            up > down -> tr("Die Aufsteiger hatten die Nase vorn.") + "\n" + counts
            down > up -> tr("Mehr Werte gaben nach, als zulegten.") + "\n" + counts
            else -> counts
        }
        val second = leader?.let {
            tr("Größte Bewegung bei {0} mit {1} über {2} Kurstage.", it.symbol, Fmt.pct(it.pct), it.days)
        } ?: missing
        val negative = down > up
        val ending = when {
            !available -> missing
            factsOnly -> if (depot.isEmpty()) counts else tr("Ausgewertete Werte im Depot {0} · Watchlist {1}", depot.size, list.size)
            negative && tone == BadDayTone.CHEER -> tr("Ein paar Kurven hatten es in sich. Zeit zum Durchatmen.")
            negative && play == Playfulness.CRAZY -> tr("Puls hat den Sicherheitsgurt noch an. Sogar auf dem Sofa.")
            negative -> tr("Puls legt nach den Turbulenzen die Füße hoch.")
            up == down -> tr("Gleichstand. Puls lässt die Woche ruhig ausklingen.")
            play == Playfulness.CRAZY -> tr("Mehr Aufwind als Gegenwind. Puls dreht eine Ehrenrunde!")
            else -> tr("Mehr Werte im Plus als im Minus. Puls geht gut gelaunt ins Ziel.")
        }
        return listOf(
            StoryPage(tr("Dein Depot"), first),
            StoryPage(tr("Deine Watchlist"), second),
            StoryPage(if (depot.isEmpty()) tr("Fazit zur Watchlist") else tr("Fazit zum Depot"), ending),
        )
    }
}
