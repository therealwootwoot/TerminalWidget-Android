package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.R
import com.terminalwidget.core.AlertHit
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.NoteCheck
import com.terminalwidget.core.NoteEntry
import com.terminalwidget.core.NoteKind
import com.terminalwidget.core.NoteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Every notification of the app goes through [post]: switch of its kind, permission, sending, and a line in the log. */
object Notifier {
    /** Counts log entries, so an open settings page follows them. */
    val logged = MutableStateFlow(0)

    /** Creates the channels. For an existing one this only updates the name, e.g. after a change of the language. */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(NoteKind.entries.map { k ->
            NotificationChannel(k.channel, k.label, if (k == NoteKind.ALERTS) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = k.hint }
        })
    }

    fun allowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun blocked(context: Context, kind: NoteKind): Boolean = !allowed(context) || (Build.VERSION.SDK_INT >= 26 &&
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(kind.channel)?.importance == NotificationManager.IMPORTANCE_NONE)

    /** Opens the app at [tab]. Every target has its own intent, otherwise a later notification would redirect earlier ones. */
    fun open(context: Context, tab: String): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).setAction("com.terminalwidget.app.OPEN.$tab")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.EXTRA_TAB, tab),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** A button that opens the app at [tab] and closes the notification (see [MainActivity.EXTRA_NOTE]). */
    fun openButton(context: Context, label: String, tab: String, note: Int): NotificationCompat.Action {
        val intent = Intent(context, MainActivity::class.java).setAction("com.terminalwidget.app.OPEN.$tab.$note")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_TAB, tab).putExtra(MainActivity.EXTRA_NOTE, note)
        return NotificationCompat.Action.Builder(0, label,
            PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
    }

    /**
     * Sends one notification of [kind] and logs whether Android shows it. [title] is what the log names it by,
     * so it must not carry amounts. [test] ignores the switch in the app.
     */
    @android.annotation.SuppressLint("MissingPermission") // blocked() has checked it, and a late refusal is caught
    fun post(context: Context, kind: NoteKind, id: Int, title: String, test: Boolean = false, build: NotificationCompat.Builder.() -> Unit) {
        val app = context.applicationContext
        if (!test && kind in Store(app).notesOff) return log(app, kind, title, NoteResult.OFF)
        ensureChannel(app)
        if (blocked(app, kind)) return log(app, kind, title, NoteResult.BLOCKED)
        val note = NotificationCompat.Builder(app, kind.channel).setSmallIcon(R.drawable.ic_stat_alert).setContentTitle(title).setAutoCancel(true).apply(build).build()
        val sent = runCatching { NotificationManagerCompat.from(app).notify(id, note) }.isSuccess
        // Android lists a notification shortly after it was sent
        CoroutineScope(Dispatchers.Default).launch {
            var shown = false
            for (wait in listOf(200L, 600L, 1500L)) {
                delay(wait)
                shown = sent && isShown(app, id)
                if (shown) break
            }
            log(app, kind, title, if (shown) NoteResult.SHOWN else NoteResult.MISSING)
        }
    }

    private fun isShown(context: Context, id: Int): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id }
    }.getOrDefault(false)

    @Synchronized
    private fun log(context: Context, kind: NoteKind, title: String, result: NoteResult) {
        val store = Store(context)
        store.noteLog = NoteCheck.add(store.noteLog, NoteEntry(System.currentTimeMillis(), kind.channel, title, result))
        logged.value++
    }

    /** A plain information (savings plan booked, backup stopped), opens [tab]. */
    fun info(context: Context, kind: NoteKind, title: String, text: String, id: Int = title.hashCode(), tab: String = "depot", button: String? = null) =
        post(context, kind, id, title) {
            setContentText(text)
            setContentIntent(open(context, tab))
            if (button != null) addAction(openButton(context, button, tab, id))
        }

    fun alert(context: Context, hit: AlertHit) {
        val note = hit.alert.id.hashCode()
        val now = System.currentTimeMillis()
        post(context, NoteKind.ALERTS, note, hit.title) {
            setContentText(hit.text.lineSequence().first())
            setStyle(NotificationCompat.BigTextStyle().bigText(hit.text))
            setPriority(NotificationCompat.PRIORITY_HIGH)
            setSilent(com.terminalwidget.core.QuietHours.isQuiet(Store(context).quietHours, now))
            setContentIntent(open(context, "alerts"))
            addAction(if (hit.alert.kind.portfolio) openButton(context, tr("Depot"), "depot:", note) else openButton(context, "Chart", "chart:${hit.alert.ticker}", note))
            // a pause that outlives the alert would silence it for good: then there is no such button
            for ((kind, label) in listOf("1h" to tr("1 Std. Pause"), "Tomorrow" to tr("Bis morgen")))
                if (Alerts.remind(hit.alert, kind, now) != null) addAction(AlertActionReceiver.button(context, label, hit.alert.id, kind, note))
        }
    }
}
