package app.ottostore

import android.content.Context
import android.content.SharedPreferences

/** Small user settings, kept in SharedPreferences. */
class Settings(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoUpdate: Boolean
        get() = p.getBoolean("auto_update", true)
        set(v) = p.edit().putBoolean("auto_update", v).apply()

    var wifiOnly: Boolean
        get() = p.getBoolean("wifi_only", true)
        set(v) = p.edit().putBoolean("wifi_only", v).apply()

    var askedNotifications: Boolean
        get() = p.getBoolean("asked_notifications", false)
        set(v) = p.edit().putBoolean("asked_notifications", v).apply()

    var seenInstallIntro: Boolean
        get() = p.getBoolean("seen_install_intro", false)
        set(v) = p.edit().putBoolean("seen_install_intro", v).apply()

    var lastChecked: Long
        get() = p.getLong("last_checked", 0L)
        set(v) = p.edit().putLong("last_checked", v).apply()
}
