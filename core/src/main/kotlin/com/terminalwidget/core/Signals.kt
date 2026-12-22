package com.terminalwidget.core

import kotlin.math.abs

/**
 * Rule-based hints from the person's own data (indicators, own target, cost basis, earnings date, weight).
 * These are mechanical checks, not recommendations: every output carries [DISCLAIMER].
 */
object Signals {
    val DISCLAIMER: String get() = tr("Regelbasierte Hinweise aus deinen Daten, keine Anlageberatung und keine Kauf- oder Verkaufsempfehlung.")

    enum class Tone { POSITIVE, NEGATIVE, NEUTRAL }

    data class Hint(val tone: Tone, val title: String, val detail: String)

    data class Input(
        val quote: Quote,
        /** distance to the own target in % (target / price - 1), null = none */
        val targetPct: Double? = null,
        /** gain/loss against the average cost in %, null = no position */
        val gainPct: Double? = null,
        /** share of the depot in %, null = no position */
        val weightPct: Double? = null,
        /** days to the next earnings date, null = unknown */
        val earningsDays: Int? = null,
        /** SMA50 / SMA200 - 1 in % (daily), null = unknown */
        val crossSpread: Double? = null,
    )

    private fun n1(v: Double) = Fmt.number(v, 1)

    fun hints(i: Input): List<Hint> {
        val q = i.quote
        val out = ArrayList<Hint>()
        q.rsi?.let { r ->
            when {
                r < 30 -> out += Hint(Tone.POSITIVE, tr("Überverkauft"), tr("RSI {0} liegt unter 30: der Kurs ist zuletzt stark gefallen.", n1(r)))
                r > 70 -> out += Hint(Tone.NEGATIVE, tr("Überkauft"), tr("RSI {0} liegt über 70: der Kurs ist zuletzt stark gestiegen.", n1(r)))
            }
        }
        q.sma?.takeIf { it > 0 && q.price > 0 }?.let { sma ->
            val d = (q.price / sma - 1) * 100
            if (abs(d) >= 5) out += Hint(Tone.NEUTRAL, if (d > 0) tr("Weit über dem Schnitt") else tr("Weit unter dem Schnitt"),
                tr("Der Kurs liegt {0} % {1} dem gleitenden Durchschnitt (SMA 20, Stundenwerte).", n1(abs(d)), if (d > 0) tr("über") else tr("unter")))
        }
        i.crossSpread?.let { s ->
            if (abs(s) < 2) out += Hint(Tone.NEUTRAL, if (s >= 0) tr("SMA50 knapp über SMA200") else tr("SMA50 knapp unter SMA200"),
                tr("Die Durchschnitte liegen {0} % auseinander.", n1(abs(s))))
        }
        q.high52DistPct()?.let { d ->
            if (d >= -3) out += Hint(Tone.NEUTRAL, tr("Nahe 52-Wochen-Hoch"), tr("Nur {0} % unter dem Jahreshoch.", n1(abs(d))))
        }
        q.low52?.takeIf { it > 0 && q.price > 0 }?.let { lo ->
            val d = (q.price / lo - 1) * 100
            if (d <= 5) out += Hint(Tone.NEUTRAL, tr("Nahe 52-Wochen-Tief"), tr("Nur {0} % über dem Jahrestief.", n1(d)))
        }
        i.targetPct?.let { t ->
            when {
                t <= 0 -> out += Hint(Tone.NEGATIVE, tr("Eigenes Ziel erreicht"), tr("Dein Zielkurs wurde erreicht oder überschritten."))
                t <= 5 -> out += Hint(Tone.NEUTRAL, tr("Nahe am eigenen Ziel"), tr("Bis zu deinem Ziel fehlen {0} %.", n1(t)))
            }
        }
        i.gainPct?.let { g ->
            when {
                g >= 50 -> out += Hint(Tone.NEUTRAL, tr("Großer Buchgewinn"), tr("{0} % über dem Einstand.", n1(g)))
                g <= -20 -> out += Hint(Tone.NEGATIVE, tr("Großer Buchverlust"), tr("{0} % unter dem Einstand. Prüfe, ob deine Begründung für den Kauf noch gilt.", n1(abs(g))))
            }
        }
        i.weightPct?.let { w ->
            if (w >= 25) out += Hint(Tone.NEGATIVE, tr("Hoher Depotanteil"), tr("{0} % des Depots hängen an dieser Position (Klumpenrisiko).", n1(w)))
        }
        i.earningsDays?.let { d ->
            if (d in 0..7) out += Hint(Tone.NEUTRAL, tr("Zahlen in {0} {1}", d, if (d == 1) tr("Tag") else tr("Tagen")), tr("Quartalszahlen stehen an: Kurssprünge in beide Richtungen sind möglich."))
        }
        return out
    }
}
