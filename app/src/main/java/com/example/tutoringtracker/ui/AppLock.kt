package com.example.tutoringtracker.ui

import android.app.KeyguardManager
import android.content.Context

/** The "ask for the device PIN or fingerprint" setting. */
object AppLock {
    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean("appLock", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("appLock", enabled).apply()
    }

    /** Without a screen lock there is nothing to ask for. */
    fun isAvailable(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java).isDeviceSecure
}
