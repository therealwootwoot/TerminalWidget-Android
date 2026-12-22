package com.terminalwidget.app

import android.app.Application
import android.content.Context
import android.content.Intent
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.I18n
import java.util.Locale

/** Sets the app language before anything else runs, so background work and widgets use it as well. */
class TwApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        I18n.language = I18n.resolve(setting(base), Locale.getDefault().language)
    }

    companion object {
        private const val KEY = "lang"

        /** "de", "en" or "system". German is the default: every version before 1.8 was German only. */
        fun setting(context: Context): String = context.getSharedPreferences("tw_ui", 0).getString(KEY, "de") ?: "de"

        /** Saves the language and starts the app again, because labels are created once per process. */
        fun switchLanguage(context: Context, setting: String) {
            context.getSharedPreferences("tw_ui", 0).edit().putString(KEY, setting).commit()
            if (I18n.resolve(setting, Locale.getDefault().language) == I18n.language) return
            Store(context).database?.flush()
            val start = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
            context.startActivity(Intent.makeRestartActivityTask(start))
            Runtime.getRuntime().exit(0)
        }
    }
}
