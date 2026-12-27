package com.dan1eidtj.mayas

import android.content.Context
import android.util.Log
import com.dan1eidtj.mayas.security.LocalDataCipher
import org.json.JSONArray
import org.json.JSONObject

object ChatNotificationStore {
    private const val PREFS_NAME = "mayas_chat_notifications"
    private const val CIPHER_SCOPE = "chat-notification-history"
    private const val MAX_MESSAGES = 8
    private const val TAG = "ChatNotificationStore"

    data class StoredMessage(
        val text: String,
        val timestampMs: Long,
        val mine: Boolean,
    )

    fun appendMessage(
        context: Context,
        chatId: String,
        text: String,
        timestampMs: Long,
        mine: Boolean,
    ): List<StoredMessage> {
        if (chatId.isBlank()) return emptyList()
        val raw = prefs(context).getString(chatId, null)
        val previous = if (raw == null) {
            emptyList()
        } else {
            decodeMessages(context, chatId, raw) ?: return emptyList()
        }
        val updated = (previous + StoredMessage(text, timestampMs, mine)).takeLast(MAX_MESSAGES)
        save(context, chatId, updated)
        return updated
    }

    fun getMessages(context: Context, chatId: String): List<StoredMessage> {
        if (chatId.isBlank()) return emptyList()
        val raw = prefs(context).getString(chatId, null) ?: return emptyList()
        return decodeMessages(context, chatId, raw) ?: emptyList()
    }

    private fun decodeMessages(context: Context, chatId: String, raw: String): List<StoredMessage>? {
        val encrypted = LocalDataCipher.isEncrypted(raw)
        val json = if (encrypted) {
            runCatching { LocalDataCipher.decrypt(context, CIPHER_SCOPE, chatId, raw) }
                .onFailure { Log.w(TAG, "Не удалось расшифровать локальную историю уведомлений") }
                .getOrNull()
                ?: return null
        } else {
            raw
        }

        val messages = runCatching {
            val array = JSONArray(json)
            (0 until array.length()).map { index ->
                val obj = array.getJSONObject(index)
                StoredMessage(
                    text = obj.getString("text"),
                    timestampMs = obj.getLong("ts"),
                    mine = obj.getBoolean("mine")
                )
            }.takeLast(MAX_MESSAGES)
        }.getOrElse {
            Log.w(TAG, "Повреждена локальная история уведомлений")
            return null
        }


        if (!encrypted) save(context, chatId, messages)
        return messages
    }

    fun clear(context: Context, chatId: String) {
        prefs(context).edit().remove(chatId).apply()
    }

    private fun save(context: Context, chatId: String, messages: List<StoredMessage>) {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(
                JSONObject().apply {
                    put("text", message.text)
                    put("ts", message.timestampMs)
                    put("mine", message.mine)
                }
            )
        }

        val encrypted = runCatching {
            LocalDataCipher.encrypt(context, CIPHER_SCOPE, chatId, array.toString())
        }.onFailure {
            Log.e(TAG, "Не удалось защитить локальную историю уведомлений; открытая запись не сохраняется")
        }.getOrNull() ?: return

        prefs(context).edit().putString(chatId, encrypted).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
