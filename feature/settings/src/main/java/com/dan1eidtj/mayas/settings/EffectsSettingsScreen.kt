/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import com.dan1eidtj.mayas.core_ui.ui.components.AtmosphereEffect
import com.dan1eidtj.mayas.core_ui.ui.components.AtmosphereStore

@Composable
fun EffectsSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by remember { AtmosphereStore.state(context) }

    SettingsPage(stringResource(R.string.effects_title), onBack) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.effects_enabled), color = MayasTheme.TextPrimary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { AtmosphereStore.update(context, settings.copy(enabled = it)) }
                )
            }

            EffectOption(stringResource(R.string.effects_off), !settings.enabled) {
                AtmosphereStore.update(context, settings.copy(enabled = false))
            }
            listOf(
                AtmosphereEffect.SNOW to R.string.effects_snow,
                AtmosphereEffect.RAIN to R.string.effects_rain,
                AtmosphereEffect.LEAVES to R.string.effects_leaves,
                AtmosphereEffect.PETALS to R.string.effects_petals,
                AtmosphereEffect.FLOWERS to R.string.effects_flowers,
                AtmosphereEffect.SEASONAL to R.string.effects_seasonal
            ).forEach { (effect, label) ->
                EffectOption(stringResource(label), settings.enabled && settings.effect == effect) {
                    AtmosphereStore.update(context, settings.copy(enabled = true, effect = effect))
                }
            }

            EffectSlider(stringResource(R.string.effects_intensity), settings.intensity, 0.25f..2f, settings.enabled) {
                AtmosphereStore.update(context, settings.copy(intensity = it))
            }
            EffectSlider(stringResource(R.string.effects_speed), settings.speed, 0.5f..2f, settings.enabled) {
                AtmosphereStore.update(context, settings.copy(speed = it))
            }
            EffectSlider(stringResource(R.string.effects_size), settings.size, 0.7f..1.6f, settings.enabled) {
                AtmosphereStore.update(context, settings.copy(size = it))
            }
        }
    }
}

@Composable
private fun EffectOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, color = MayasTheme.TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun EffectSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit
) {
    Text(label, color = MayasTheme.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    Slider(value = value, onValueChange = onChange, valueRange = range, enabled = enabled)
}
