package com.terminalwidget.core

import java.time.Duration

enum class Health(val label: String) { OK(tr("In Ordnung")), INFO(tr("Hinweis")), PROBLEM(tr("Prüfen")) }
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
        if (ms == null) return tr("noch nie")
        val d = Duration.ofMillis(ms.coerceAtLeast(0))
        return when {
            d.toMinutes() < 1 -> tr("gerade eben")
            d.toHours() < 1 -> tr("vor {0} Min.", d.toMinutes())
            d.toDays() < 1 -> tr("vor {0} Std.", d.toHours())
            else -> tr("vor {0} Tag(en)", d.toDays())
        }
    }

    fun check(i: HealthInput): List<HealthRow> = buildList {
        fun row(area: String, health: Health, text: String) { add(HealthRow(area, health, text)) }
        row(tr("Verbindung"), if (i.online) Health.OK else Health.INFO,
            if (i.online) tr("Netzwerk verfügbar") else tr("Offline. Gespeicherte Daten und Änderungen bleiben auf dem Handy nutzbar."))
        row(tr("Kurse"), if (i.online && (i.quoteAge ?: Long.MAX_VALUE) > 6 * HOUR) Health.PROBLEM else if (i.quotesMissing > 0) Health.INFO else Health.OK,
            tr("Letzter Abruf {0}", age(i.quoteAge)) + if (i.quotesMissing > 0) tr(" · {0} von {1} Werten ohne Kurs", i.quotesMissing, i.quotesTotal) else "")
        if (i.pausedSources.isNotEmpty()) row(tr("Datenquellen"), Health.INFO, tr("Abrufpause nach Limit: {0}", i.pausedSources.joinToString()))
        row(tr("Hintergrund"), if (i.refreshScheduled) Health.OK else Health.PROBLEM,
            if (i.refreshScheduled) tr("Aktualisierung etwa alle 15 Min. geplant") else tr("Keine Aktualisierung geplant. App neu öffnen."))
        row(tr("Alarme"), if (!i.notifications && i.activeAlerts > 0) Health.PROBLEM else if (!i.notifications) Health.INFO else Health.OK,
            tr("{0} aktiv", i.activeAlerts) + if (i.notifications) "" else tr(" · Benachrichtigungen sind blockiert"))
        when {
            !i.cloudConnected -> row(tr("Cloud-Sync"), Health.INFO, tr("Nicht angemeldet"))
            i.cloudReview -> row(tr("Cloud-Sync"), Health.PROBLEM, tr("Wartet auf deine Prüfung unter Sync"))
            i.cloudRetries > 0 -> row(tr("Cloud-Sync"), Health.PROBLEM, tr("{0} Fehlversuche · {1} Bereiche warten", i.cloudRetries, i.cloudPending))
            i.cloudAuto && (i.cloudAge ?: Long.MAX_VALUE) > 24 * HOUR -> row(tr("Cloud-Sync"), Health.PROBLEM, tr("Letzter Abgleich {0}", age(i.cloudAge)))
            else -> row(tr("Cloud-Sync"), Health.OK, tr("Letzter Abgleich {0} · {1} Bereiche warten · Automatik {2}", age(i.cloudAge), i.cloudPending, if (i.cloudAuto) tr("an") else tr("aus")))
        }
        when {
            !i.backupOn -> row(tr("Sicherung"), Health.INFO, tr("Automatische Sicherung ist aus"))
            i.backupEncrypted && !i.backupKeyReadable -> row(tr("Sicherung"), Health.PROBLEM, tr("Angehalten: Backup-Passwort neu setzen"))
            i.backupFailed -> row(tr("Sicherung"), Health.PROBLEM, tr("Letzter Versuch fehlgeschlagen · letzte Sicherung {0}", age(i.backupAge)))
            (i.backupAge ?: Long.MAX_VALUE) > 72 * HOUR -> row(tr("Sicherung"), Health.PROBLEM, tr("Letzte Sicherung {0}", age(i.backupAge)))
            else -> row(tr("Sicherung"), Health.OK, tr("Letzte Sicherung {0} · {1}", age(i.backupAge), if (i.backupEncrypted) tr("verschlüsselt") else tr("unverschlüsselt")))
        }
        row(tr("Schlüsselspeicher"), if (i.keystore) Health.OK else Health.PROBLEM,
            if (i.keystore) tr("Android Keystore arbeitet") else tr("Android Keystore nicht verfügbar. Anmeldung und Passwörter lassen sich nicht sichern."))
        when (i.storage) {
            StorageHealth.OK -> row(tr("Datenbank"), Health.OK, tr("In Ordnung · Sicherheitskopie {0}", age(i.copyAge)))
            StorageHealth.OLD -> row(tr("Datenbank"), Health.PROBLEM, tr("Umstellung noch nicht möglich, vermutlich ist der Speicher voll. Die bisherige Speicherung läuft weiter, der nächste App-Start versucht es erneut."))
            StorageHealth.UNSAVED -> row(tr("Datenbank"), Health.PROBLEM, tr("Letzte Änderungen sind noch nicht gespeichert. Speicherplatz freigeben und die App geöffnet lassen."))
            StorageHealth.RECOVERED -> row(tr("Datenbank"), Health.INFO, tr("Nach einem Schaden aus der Sicherheitskopie wiederhergestellt. Letzte Buchungen prüfen."))
        }
        if (i.plansWaiting > 0) row(tr("Sparpläne"), Health.INFO, tr("{0} warten auf eine Buchung", i.plansWaiting))
        if (i.ibkrAuto) row("IBKR", if (i.ibkrFailed) Health.PROBLEM else Health.OK, if (i.ibkrFailed) tr("Letzter Abruf fehlgeschlagen") else tr("Letzter Abruf in Ordnung"))
    }

    /** Text for the clipboard. Only versions and the rows above. */
    fun report(version: String, android: Int, rows: List<HealthRow>): String =
        "TerminalWidget $version · Android API $android\n" + rows.joinToString("\n") { "[${it.health.label}] ${it.area}: ${it.text}" }
}
