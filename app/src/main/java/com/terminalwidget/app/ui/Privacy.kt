package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.core.Fmt
import kotlinx.coroutines.launch

/** "Beträge ausblenden": depot amounts show as •••• (prices and percentages stay visible). */
object Privacy {
    var hidden by mutableStateOf(false)
        private set

    fun load(context: Context) { hidden = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false) }

    fun toggle(context: Context) {
        hidden = !hidden
        context.getSharedPreferences("tw_ui", 0).edit().putBoolean("hide_amounts", hidden).apply()
        val app = context.applicationContext
        kotlinx.coroutines.MainScope().launch { com.terminalwidget.app.widget.TickerWidget.updateAll(app) }
    }

    private val DIGITS = Regex("[0-9][0-9.,]*")
    fun mask(text: String): String = if (hidden) text.replace(DIGITS, "••••") else text
}

/** Money amount that respects [Privacy.hidden]. */
fun pMoney(value: Double, currency: String, decimals: Int = 2): String = Privacy.mask(Fmt.money(value, currency, decimals))
fun pSignedMoney(value: Double, currency: String): String = Privacy.mask(Fmt.signedMoney(value, currency))

/** Small eye button that toggles [Privacy]. */
@Composable
fun PrivacyToggle(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Icon(
        if (Privacy.hidden) TwIcons.EyeOff else TwIcons.Eye,
        if (Privacy.hidden) tr("Beträge anzeigen") else tr("Beträge ausblenden"),
        tint = TwColors.Muted,
        modifier = modifier.clip(CircleShape).pressable({ Privacy.toggle(ctx) }).padding(13.dp).size(22.dp),
    )
}
