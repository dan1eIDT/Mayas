package com.dan1eidtj.mayas

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

data class Kadr(val title: String, val side: Int, val fps: Int, val bitrate: Int)

object Kinoshnik {
    val menu = listOf(
        Kadr("720p 30 кадров", 1280, 30, 2_500_000),
        Kadr("1080p 30, чёткий текст", 1920, 30, 4_500_000),
        Kadr("720p 60, для игр", 1280, 60, 4_000_000),
        Kadr("1080p 60, если инет вывозит", 1920, 60, 7_000_000)
    )
    var picked = menu.first()
}

@Composable
fun KinoshnikDialog(onClose: () -> Unit, onGo: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Качество стрима") },
        text = {
            Column {
                Kinoshnik.menu.forEach { kadr ->
                    TextButton(onClick = {
                        Kinoshnik.picked = kadr
                        onGo()
                    }) { Text(kadr.title) }
                }
                Text("Друг не видит текст уведомлений? Это настройка твоего телефона, поищи в разделе уведомлений пункт про трансляцию экрана. Перед показом паролей и кодов лучше оставить скрытие включённым.")
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }) { Text("Открыть настройки") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } }
    )
}
