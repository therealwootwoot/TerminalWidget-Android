package com.terminalwidget.app.data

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

/** System notifications for alert hits. */
object Notifier {
    private const val CHANNEL = "alerts"
    /** savings-plan bookings and other plain information: not as loud as a price alarm */
    private const val CHANNEL_INFO = "info"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Kursalarme", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Benachrichtigung, wenn ein Alarm auslöst"
                    },
                )
            }
            if (nm.getNotificationChannel(CHANNEL_INFO) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_INFO, "Hinweise", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Sparplan-Buchungen und andere Hinweise der App"
                    },
                )
            }
        }
    }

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

    /** A plain information (savings plan booked, backup stopped), opens [tab]. */
    fun info(context: Context, title: String, text: String, id: Int = title.hashCode(), tab: String = "depot", button: String? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val n = NotificationCompat.Builder(context, CHANNEL_INFO)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open(context, tab))
            .apply { if (button != null) addAction(openButton(context, button, tab, id)) }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    fun alert(context: Context, hit: AlertHit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val note = hit.alert.id.hashCode()
        val now = System.currentTimeMillis()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(hit.title)
            .setContentText(hit.text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(hit.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(com.terminalwidget.core.QuietHours.isQuiet(Store(context).quietHours, now))
            .setAutoCancel(true)
            .setContentIntent(open(context, "alerts"))
            .addAction(if (hit.alert.kind.portfolio) openButton(context, "Depot", "depot:", note) else openButton(context, "Chart", "chart:${hit.alert.ticker}", note))
            .apply {
                // a pause that outlives the alert would silence it for good: then there is no such button
                for ((kind, label) in listOf("1h" to "1 Std. Pause", "Tomorrow" to "Bis morgen"))
                    if (Alerts.remind(hit.alert, kind, now) != null) addAction(AlertActionReceiver.button(context, label, hit.alert.id, kind, note))
            }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(note, n) }
    }
}
