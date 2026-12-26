package com.yash.remotecontrol.core

import android.content.Context
import android.content.SharedPreferences
import com.yash.remotecontrol.domain.model.ThemeMode

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)

    var host: String
        get() = prefs.getString("host", DEFAULT_HOST)?.takeIf { it.isNotBlank() } ?: DEFAULT_HOST
        set(value) {
            prefs.edit().putString("host", value.trim().ifBlank { DEFAULT_HOST }).apply()
        }

    var sfxEnabled: Boolean
        get() = prefs.getBoolean("sfx_enabled", true)
        set(value) {
            prefs.edit().putBoolean("sfx_enabled", value).apply()
        }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics_enabled", true)
        set(value) {
            prefs.edit().putBoolean("haptics_enabled", value).apply()
        }

    var trackpadSensitivity: Float
        get() = prefs.getFloat("trackpad_sensitivity", 1.45f).coerceIn(0.6f, 3.0f)
        set(value) {
            prefs.edit().putFloat("trackpad_sensitivity", value.coerceIn(0.6f, 3.0f)).apply()
        }

    var themeMode: ThemeMode
        get() = when (prefs.getString("theme_mode", ThemeMode.LIGHT.name)) {
            ThemeMode.DARK.name -> ThemeMode.DARK
            ThemeMode.SYSTEM.name -> ThemeMode.SYSTEM
            else -> ThemeMode.LIGHT
        }
        set(value) {
            prefs.edit().putString("theme_mode", value.name).apply()
        }

    companion object {
        const val DEFAULT_HOST = "192.168.1.5"
    }
}
