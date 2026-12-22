package com.terminalwidget.core

/** Measured values of this phone: starts of the app and work in the background. Shown on the diagnostics page only. */
object Perf {
    const val KEEP = 20

    /** Background work of one day: how often and how long. */
    data class Day(val date: String, val runs: Int, val millis: Long)

    fun median(values: List<Int>): Int? = values.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    fun addStart(list: String, millis: Int): String = (starts(list) + millis).takeLast(KEEP).joinToString(",")
    fun starts(list: String): List<Int> = list.split(',').mapNotNull { it.toIntOrNull() }

    fun decode(text: String): List<Day> = text.split(';').mapNotNull { row ->
        val p = row.split(',')
        if (p.size == 3) Day(p[0], p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toLongOrNull() ?: return@mapNotNull null) else null
    }

    /** Keeps the last seven days with work. */
    fun addRun(text: String, date: String, millis: Long): String {
        val days = decode(text)
        val today = days.firstOrNull { it.date == date } ?: Day(date, 0, 0)
        return (days.filter { it.date != date } + today.copy(runs = today.runs + 1, millis = today.millis + millis)).sortedBy { it.date }.takeLast(7)
            .joinToString(";") { "${it.date},${it.runs},${it.millis}" }
    }

    fun rows(starts: List<Int>, memoryMb: Int, days: List<Day>): List<HealthRow> = buildList {
        median(starts)?.let { add(HealthRow(tr("Start der App"), if (it <= 2000) Health.OK else Health.INFO, tr("Meist {0} s bis zum ersten Bild (Mitte aus {1} Starts)", Fmt.number(it / 1000.0, 1), starts.size))) }
        add(HealthRow(tr("Speicher"), if (memoryMb <= 400) Health.OK else Health.INFO, tr("{0} MB gerade belegt", memoryMb)))
        if (days.isNotEmpty()) {
            val runs = days.sumOf { it.runs } / days.size.toDouble(); val sec = days.sumOf { it.millis } / 1000.0 / days.size
            add(HealthRow(tr("Arbeit im Hintergrund"), if (sec <= 600) Health.OK else Health.INFO,
                tr("Im Schnitt {0}-mal und {1} s am Tag. Das ist der Teil am Akkuverbrauch, den die App selbst beeinflusst.", Fmt.number(runs, 0), Fmt.number(sec, 0))))
        }
    }
}
