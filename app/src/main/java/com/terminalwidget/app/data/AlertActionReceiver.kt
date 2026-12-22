package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.terminalwidget.app.widget.AlertsWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "1 Std. Pause" / "Bis morgen" on an alert notification: arms the alert again after the pause, without opening the app. */
class AlertActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ID) ?: return
        val kind = intent.getStringExtra(KIND) ?: return
        val now = System.currentTimeMillis()
        val until = Store(context).remindAlert(id, kind, now)
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(NOTE, 0))
        val text = if (until == null) tr("Alarm nicht mehr vorhanden oder abgelaufen")
        else tr("Alarm meldet sich frühestens ") + java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern(if (until - now < 20 * 3_600_000) "HH:mm 'Uhr'" else "dd.MM. HH:mm 'Uhr'"), com.terminalwidget.core.I18n.locale).format(Date(until)) + tr(" wieder")
        runCatching { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        if (until == null) return
        changed.value++
        val pending: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { runCatching { AlertsWidget().updateAll(context.applicationContext) } } finally { pending?.finish() }
        }
    }

    companion object {
        private const val ID = "alert"
        private const val KIND = "kind"
        private const val NOTE = "note"

        /** Counts changes made outside the app's screens, so an open app shows them at once. */
        val changed = MutableStateFlow(0)

        fun intent(context: Context, id: String, kind: String, note: Int): Intent =
            Intent(context, AlertActionReceiver::class.java).setAction("com.terminalwidget.app.REMIND.$kind.$id")
                .putExtra(ID, id).putExtra(KIND, kind).putExtra(NOTE, note)

        internal fun button(context: Context, label: String, id: String, kind: String, note: Int): NotificationCompat.Action =
            NotificationCompat.Action.Builder(0, label, PendingIntent.getBroadcast(context, 0, intent(context, id, kind, note),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
    }
}
