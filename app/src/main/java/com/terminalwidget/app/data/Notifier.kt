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

    /** A plain information (savings plan booked, desktop sync), opens the depot. */
    fun info(context: Context, title: String, text: String, id: Int = title.hashCode()) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_TAB, "depot"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_INFO)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    fun alert(context: Context, hit: AlertHit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_TAB, "alerts"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(hit.title)
            .setContentText(hit.text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(hit.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(com.terminalwidget.core.QuietHours.isQuiet(Store(context).quietHours, System.currentTimeMillis()))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(hit.alert.id.hashCode(), n) }
    }
}
