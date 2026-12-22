package com.terminalwidget.core

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

/** How playful the app is: texts, animations and the mascot together. */
enum class Playfulness(val label: String) { SUBTLE(tr("Dezent")), CLEAR(tr("Deutlich")), CRAZY(tr("Verrückt")) }

/** What the app says on a day in the red. */
enum class BadDayTone(val label: String) { CHEER(tr("Aufmuntern")), HUMOR(tr("Humor")), NUMBERS(tr("Nur Zahlen")) }

/** The one line about what is going on. [symbol] is what a tap opens. */
data class DayLine(val text: String, val symbol: String? = null, val changePct: Double? = null) {
    companion object {
        /** From this change on (in percent) a symbol is worth a line. */
        const val BIG_MOVE = 3.0
        private const val SOON_DAYS = 7L

        /**
         * The biggest move of [quotes] if it is a big one, else the next date within a week, else a quiet day. Null without
         * prices. On a day that moves the whole depot ([dayPct]) nothing is quiet, so the biggest move is named in any case.
         */
        fun of(quotes: Collection<Quote>, dates: List<CalendarEntry>, dayPct: Double? = null): DayLine? {
            val mover = quotes.filter { q -> q.changePct?.isFinite() == true }.maxByOrNull { abs(it.changePct!!) }
            val lively = PulsMood.of(dayPct).let { it == PulsMood.DANCE || it == PulsMood.SHIVER }
            if (mover != null && (lively || abs(mover.changePct!!) >= BIG_MOVE)) return DayLine(tr("Größte Bewegung: {0}", mover.symbol), mover.symbol, mover.changePct)
            val next = dates.filter { it.days in 0..SOON_DAYS }.minWithOrNull(compareBy({ it.days }, { it.ticker }))
            if (next != null) return DayLine("${next.ticker}: ${tr(next.kind)} ${next.whenText}", next.ticker)
            return if (mover == null) null else DayLine(tr("Alles ruhig"))
        }
    }
}

/**
 * Short words for the day. They repeat in tone what the numbers already say and never tell anyone to buy, sell or hold.
 * The same day in the same mood keeps its words, so they do not jump with every price.
 */
object DayWords {
    /** [depot]: false while only a watchlist is there, then nothing is said about a depot. */
    fun of(pct: Double?, play: Playfulness, tone: BadDayTone, day: LocalDate, depot: Boolean = true): String? {
        if (pct == null || pct.isNaN()) return null
        val mood = PulsMood.of(pct)
        val bad = mood == PulsMood.NERVOUS || mood == PulsMood.SHIVER
        if (bad && tone == BadDayTone.NUMBERS) return null
        val weekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
        val list = (if (weekend) weekend(play) else if (bad) bad(mood, play, tone) else good(mood, play))
            .filter { depot || !it.contains("depot", true) && !it.contains("portfolio", true) }
        return list[Math.floorMod(day.toEpochDay(), list.size.toLong()).toInt()]
    }

    /** Every text there is, for the tests. */
    internal fun all(): List<String> = Playfulness.entries.flatMap { p ->
        weekend(p) + listOf(PulsMood.DANCE, PulsMood.HAPPY, PulsMood.DOZE).flatMap { good(it, p) } +
            listOf(PulsMood.NERVOUS, PulsMood.SHIVER).flatMap { bad(it, p, BadDayTone.CHEER) + bad(it, p, BadDayTone.HUMOR) }
    }

    private fun weekend(play: Playfulness) = when (play) {
        Playfulness.SUBTLE -> listOf(tr("Wochenende. Die meisten Börsen haben zu."), tr("Die Kurse ruhen bis Montag."))
        Playfulness.CLEAR -> listOf(tr("Wochenende! Auch Kurven brauchen mal Pause."), tr("Die Börse schläft aus. Mach es ihr nach."))
        Playfulness.CRAZY -> listOf(tr("Bulle und Bär sind heute zusammen im Freibad."), tr("Börse zu, Couch auf. Klarer Aufwärtstrend beim Popcorn."))
    }

    private fun good(mood: PulsMood, play: Playfulness) = when (mood) {
        PulsMood.DANCE -> when (play) {
            Playfulness.SUBTLE -> listOf(tr("Ein starker Tag."), tr("Heute geht es deutlich nach oben."), tr("Kräftiges Plus heute."))
            Playfulness.CLEAR -> listOf(tr("Dein Depot hat heute gute Laune."), tr("Läuft! Die Kurve nimmt die Treppe nach oben."), tr("Heute darf man kurz grinsen."))
            Playfulness.CRAZY -> listOf(tr("Dein Depot tanzt auf dem Tisch!"), tr("Houston, wir haben kein Problem."), tr("Die Kurve hat heute drei Espresso getrunken."))
        }
        PulsMood.HAPPY -> when (play) {
            Playfulness.SUBTLE -> listOf(tr("Ein leichtes Plus."), tr("Heute geht es etwas nach oben."), tr("Ein freundlicher Tag."))
            Playfulness.CLEAR -> listOf(tr("Kleines Plus, kleines Lächeln."), tr("Dein Depot pfeift leise vor sich hin."), tr("Schritt für Schritt nach oben."))
            Playfulness.CRAZY -> listOf(tr("Dein Depot wackelt schon mit den Hüften."), tr("Grün wie ein Gurkensalat."), tr("Das Plus ist klein, aber es hat Glitzer."))
        }
        else -> when (play) {
            Playfulness.SUBTLE -> listOf(tr("Ein ruhiger Tag."), tr("Heute bewegt sich wenig."), tr("Kaum Veränderung."))
            Playfulness.CLEAR -> listOf(tr("Dein Depot macht heute Yoga: kaum Bewegung."), tr("So ruhig, man hört die Zinsen wachsen."), tr("Dein Depot hält Mittagsschlaf."))
            Playfulness.CRAZY -> listOf(tr("Dein Depot spielt heute Faultier."), tr("Spannend wie ein Toast. Ein ungetoasteter."), tr("Die Kurve liegt flach und bestellt Pizza."))
        }
    }

    private fun bad(mood: PulsMood, play: Playfulness, tone: BadDayTone): List<String> {
        val hard = mood == PulsMood.SHIVER
        return if (tone == BadDayTone.HUMOR) when (play) {
            Playfulness.SUBTLE -> if (hard) listOf(tr("Heute eher Keller als Dachterrasse."), tr("Rot steht nicht jedem."))
                else listOf(tr("Ein kleiner Schluckauf."), tr("Die Kurve übt das Bücken."))
            Playfulness.CLEAR -> if (hard) listOf(tr("Dein Depot probiert heute Tiefseetauchen."), tr("Die Kurve hat die Rutsche gefunden."))
                else listOf(tr("Dein Depot ist über ein Steinchen gestolpert."), tr("Heute mit angezogener Handbremse."))
            Playfulness.CRAZY -> if (hard) listOf(tr("Dein Depot ruft aus dem Keller: Hier gibt es Marmelade!"), tr("Achterbahn, erste Reihe, Hände hoch!"))
                else listOf(tr("Die Kurve ist auf einer Banane ausgerutscht."), tr("Dein Depot hat heute Montag, egal welcher Tag ist."))
        } else when (play) {
            Playfulness.SUBTLE -> if (hard) listOf(tr("Kein leichter Tag. Auch solche gehören dazu."), tr("Heute deutlich im Minus. Durchatmen."))
                else listOf(tr("Ein kleines Minus, mehr nicht."), tr("Heute etwas schwächer."))
            Playfulness.CLEAR -> if (hard) listOf(tr("Autsch. Erst mal einen Tee."), tr("Heute zieht es. Puls hält dir die Hand."))
                else listOf(tr("Nur ein kleiner Schatten. Kopf hoch!"), tr("Ein bisschen Rot. Du machst das gut."))
            Playfulness.CRAZY -> if (hard) listOf(tr("Gruppenkuscheln mit Puls. Jetzt."), tr("Heute gibt es Schokolade. Ärztlich nicht verordnet."))
                else listOf(tr("Pflaster drauf, Einhorn drüber."), tr("Puls schickt dir ein High Five mit Glitzer."))
        }
    }
}
