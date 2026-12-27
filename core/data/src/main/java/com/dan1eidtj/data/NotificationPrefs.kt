/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.data

import android.content.Context

object NotificationPrefs {
    private const val PREFS_NAME = "mayas_notification_prefs"

    const val KEY_PUSH_ENABLED = "pushEnabled"
    const val KEY_SOUND = "notifSound"
    const val KEY_VIBRATION = "notifVibration"
    const val KEY_PREVIEW = "notifPreview"
    const val KEY_GROUP_MESSAGES = "notifGroupMessages"
    const val KEY_CALLS = "notifCalls"

    const val KEY_KEEP_ALIVE = "keepAlive"
    const val PREFS_FILE = PREFS_NAME

    fun pushEnabled(context: Context): Boolean = get(context, KEY_PUSH_ENABLED)
    fun soundEnabled(context: Context): Boolean = get(context, KEY_SOUND)
    fun vibrationEnabled(context: Context): Boolean = get(context, KEY_VIBRATION)
    fun previewEnabled(context: Context): Boolean = get(context, KEY_PREVIEW)
    fun groupMessagesEnabled(context: Context): Boolean = get(context, KEY_GROUP_MESSAGES)
    fun callsEnabled(context: Context): Boolean = get(context, KEY_CALLS)
    fun keepAliveEnabled(context: Context): Boolean = get(context, KEY_KEEP_ALIVE, defaultValue = false)

    fun set(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }

    private fun get(context: Context, key: String, defaultValue: Boolean = true): Boolean =
        prefs(context).getBoolean(key, defaultValue)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
