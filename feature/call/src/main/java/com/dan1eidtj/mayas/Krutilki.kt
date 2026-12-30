package com.dan1eidtj.mayas

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

object Krutilki {
    var echo = true
    var noise = true
    var gain = true
    var volume = 1f

    fun load(context: Context) {
        val p = context.getSharedPreferences("krutilki", Context.MODE_PRIVATE)
        echo = p.getBoolean("echo", true)
        noise = p.getBoolean("noise", true)
        gain = p.getBoolean("gain", true)
        volume = p.getFloat("volume", 1f)
    }

    fun save(context: Context) {
        context.getSharedPreferences("krutilki", Context.MODE_PRIVATE).edit()
            .putBoolean("echo", echo).putBoolean("noise", noise)
            .putBoolean("gain", gain).putFloat("volume", volume).apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KrutilkiSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    var echo by remember { mutableStateOf(Krutilki.echo) }
    var noise by remember { mutableStateOf(Krutilki.noise) }
    var gain by remember { mutableStateOf(Krutilki.gain) }
    var volume by remember { mutableFloatStateOf(Krutilki.volume) }

    fun applyMic() {
        Krutilki.echo = echo
        Krutilki.noise = noise
        Krutilki.gain = gain
        Krutilki.save(context)
        Zamochnaya.client?.rebuildMic()
    }

    @Composable
    fun Line(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            Switch(checked = value, onCheckedChange = onChange)
        }
    }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(24.dp)) {
            Line("Шумоподавление", noise) { noise = it; applyMic() }
            Line("Эхоподавление", echo) { echo = it; applyMic() }
            Line("Автогромкость микрофона", gain) { gain = it; applyMic() }
            Text("Громкость собеседника: ${(volume * 100).toInt()}%")
            Slider(
                value = volume,
                valueRange = 0f..2f,
                onValueChange = {
                    volume = it
                    Krutilki.volume = it
                    Zamochnaya.client?.setRemoteVolume(it)
                },
                onValueChangeFinished = { Krutilki.save(context) }
            )
        }
    }
}
