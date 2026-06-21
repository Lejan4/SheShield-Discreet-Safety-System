package com.example

import android.content.Context
import android.content.SharedPreferences

class DeviceSettingsPrefs(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("DeviceSettingsPrefs", Context.MODE_PRIVATE)

    var isProfileCreated: Boolean
        get() = prefs.getBoolean("KEY_IS_PROFILE_CREATED", false)
        set(value) = prefs.edit().putBoolean("KEY_IS_PROFILE_CREATED", value).apply()

    var realPin: String
        get() = prefs.getString("KEY_REAL_PIN", "") ?: ""
        set(value) = prefs.edit().putString("KEY_REAL_PIN", value).apply()

    var duressPin: String
        get() = prefs.getString("KEY_DURESS_PIN", "") ?: ""
        set(value) = prefs.edit().putString("KEY_DURESS_PIN", value).apply()

    var emergencyNumber: String
        get() = prefs.getString("KEY_EMERGENCY_NUMBER", "123123123") ?: "123123123"
        set(value) = prefs.edit().putString("KEY_EMERGENCY_NUMBER", value).apply()

    var isMonitoringActive: Boolean
        get() = prefs.getBoolean("KEY_MONITORING_ACTIVE", false)
        set(value) = prefs.edit().putBoolean("KEY_MONITORING_ACTIVE", value).apply()

    var targetDeviceName: String
        get() = prefs.getString("KEY_TARGET_DEVICE_NAME", "AB Shutter 3") ?: "AB Shutter 3"
        set(value) = prefs.edit().putString("KEY_TARGET_DEVICE_NAME", value).apply()
}
