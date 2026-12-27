/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.core_ui.ui.components

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

enum class AtmosphereEffect { SEASONAL, SNOW, RAIN, LEAVES, PETALS, FLOWERS }

data class AtmosphereSettings(
    val enabled: Boolean = false,
    val effect: AtmosphereEffect = AtmosphereEffect.SEASONAL,
    val intensity: Float = 1f,
    val speed: Float = 1f,
    val size: Float = 1f
)

object AtmosphereStore {
    private const val PREFS = "mayas_app_preferences"
    private var cached: MutableState<AtmosphereSettings>? = null

    fun state(context: Context): MutableState<AtmosphereSettings> =
        cached ?: mutableStateOf(read(context)).also { cached = it }

    fun update(context: Context, value: AtmosphereSettings) {
        state(context).value = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("atmosphere_enabled", value.enabled)
            .putString("atmosphere_effect", value.effect.name)
            .putFloat("atmosphere_intensity", value.intensity)
            .putFloat("atmosphere_speed", value.speed)
            .putFloat("atmosphere_size", value.size)
            .apply()
    }

    private fun read(context: Context): AtmosphereSettings {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString("atmosphere_effect", null)
        return AtmosphereSettings(
            enabled = prefs.getBoolean("atmosphere_enabled", prefs.getBoolean("seasonal_effects_enabled", false)),
            effect = AtmosphereEffect.values().firstOrNull { it.name == stored } ?: AtmosphereEffect.SEASONAL,
            intensity = prefs.getFloat("atmosphere_intensity", 1f).coerceIn(0.25f, 2f),
            speed = prefs.getFloat("atmosphere_speed", 1f).coerceIn(0.5f, 2f),
            size = prefs.getFloat("atmosphere_size", 1f).coerceIn(0.7f, 1.6f)
        )
    }
}
