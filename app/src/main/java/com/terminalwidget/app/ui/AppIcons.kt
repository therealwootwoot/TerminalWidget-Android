package com.terminalwidget.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.R

/** The launcher icons to choose from; each is an activity-alias in the manifest. */
object AppIcons {
    data class Choice(val key: String, val label: String, val bg: Int, val fg: Int)

    val all = listOf(
        Choice("E", "Terminal", R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground),
        Choice("A", "Kerzen", R.drawable.ic_launcher_a_background, R.drawable.ic_launcher_a_foreground),
        Choice("B", "Fenster", R.drawable.ic_launcher_b_background, R.drawable.ic_launcher_b_foreground),
        Choice("C", "Gold", R.drawable.ic_launcher_c_background, R.drawable.ic_launcher_c_foreground),
        Choice("D", "Puls", R.drawable.ic_launcher_d_background, R.drawable.ic_launcher_d_foreground),
        Choice("F", "Kacheln", R.drawable.ic_launcher_f_background, R.drawable.ic_launcher_f_foreground),
    )

    private fun component(context: Context, key: String) = ComponentName(context.packageName, "com.terminalwidget.app.Icon$key")

    fun current(context: Context): String {
        val pm = context.packageManager
        return all.firstOrNull { c ->
            when (pm.getComponentEnabledSetting(component(context, c.key))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> c.key == "E" // manifest default
                else -> false
            }
        }?.key ?: "E"
    }

    /** Enables the chosen alias first, then disables the others, so there is always a launcher entry. */
    fun set(context: Context, key: String) {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(component(context, key), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        all.filter { it.key != key }.forEach {
            pm.setComponentEnabledSetting(component(context, it.key), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}

/** Row of round icon previews; tapping one switches the launcher icon. */
@Composable
fun AppIconPicker() {
    val ctx = LocalContext.current
    var cur by remember { mutableStateOf(runCatching { AppIcons.current(ctx) }.getOrDefault("E")) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppIcons.all.forEach { c ->
            val sel = c.key == cur
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .border(if (sel) 2.5.dp else 0.dp, if (sel) TwColors.Accent else TwColors.Bg, CircleShape)
                        .pressable({ if (!sel) { runCatching { AppIcons.set(ctx, c.key) }; cur = c.key } }),
                ) {
                    Image(painterResource(c.bg), null, Modifier.fillMaxSize())
                    Image(painterResource(c.fg), c.label, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(4.dp))
                Text(c.label, style = TwType.Caption, color = if (sel) TwColors.Accent else TwColors.Muted)
            }
        }
    }
}
