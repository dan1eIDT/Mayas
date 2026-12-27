/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.mayas

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import com.dan1eidtj.data.NotificationPrefs
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

class MayasMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .update("fcmToken", token)
            .addOnFailureListener { error ->
                Log.w("MayasMessagingService", "Не удалось обновить FCM-токен после ротации", error)
            }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        when (message.data["type"]) {
            "incoming_call" -> handleIncomingCallPush(message)
            else -> handleChatMessagePush(message)
        }
    }

    private fun handleIncomingCallPush(remoteMessage: RemoteMessage) {
        if (!NotificationPrefs.pushEnabled(applicationContext)) return
        if (!NotificationPrefs.callsEnabled(applicationContext)) return

        val callId = remoteMessage.data["callId"] ?: return
        val callerId = remoteMessage.data["callerId"] ?: return

        CallConnectionService.startIncoming(applicationContext, callId, callerId)
    }


    private fun withDecryptedText(data: Map<String, String>): Map<String, String> {
        val chatId = data["chatId"] ?: return data
        if (data["text"] != CLOUD_PLACEHOLDER) return data

        val text = runBlocking { fetchCloudPushText(chatId, data["messageId"]) } ?: return data
        return data + ("text" to text)
    }

    private fun handleChatMessagePush(message: RemoteMessage) {

        val recipientUid = message.data["recipientUid"]
        if (recipientUid != null && recipientUid != FirebaseAuth.getInstance().currentUser?.uid) return

        @Suppress("MissingPermission")
        ChatPushHandler(applicationContext).handle(withDecryptedText(message.data))
    }
}
