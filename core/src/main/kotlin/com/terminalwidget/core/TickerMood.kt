package com.terminalwidget.core

/** Tickers have two extra reactions. The portfolio keeps the five original moods. */
enum class TickerMood(val pose: PulsMood) {
    SOAR(PulsMood.DANCE), DANCE(PulsMood.DANCE), HAPPY(PulsMood.HAPPY), DOZE(PulsMood.DOZE),
    NERVOUS(PulsMood.NERVOUS), SHIVER(PulsMood.SHIVER), SHOCK(PulsMood.SHIVER);

    val extreme get() = this == SOAR || this == SHOCK
    val label get() = when (this) {
        SOAR -> tr("Puls ist außer sich vor Freude")
        SHOCK -> tr("Puls ist erschrocken")
        else -> pose.label
    }

    companion object {
        fun of(pct: Double?): TickerMood? = when {
            pct == null || !pct.isFinite() -> null
            pct >= 5 -> SOAR
            pct <= -5 -> SHOCK
            else -> valueOf(PulsMood.of(pct).name)
        }
    }
}

/** A range's previous close may be years old. Weekly bars cannot supply a daily change. */
fun chartDayPct(quote: Quote?, series: ChartSeries?, timeframe: Timeframe): Double? {
    quote?.changePct?.takeIf { it.isFinite() }?.let { return it }
    if (series == null || timeframe.interval == "1wk") return null
    val prev = Yahoo.sessionPrevClose(series)?.takeIf { it > 0 } ?: return null
    return ((series.price - prev) / prev * 100).takeIf { it.isFinite() }
}

enum class PulsFigure(val label: String) {
    COMET(tr("Komet")), ROBOT(tr("Roboter")), ROCKET(tr("Rakete"));

    companion object {
        fun restore(saved: String?) = if (saved == "LINE") ROCKET else entries.find { it.name == saved } ?: COMET
    }

    fun saying(pct: Double?, play: Playfulness, tone: BadDayTone): String? {
        if (pct == null) return null
        val mood = TickerMood.of(pct) ?: return null
        if (pct < 0 && tone == BadDayTone.NUMBERS) return null
        val down = mood.pose == PulsMood.SHIVER || mood.pose == PulsMood.NERVOUS
        if (play == Playfulness.SUBTLE) return when (mood) {
            TickerMood.SOAR -> tr("Ein kräftiger Sprung.")
            TickerMood.DANCE -> tr("Heute deutlich im Plus.")
            TickerMood.HAPPY -> tr("Ein leichtes Plus.")
            TickerMood.DOZE -> tr("Heute bewegt sich wenig.")
            else -> if (tone == BadDayTone.HUMOR) tr("Heute geht’s treppab.") else tr("Einmal durchatmen.")
        }
        if (down && tone == BadDayTone.CHEER) return when (this) {
            COMET -> tr("Auch Kometen ziehen mal einen Bogen. Durchatmen.")
            ROBOT -> tr("Pausenmodus bereit. Nimm dir einen Moment.")
            ROCKET -> tr("Holpriger Flug. Wir atmen zusammen durch.")
        }
        val wild = play == Playfulness.CRAZY
        return when (this) {
            COMET -> when (mood) {
                TickerMood.SOAR -> if (wild) tr("Huch! Mein Schweif kommt kaum hinterher!") else tr("Was für ein Höhenflug!")
                TickerMood.DANCE -> tr("Siehst du meinen goldenen Schweif?")
                TickerMood.HAPPY -> tr("Ein kleiner Funke nach oben.")
                TickerMood.DOZE -> tr("Ich döse noch eine Umlaufbahn.")
                TickerMood.NERVOUS -> tr("Kleine Delle in der Flugbahn.")
                TickerMood.SHIVER -> tr("Mein Schweif macht Zickzack.")
                TickerMood.SHOCK -> tr("Wer hat die Schwerkraft aufgedreht?")
            }
            ROBOT -> when (mood) {
                TickerMood.SOAR -> if (wild) tr("Freudenspeicher voll. Starte Freudentanz!") else tr("Freude bei 100 Prozent.")
                TickerMood.DANCE -> tr("Tanzprogramm gestartet.")
                TickerMood.HAPPY -> tr("Lächeln aktiviert.")
                TickerMood.DOZE -> tr("Energiesparmodus aktiv.")
                TickerMood.NERVOUS -> tr("Ein kleines Minus im System.")
                TickerMood.SHIVER -> tr("Meine Schrauben klappern.")
                TickerMood.SHOCK -> tr("Schwerkrafttest bestanden. Leider.")
            }
            ROCKET -> when (mood) {
                TickerMood.SOAR -> if (wild) tr("Hallo Mond! Wo war die Ausfahrt?") else tr("Die Wolken liegen unter uns!")
                TickerMood.DANCE -> tr("Wir haben abgehoben!")
                TickerMood.HAPPY -> tr("Die Nase zeigt nach oben.")
                TickerMood.DOZE -> tr("Triebwerke im Leerlauf.")
                TickerMood.NERVOUS -> tr("Leichte Turbulenzen.")
                TickerMood.SHIVER -> tr("Wo ist mein Sicherheitsgurt?")
                TickerMood.SHOCK -> tr("Das war die Expressroute zur Erde!")
            }
        }
    }
}
