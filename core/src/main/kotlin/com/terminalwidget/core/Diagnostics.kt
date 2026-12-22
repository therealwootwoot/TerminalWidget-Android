package com.terminalwidget.core

import java.time.Duration

enum class Health(val label: String) { OK("In Ordnung"), INFO("Hinweis"), PROBLEM("Prüfen") }
data class HealthRow(val area: String, val health: Health, val text: String)

/** OLD = still in the preferences of 1.6, UNSAVED = the last write failed, RECOVERED = rebuilt within the last week. */
enum class StorageHealth { OK, OLD, UNSAVED, RECOVERED }

/** Everything the diagnosis looks at. Ages in ms, null = never. It carries no symbols, amounts, names or raw errors. */
data class HealthInput(
    val quoteAge: Long?, val quotesMissing: Int, val quotesTotal: Int, val online: Boolean,
    val pausedSources: List<String>,
    val notifications: Boolean, val activeAlerts: Int, val refreshScheduled: Boolean,
    val cloudConnected: Boolean, val cloudAuto: Boolean, val cloudReview: Boolean, val cloudAge: Long?,
    val cloudPending: Int, val cloudRetries: Int,
    val backupOn: Boolean, val backupAge: Long?, val backupFailed: Boolean, val backupEncrypted: Boolean, val backupKeyReadable: Boolean,
    val keystore: Boolean, val plansWaiting: Int, val ibkrAuto: Boolean, val ibkrFailed: Boolean,
    val storage: StorageHealth = StorageHealth.OK, val copyAge: Long? = null,
)

object Diagnostics {
    private const val HOUR = 3_600_000L

    fun age(ms: Long?): String {
        if (ms == null) return "noch nie"
        val d = Duration.ofMillis(ms.coerceAtLeast(0))
        return when {
            d.toMinutes() < 1 -> "gerade eben"
            d.toHours() < 1 -> "vor ${d.toMinutes()} Min."
            d.toDays() < 1 -> "vor ${d.toHours()} Std."
            else -> "vor ${d.toDays()} Tag(en)"
        }
    }

    fun check(i: HealthInput): List<HealthRow> = buildList {
        fun row(area: String, health: Health, text: String) { add(HealthRow(area, health, text)) }
        row("Verbindung", if (i.online) Health.OK else Health.INFO,
            if (i.online) "Netzwerk verfügbar" else "Offline. Gespeicherte Daten und Änderungen bleiben auf dem Handy nutzbar.")
        row("Kurse", if (i.online && (i.quoteAge ?: Long.MAX_VALUE) > 6 * HOUR) Health.PROBLEM else if (i.quotesMissing > 0) Health.INFO else Health.OK,
            "Letzter Abruf ${age(i.quoteAge)}" + if (i.quotesMissing > 0) " · ${i.quotesMissing} von ${i.quotesTotal} Werten ohne Kurs" else "")
        if (i.pausedSources.isNotEmpty()) row("Datenquellen", Health.INFO, "Abrufpause nach Limit: ${i.pausedSources.joinToString()}")
        row("Hintergrund", if (i.refreshScheduled) Health.OK else Health.PROBLEM,
            if (i.refreshScheduled) "Aktualisierung etwa alle 15 Min. geplant" else "Keine Aktualisierung geplant. App neu öffnen.")
        row("Alarme", if (!i.notifications && i.activeAlerts > 0) Health.PROBLEM else if (!i.notifications) Health.INFO else Health.OK,
            "${i.activeAlerts} aktiv" + if (i.notifications) "" else " · Benachrichtigungen sind blockiert")
        when {
            !i.cloudConnected -> row("Cloud-Sync", Health.INFO, "Nicht angemeldet")
            i.cloudReview -> row("Cloud-Sync", Health.PROBLEM, "Wartet auf deine Prüfung unter Sync")
            i.cloudRetries > 0 -> row("Cloud-Sync", Health.PROBLEM, "${i.cloudRetries} Fehlversuche · ${i.cloudPending} Bereiche warten")
            i.cloudAuto && (i.cloudAge ?: Long.MAX_VALUE) > 24 * HOUR -> row("Cloud-Sync", Health.PROBLEM, "Letzter Abgleich ${age(i.cloudAge)}")
            else -> row("Cloud-Sync", Health.OK, "Letzter Abgleich ${age(i.cloudAge)} · ${i.cloudPending} Bereiche warten · Automatik ${if (i.cloudAuto) "an" else "aus"}")
        }
        when {
            !i.backupOn -> row("Sicherung", Health.INFO, "Automatische Sicherung ist aus")
            i.backupEncrypted && !i.backupKeyReadable -> row("Sicherung", Health.PROBLEM, "Angehalten: Backup-Passwort neu setzen")
            i.backupFailed -> row("Sicherung", Health.PROBLEM, "Letzter Versuch fehlgeschlagen · letzte Sicherung ${age(i.backupAge)}")
            (i.backupAge ?: Long.MAX_VALUE) > 72 * HOUR -> row("Sicherung", Health.PROBLEM, "Letzte Sicherung ${age(i.backupAge)}")
            else -> row("Sicherung", Health.OK, "Letzte Sicherung ${age(i.backupAge)} · ${if (i.backupEncrypted) "verschlüsselt" else "unverschlüsselt"}")
        }
        row("Schlüsselspeicher", if (i.keystore) Health.OK else Health.PROBLEM,
            if (i.keystore) "Android Keystore arbeitet" else "Android Keystore nicht verfügbar. Anmeldung und Passwörter lassen sich nicht sichern.")
        when (i.storage) {
            StorageHealth.OK -> row("Datenbank", Health.OK, "In Ordnung · Sicherheitskopie ${age(i.copyAge)}")
            StorageHealth.OLD -> row("Datenbank", Health.PROBLEM, "Umstellung noch nicht möglich, vermutlich ist der Speicher voll. Die bisherige Speicherung läuft weiter, der nächste App-Start versucht es erneut.")
            StorageHealth.UNSAVED -> row("Datenbank", Health.PROBLEM, "Letzte Änderungen sind noch nicht gespeichert. Speicherplatz freigeben und die App geöffnet lassen.")
            StorageHealth.RECOVERED -> row("Datenbank", Health.INFO, "Nach einem Schaden aus der Sicherheitskopie wiederhergestellt. Letzte Buchungen prüfen.")
        }
        if (i.plansWaiting > 0) row("Sparpläne", Health.INFO, "${i.plansWaiting} warten auf eine Buchung")
        if (i.ibkrAuto) row("IBKR", if (i.ibkrFailed) Health.PROBLEM else Health.OK, if (i.ibkrFailed) "Letzter Abruf fehlgeschlagen" else "Letzter Abruf in Ordnung")
    }

    /** Text for the clipboard. Only versions and the rows above. */
    fun report(version: String, android: Int, rows: List<HealthRow>): String =
        "TerminalWidget $version · Android API $android\n" + rows.joinToString("\n") { "[${it.health.label}] ${it.area}: ${it.text}" }
}
