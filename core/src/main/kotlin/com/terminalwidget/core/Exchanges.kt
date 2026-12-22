package com.terminalwidget.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Regular trading hours and holidays of the big exchanges, shown in Vienna time. Static rules, not a live feed:
 * half days (e.g. day after Thanksgiving, Christmas Eve in the US) and extraordinary closures are not covered.
 */
object Exchanges {
    enum class Cal { US, XETRA, WIEN, LONDON, EURONEXT, SIX }

    data class Exchange(val id: String, val name: String, val zone: ZoneId, val open: LocalTime, val close: LocalTime, val cal: Cal)

    val ALL = listOf(
        Exchange("wien", tr("Wien"), ZoneId.of("Europe/Vienna"), LocalTime.of(9, 0), LocalTime.of(17, 30), Cal.WIEN),
        Exchange("xetra", "Xetra Frankfurt", ZoneId.of("Europe/Berlin"), LocalTime.of(9, 0), LocalTime.of(17, 30), Cal.XETRA),
        Exchange("six", tr("SIX Zürich"), ZoneId.of("Europe/Zurich"), LocalTime.of(9, 0), LocalTime.of(17, 30), Cal.SIX),
        Exchange("euronext", "Euronext Paris/Amsterdam", ZoneId.of("Europe/Paris"), LocalTime.of(9, 0), LocalTime.of(17, 30), Cal.EURONEXT),
        Exchange("london", "London (LSE)", ZoneId.of("Europe/London"), LocalTime.of(8, 0), LocalTime.of(16, 30), Cal.LONDON),
        Exchange("nyse", "New York (NYSE/Nasdaq)", ZoneId.of("America/New_York"), LocalTime.of(9, 30), LocalTime.of(16, 0), Cal.US),
    )

    private val VIENNA = ZoneId.of("Europe/Vienna")

    /** Easter Sunday (Gauss, Gregorian). */
    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100
        val d = b / 4; val e = b % 4; val f = (b + 8) / 25; val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** A fixed holiday that falls on a weekend moves to Friday / Monday (US observed rule). */
    private fun observed(d: LocalDate): LocalDate = when (d.dayOfWeek) {
        DayOfWeek.SATURDAY -> d.minusDays(1)
        DayOfWeek.SUNDAY -> d.plusDays(1)
        else -> d
    }

    private fun nth(year: Int, month: Int, dow: DayOfWeek, n: Int) =
        LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, dow))

    private fun lastOf(year: Int, month: Int, dow: DayOfWeek) =
        LocalDate.of(year, month, 1).with(TemporalAdjusters.lastInMonth(dow))

    /** Closed weekdays of the exchange calendar in a year, with the holiday's name. */
    fun holidays(cal: Cal, year: Int): Map<LocalDate, String> {
        val easter = easter(year)
        val goodFriday = easter.minusDays(2)
        val easterMonday = easter.plusDays(1)
        val m = LinkedHashMap<LocalDate, String>()
        fun add(d: LocalDate, n: String) { m[d] = n }
        when (cal) {
            Cal.US -> {
                // NYSE: a New Year's Day on a Saturday is not observed on the Friday before
                LocalDate.of(year, 1, 1).takeIf { it.dayOfWeek != DayOfWeek.SATURDAY }?.let { add(observed(it), tr("Neujahr")) }
                add(nth(year, 1, DayOfWeek.MONDAY, 3), "Martin Luther King Day")
                add(nth(year, 2, DayOfWeek.MONDAY, 3), "Presidents' Day")
                add(goodFriday, tr("Karfreitag"))
                add(lastOf(year, 5, DayOfWeek.MONDAY), "Memorial Day")
                add(observed(LocalDate.of(year, 6, 19)), "Juneteenth")
                add(observed(LocalDate.of(year, 7, 4)), tr("Unabhängigkeitstag"))
                add(nth(year, 9, DayOfWeek.MONDAY, 1), "Labor Day")
                add(nth(year, 11, DayOfWeek.THURSDAY, 4), "Thanksgiving")
                add(observed(LocalDate.of(year, 12, 25)), tr("Weihnachten"))
            }
            Cal.XETRA, Cal.WIEN -> {
                add(LocalDate.of(year, 1, 1), tr("Neujahr")); add(goodFriday, tr("Karfreitag")); add(easterMonday, tr("Ostermontag"))
                add(LocalDate.of(year, 5, 1), tr("Tag der Arbeit"))
                add(LocalDate.of(year, 12, 24), tr("Heiligabend")); add(LocalDate.of(year, 12, 25), tr("Weihnachten"))
                add(LocalDate.of(year, 12, 26), tr("Stefanitag")); add(LocalDate.of(year, 12, 31), tr("Silvester"))
            }
            Cal.EURONEXT -> {
                add(LocalDate.of(year, 1, 1), tr("Neujahr")); add(goodFriday, tr("Karfreitag")); add(easterMonday, tr("Ostermontag"))
                add(LocalDate.of(year, 5, 1), tr("Tag der Arbeit"))
                add(LocalDate.of(year, 12, 25), tr("Weihnachten")); add(LocalDate.of(year, 12, 26), tr("Stefanitag"))
            }
            Cal.SIX -> {
                add(LocalDate.of(year, 1, 1), tr("Neujahr")); add(LocalDate.of(year, 1, 2), tr("Berchtoldstag"))
                add(goodFriday, tr("Karfreitag")); add(easterMonday, tr("Ostermontag"))
                add(LocalDate.of(year, 5, 1), tr("Tag der Arbeit")); add(easter.plusDays(39), tr("Auffahrt")); add(easter.plusDays(50), tr("Pfingstmontag"))
                add(LocalDate.of(year, 8, 1), tr("Bundesfeier"))
                add(LocalDate.of(year, 12, 24), tr("Heiligabend")); add(LocalDate.of(year, 12, 25), tr("Weihnachten"))
                add(LocalDate.of(year, 12, 26), tr("Stefanitag")); add(LocalDate.of(year, 12, 31), tr("Silvester"))
            }
            Cal.LONDON -> {
                add(observed(LocalDate.of(year, 1, 1)), tr("Neujahr")); add(goodFriday, tr("Karfreitag")); add(easterMonday, tr("Ostermontag"))
                add(nth(year, 5, DayOfWeek.MONDAY, 1), "Early May Bank Holiday")
                add(lastOf(year, 5, DayOfWeek.MONDAY), "Spring Bank Holiday")
                add(lastOf(year, 8, DayOfWeek.MONDAY), "Summer Bank Holiday")
                val xmas = LocalDate.of(year, 12, 25)
                val boxing = LocalDate.of(year, 12, 26)
                // Christmas / Boxing Day on a weekend: the next free weekdays
                val x = if (xmas.dayOfWeek == DayOfWeek.SATURDAY || xmas.dayOfWeek == DayOfWeek.SUNDAY) xmas.with(TemporalAdjusters.next(DayOfWeek.MONDAY)) else xmas
                val b0 = if (boxing.dayOfWeek == DayOfWeek.SATURDAY || boxing.dayOfWeek == DayOfWeek.SUNDAY) boxing.with(TemporalAdjusters.next(DayOfWeek.MONDAY)) else boxing
                val b = if (b0 == x) b0.plusDays(1) else b0
                add(x, tr("Weihnachten")); add(b, "Boxing Day")
            }
        }
        return m.filterKeys { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
    }

    data class Status(val exchange: Exchange, val open: Boolean, val note: String, val hours: String)

    /** Opening hours in Vienna time, "15:30–22:00". */
    fun hoursVienna(e: Exchange, day: LocalDate): String {
        val o = ZonedDateTime.of(day, e.open, e.zone).withZoneSameInstant(VIENNA).toLocalTime()
        val c = ZonedDateTime.of(day, e.close, e.zone).withZoneSameInstant(VIENNA).toLocalTime()
        return "$o–$c"
    }

    fun isTradingDay(e: Exchange, day: LocalDate): Boolean =
        day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY && day !in holidays(e.cal, day.year)

    private val DAY_NAMES = mapOf(DayOfWeek.MONDAY to tr("Mo"), DayOfWeek.TUESDAY to tr("Di"), DayOfWeek.WEDNESDAY to tr("Mi"), DayOfWeek.THURSDAY to tr("Do"),
        DayOfWeek.FRIDAY to tr("Fr"), DayOfWeek.SATURDAY to tr("Sa"), DayOfWeek.SUNDAY to tr("So"))

    fun status(e: Exchange, now: ZonedDateTime): Status {
        val local = now.withZoneSameInstant(e.zone)
        val day = local.toLocalDate()
        val hol = holidays(e.cal, day.year)[day]
        val trading = day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY && hol == null
        val t = local.toLocalTime()
        if (trading && !t.isBefore(e.open) && t.isBefore(e.close)) {
            val closeV = ZonedDateTime.of(day, e.close, e.zone).withZoneSameInstant(VIENNA).toLocalTime()
            return Status(e, true, tr("offen bis {0}", closeV), hoursVienna(e, day))
        }
        // next trading day (today if it opens later)
        var d = if (trading && t.isBefore(e.open)) day else day.plusDays(1)
        while (!isTradingDay(e, d)) d = d.plusDays(1)
        val opens = ZonedDateTime.of(d, e.open, e.zone).withZoneSameInstant(VIENNA)
        val when_ = when {
            opens.toLocalDate() == now.withZoneSameInstant(VIENNA).toLocalDate() -> tr("heute {0}", opens.toLocalTime())
            opens.toLocalDate() == now.withZoneSameInstant(VIENNA).toLocalDate().plusDays(1) -> tr("morgen {0}", opens.toLocalTime())
            else -> "${DAY_NAMES[opens.dayOfWeek]} ${opens.toLocalTime()}"
        }
        val why = hol?.let { tr("geschlossen ({0})", it) } ?: tr("geschlossen")
        return Status(e, false, tr("{0}, öffnet {1}", why, when_), hoursVienna(e, d))
    }

    fun statusAll(now: ZonedDateTime): List<Status> = ALL.map { status(it, now) }
}
