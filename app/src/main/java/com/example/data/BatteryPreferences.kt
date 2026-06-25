package com.example.data

import android.content.Context
import android.content.SharedPreferences

class BatteryPreferences(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("battery_alarm_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_LOW_THRESHOLD = "low_threshold"
        private const val KEY_LOW_ENABLED = "low_enabled"
        private const val KEY_HIGH_THRESHOLD = "high_threshold"
        private const val KEY_HIGH_ENABLED = "high_enabled"
        private const val KEY_ALERT_SOUND = "alert_sound"
        private const val KEY_START_ON_BOOT = "start_on_boot"
        private const val KEY_SERVICE_RUNNING = "service_running"
        private const val KEY_LOW_MEMORY_MODE = "low_memory_mode"
    }

    var lowThreshold: Int
        get() = prefs.getInt(KEY_LOW_THRESHOLD, 20)
        set(value) = prefs.edit().putInt(KEY_LOW_THRESHOLD, value).apply()

    var isLowEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOW_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LOW_ENABLED, value).apply()

    var highThreshold: Int
        get() = prefs.getInt(KEY_HIGH_THRESHOLD, 100)
        set(value) = prefs.edit().putInt(KEY_HIGH_THRESHOLD, value).apply()

    var isHighEnabled: Boolean
        get() = prefs.getBoolean(KEY_HIGH_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_HIGH_ENABLED, value).apply()

    var alertSound: String
        get() = prefs.getString(KEY_ALERT_SOUND, "classic_beep") ?: "classic_beep"
        set(value) = prefs.edit().putString(KEY_ALERT_SOUND, value).apply()

    var isStartOnBoot: Boolean
        get() = prefs.getBoolean(KEY_START_ON_BOOT, true)
        set(value) = prefs.edit().putBoolean(KEY_START_ON_BOOT, value).apply()

    var isServiceRunning: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_RUNNING, true)
        set(value) = prefs.edit().putBoolean(KEY_SERVICE_RUNNING, value).apply()

    var isLowMemoryMode: Boolean
        get() = prefs.getBoolean(KEY_LOW_MEMORY_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LOW_MEMORY_MODE, value).apply()
}
