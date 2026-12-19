package com.terminalwidget.core

import kotlin.math.abs

/**
 * Rule-based hints from the person's own data (indicators, own target, cost basis, earnings date, weight).
 * These are mechanical checks, not recommendations: every output carries [DISCLAIMER].
 */
object Signals {
    const val DISCLAIMER = "Regelbasierte Hinweise aus deinen Daten, keine Anlageberatung und keine Kauf- oder Verkaufsempfehlung."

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
                r < 30 -> out += Hint(Tone.POSITIVE, "Überverkauft", "RSI ${n1(r)} liegt unter 30: der Kurs ist zuletzt stark gefallen. Das kann ein Einstiegspunkt sein, kann aber auch weiter fallen.")
                r > 70 -> out += Hint(Tone.NEGATIVE, "Überkauft", "RSI ${n1(r)} liegt über 70: der Kurs ist zuletzt stark gestiegen. Teilgewinne oder Abwarten sind übliche Reaktionen.")
            }
        }
        q.sma?.takeIf { it > 0 && q.price > 0 }?.let { sma ->
            val d = (q.price / sma - 1) * 100
            if (abs(d) >= 5) out += Hint(if (d > 0) Tone.NEUTRAL else Tone.NEUTRAL, if (d > 0) "Weit über dem Schnitt" else "Weit unter dem Schnitt",
                "Der Kurs liegt ${n1(abs(d))} % ${if (d > 0) "über" else "unter"} dem gleitenden Durchschnitt (SMA 20, Stundenwerte).")
        }
        i.crossSpread?.let { s ->
            if (abs(s) < 2) out += Hint(Tone.NEUTRAL, if (s >= 0) "SMA50 knapp über SMA200" else "SMA50 knapp unter SMA200",
                "Die Durchschnitte liegen ${n1(abs(s))} % auseinander: ein Golden oder Death Cross ist nah.")
        }
        q.high52DistPct()?.let { d ->
            if (d >= -3) out += Hint(Tone.NEUTRAL, "Nahe 52-Wochen-Hoch", "Nur ${n1(abs(d))} % unter dem Jahreshoch.")
        }
        q.low52?.takeIf { it > 0 && q.price > 0 }?.let { lo ->
            val d = (q.price / lo - 1) * 100
            if (d <= 5) out += Hint(Tone.NEUTRAL, "Nahe 52-Wochen-Tief", "Nur ${n1(d)} % über dem Jahrestief.")
        }
        i.targetPct?.let { t ->
            when {
                t <= 0 -> out += Hint(Tone.NEGATIVE, "Eigenes Ziel erreicht", "Der Kurs liegt ${n1(abs(t))} % über deinem Ziel. Du wolltest hier prüfen.")
                t <= 5 -> out += Hint(Tone.NEUTRAL, "Nahe am eigenen Ziel", "Bis zu deinem Ziel fehlen ${n1(t)} %.")
            }
        }
        i.gainPct?.let { g ->
            when {
                g >= 50 -> out += Hint(Tone.NEUTRAL, "Großer Buchgewinn", "${n1(g)} % über dem Einstand. Ein Teilverkauf würde Gewinn sichern, löst aber Steuer aus.")
                g <= -20 -> out += Hint(Tone.NEGATIVE, "Großer Buchverlust", "${n1(abs(g))} % unter dem Einstand. Prüfe, ob deine Begründung für den Kauf noch gilt.")
            }
        }
        i.weightPct?.let { w ->
            if (w >= 25) out += Hint(Tone.NEGATIVE, "Hoher Depotanteil", "${n1(w)} % des Depots hängen an dieser Position (Klumpenrisiko).")
        }
        i.earningsDays?.let { d ->
            if (d in 0..7) out += Hint(Tone.NEUTRAL, "Zahlen in $d ${if (d == 1) "Tag" else "Tagen"}", "Quartalszahlen stehen an: Kurssprünge in beide Richtungen sind möglich.")
        }
        return out
    }
}
