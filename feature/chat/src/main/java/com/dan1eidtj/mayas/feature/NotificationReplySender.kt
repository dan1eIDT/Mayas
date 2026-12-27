/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature

import com.dan1eidtj.mayas.crypto.ChatEncryptionMode
import com.dan1eidtj.data.BackendApi
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

object NotificationReplySender {
    enum class Failure {
        NONE,
        CHAT_NOT_FOUND,
        NOT_DIRECT_CHAT,
        NOT_PARTICIPANT,
        PROFILE_UNAVAILABLE,
        INVALID_MESSAGE,
        BLOCKED,
        UNSUPPORTED_CHAT
    }

    data class Result(
        val accepted: Boolean,
        val failure: Failure = Failure.NONE,
        val peerUid: String? = null,
        val senderName: String = "",
        val messageId: String? = null
    )

    /**
     * Commits a Telegram-style cloud message from the notification action.
     */
    suspend fun send(
        db: FirebaseFirestore,
        chatId: String,
        senderUid: String,
        text: String
    ): Result {
        val normalizedText = text.trim()
        if (normalizedText.isBlank()) return Result(false, Failure.INVALID_MESSAGE)

        val chatRef = db.collection("chats").document(chatId)
        val messageRef = chatRef.collection("messages").document()
        val chat = chatRef.get().await()
        if (!chat.exists()) return Result(false, Failure.CHAT_NOT_FOUND)
        if (!DirectMessagePolicy.isDirectChat(chat)) return Result(false, Failure.NOT_DIRECT_CHAT)
        val participants = ((chat.get("participants") as? List<*>)
            ?: (chat.get("members") as? List<*>))?.filterIsInstance<String>().orEmpty()
        if (senderUid !in participants || participants.size != 2) return Result(false, Failure.NOT_PARTICIPANT)
        if (ChatEncryptionMode.fromFirestore(chat.data ?: emptyMap()) != ChatEncryptionMode.LEGACY) {
            return Result(false, Failure.UNSUPPORTED_CHAT)
        }
        val peerUid = DirectMessagePolicy.peerUid(chat, senderUid)
            ?: return Result(false, Failure.NOT_PARTICIPANT)
        if (!DirectMessagePolicy.canSendNow(db, chatRef, senderUid)) return Result(false, Failure.BLOCKED)
        val profile = db.collection("users").document(senderUid).get().await()
        if (!profile.exists()) return Result(false, Failure.PROFILE_UNAVAILABLE)
        val senderName = profile.getString("name")?.takeIf { it.isNotBlank() }
            ?: profile.getString("username")?.takeIf { it.isNotBlank() } ?: "Mayas"
        BackendApi.sendCloudChatMessage(chatId, messageRef.id, mapOf("type" to "TEXT", "text" to normalizedText))
        Result(accepted = true, peerUid = peerUid, senderName = senderName, messageId = messageRef.id)

        return Result(
            accepted = true,
            peerUid = peerUid,
            senderName = senderName,
            messageId = messageRef.id
        )
    }

}
