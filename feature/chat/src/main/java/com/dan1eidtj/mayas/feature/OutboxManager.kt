/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.dan1eidtj.data.BackendApi
import com.dan1eidtj.mayas.net.getServerOrCache
import com.dan1eidtj.mayas.net.getServerWithin
import com.dan1eidtj.mayas.db.OutboxEntity
import com.dan1eidtj.mayas.db.OutboxStore
import com.dan1eidtj.mayas.storage.B2MediaClient
import com.dan1eidtj.mayas.storage.MediaFileCache
import com.dan1eidtj.mayas.storage.MediaKind
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.dan1eidtj.mayas.crypto.ChatEncryptionMode
import com.dan1eidtj.mayas.crypto.ChatEncryptionPolicy
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object OutboxManager {

    private const val TAG = "OutboxManager"
    private const val DELIVERY_BLOCKED = 0
    private const val DELIVERY_CREATED = 1
    private const val DELIVERY_ALREADY_EXISTS = 2

    private class BlockedDirectMessageException : IllegalStateException(
        "Отправка отменена: один из пользователей заблокировал собеседника"
    )

    private data class DeliveryResult(val status: Int, val directPeerUid: String?)
    private const val MAX_ATTEMPTS = 5
    private const val COMMIT_TIMEOUT_MS = 15_000L
    private const val DIR_NAME = "outbox"

    class SourceFile(
        val file: File,
        val contentType: String,
        val extension: String,
        val storageKind: MediaKind,
        val namePrefix: String?
    )

    class Spec(
        val chatId: String,
        val kind: String,
        val files: List<SourceFile>,
        val targetField: String,
        val fields: Map<String, Any?>,
        val previewText: String,
        val caption: String?,
        val durationSec: Int,
        val partnerUid: String,
        val isGroup: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val retryScheduled = AtomicBoolean(false)
    @Volatile
    private var lastNetworkKick = 0L
    private var started = false
    private var appContext: Context? = null

    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (started) return
        started = true

        try {
            val manager = app.getSystemService(ConnectivityManager::class.java)
            manager?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {


                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                    val now = System.currentTimeMillis()
                    if (now - lastNetworkKick < 2_000L) return
                    lastNetworkKick = now
                    process()
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось подписаться на состояние сети", e)
        }

        scope.launch {
            OutboxStore(app).resetSending()
            runQueue(app)
        }
    }

    fun process() {
        val context = appContext ?: return
        scope.launch { runQueue(context) }
    }

    suspend fun enqueue(context: Context, spec: Spec) {
        val app = context.applicationContext
        start(app)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: throw IllegalStateException("Нет авторизованного пользователя")
        val id = UUID.randomUUID().toString()
        val dir = File(app.noBackupFilesDir, DIR_NAME).apply { mkdirs() }

        val files = JSONArray()
        spec.files.forEachIndexed { index, source ->
            val target = File(dir, "${id}_$index.${source.extension}")
            if (!source.file.renameTo(target)) {
                source.file.copyTo(target, overwrite = true)
                source.file.delete()
            }
            files.put(
                JSONObject()
                    .put("path", target.absolutePath)
                    .put("contentType", source.contentType)
                    .put("extension", source.extension)
                    .put("storageKind", source.storageKind.name)
                    .put("namePrefix", source.namePrefix ?: JSONObject.NULL)
            )
        }

        val fields = JSONObject()
        spec.fields.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is List<*> -> fields.put(key, JSONArray(value))
                else -> fields.put(key, value)
            }
        }

        OutboxStore(app).enqueue(
            OutboxEntity(
                id = id,
                ownerUid = uid,
                chatId = spec.chatId,
                kind = spec.kind,
                createdAt = System.currentTimeMillis(),
                state = OutboxEntity.STATE_PENDING,
                attempts = 0,
                filesJson = files.toString(),
                fieldsJson = fields.toString(),
                targetField = spec.targetField,
                previewText = spec.previewText,
                partnerUid = spec.partnerUid,
                isGroup = spec.isGroup,
                caption = spec.caption,
                durationSec = spec.durationSec
            )
        )
        process()
    }

    suspend fun retryFailed(context: Context, chatId: String) {
        OutboxStore(context).retryFailed(chatId)
        process()
    }

    suspend fun cancel(context: Context, id: String) {
        val store = OutboxStore(context)
        val item = store.get(id) ?: return
        store.delete(id)
        deleteFiles(item)
    }

    private fun deleteFiles(item: OutboxEntity) {
        try {
            val array = JSONArray(item.filesJson)
            for (i in 0 until array.length()) {
                File(array.getJSONObject(i).getString("path")).delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось удалить файлы очереди", e)
        }
    }

    private suspend fun runQueue(context: Context) {
        mutex.withLock {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
            val store = OutboxStore(context)
            for (item in store.active(uid)) {
                store.setState(item.id, OutboxEntity.STATE_SENDING, item.attempts)
                try {
                    Log.d(TAG, "Отправка ${item.kind} ${item.id}, чат ${item.chatId}")
                    deliver(context, uid, item, store)
                    Log.d(TAG, "Отправлено ${item.kind} ${item.id}")
                    store.delete(item.id)
                    deleteFiles(item)
                } catch (e: CancellationException) {
                    store.setState(item.id, OutboxEntity.STATE_PENDING, item.attempts)
                    throw e
                } catch (e: BlockedDirectMessageException) {
                    Log.w(TAG, "Сообщение ${item.id} отклонено политикой блокировки")
                    store.setError(item.id, e.message ?: "Отправка запрещена блокировкой")
                    store.setState(item.id, OutboxEntity.STATE_FAILED, item.attempts)
                } catch (e: Exception) {
                    val attempts = item.attempts + 1
                    val transient = isTransientFailure(e)
                    Log.e(TAG, "Не удалось отправить ${item.kind} ${item.id}, transient=$transient", e)
                    store.setError(item.id, "${e.javaClass.simpleName}: ${e.message.orEmpty().take(200)}")
                    if (transient) {


                        store.setState(item.id, OutboxEntity.STATE_PENDING, attempts)
                        scheduleRetry(context, attempts)
                        return
                    }
                    store.setState(
                        item.id,
                        if (attempts >= MAX_ATTEMPTS) OutboxEntity.STATE_FAILED else OutboxEntity.STATE_PENDING,
                        attempts
                    )
                    if (attempts < MAX_ATTEMPTS) scheduleRetry(context, attempts)
                }
            }
        }
    }

    private fun isTransientFailure(error: Throwable): Boolean {
        val visited = HashSet<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            when (current) {
                is IOException, is FirebaseNetworkException -> return true
                is FirebaseFirestoreException -> when (current.code) {
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                    FirebaseFirestoreException.Code.ABORTED,
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> return true
                    else -> Unit
                }
            }
            current = current.cause
        }
        return false
    }

    private fun scheduleRetry(context: Context, attempts: Int) {
        if (!retryScheduled.compareAndSet(false, true)) return
        val exponent = (attempts - 1).coerceIn(0, 6)
        val cap = (1_000L shl exponent).coerceAtMost(60_000L)

        val delayMs = kotlin.random.Random.nextLong(cap / 2, cap + 1)
        scope.launch {
            delay(delayMs)
            retryScheduled.set(false)
            runQueue(context)
        }
    }

    private fun jsonToValue(value: Any?): Any? = when (value) {
        is JSONArray -> List(value.length()) { jsonToValue(value.get(it)) }
        JSONObject.NULL -> null
        else -> value
    }


    private suspend fun deliver(context: Context, uid: String, item: OutboxEntity, store: OutboxStore) {
        val db = FirebaseFirestore.getInstance()
        val chatRef = db.collection("chats").document(item.chatId)


        val initialChatSnapshot = chatRef.getServerWithin()
        check(initialChatSnapshot.exists()) { "Чат не найден" }



        val messageRef = chatRef.collection("messages").document("outbox_${item.id}")
        val previouslyCommitted = messageRef.getServerWithin()
        if (previouslyCommitted.exists()) {
            check(previouslyCommitted.getString("senderId") == uid) {
                "Идентификатор очереди уже занят чужим сообщением"
            }
            return
        }

        check(
            ChatEncryptionPolicy.allowsLegacyWriteForChat(
                ChatEncryptionMode.fromFirestore(initialChatSnapshot.data ?: emptyMap()),
                initialChatSnapshot.getString("type")
            )
        ) {
            "Отправка недоступна в этом чате"
        }


        if (!DirectMessagePolicy.canSendNow(db, chatRef, uid)) {
            throw BlockedDirectMessageException()
        }

        val client = B2MediaClient()
        val filesArray = JSONArray(item.filesJson)
        check(filesArray.length() > 0) { "В очереди нет файлов для загрузки" }
        val keys = mutableListOf<String>()

        for (i in 0 until filesArray.length()) {
            val entry = filesArray.getJSONObject(i)
            val file = File(entry.getString("path"))
            val storageKind = MediaKind.valueOf(entry.getString("storageKind"))
            val expectedKeyPrefix = "${storageKind.prefix}/$uid/"
            val savedKey = entry.optString("uploadedKey").takeIf { it.isNotBlank() }

            val key = if (savedKey != null) {
                check(savedKey.startsWith(expectedKeyPrefix)) {
                    "Ключ загруженного файла не принадлежит текущему аккаунту"
                }
                savedKey
            } else {
                if (!file.exists()) throw IllegalStateException("Файл очереди не найден: ${file.name}")
                val prefix = if (entry.isNull("namePrefix")) null else entry.getString("namePrefix")
                val uploadedKey = client.uploadFile(
                    kind = storageKind,
                    file = file,
                    contentType = entry.getString("contentType"),
                    extension = entry.getString("extension"),
                    ownerId = uid,
                    namePrefix = prefix,
                    stableFileId = "outbox_${item.id}_$i"
                )
                check(uploadedKey.startsWith(expectedKeyPrefix)) {
                    "B2 вернул ключ файла вне каталога текущего аккаунта"
                }


                entry.put("uploadedKey", uploadedKey)
                store.updateFilesJson(item.id, filesArray.toString())
                uploadedKey
            }

            if (file.exists()) {
                MediaFileCache.storeLocalCopy(context, key, file)
            }
            keys.add(key)
        }

        val fields = JSONObject(item.fieldsJson)
        val data = mutableMapOf<String, Any?>()
        fields.keys().forEach { key -> data[key] = jsonToValue(fields.get(key)) }

        if (item.targetField == "mediaUrls") {
            data["mediaUrls"] = keys
        } else {
            data[item.targetField] = keys.first()
        }
        data["senderId"] = uid
        data["timestamp"] = FieldValue.serverTimestamp()
        data["readBy"] = listOf(uid)



        val result = withTimeoutOrNull(COMMIT_TIMEOUT_MS) {
            val latestChat = chatRef.getServerWithin()
            if (!latestChat.exists() || !DirectMessagePolicy.canSendNow(db, chatRef, uid)) {
                throw BlockedDirectMessageException()
            }
            BackendApi.sendCloudChatMessage(item.chatId, messageRef.id, data)
            true
        } ?: throw IOException("Истекло время ожидания подтверждения отправки сообщения")

        if (result) {
            runCatching { BackendApi.recordMessageSent(item.chatId, messageRef.id) }
                .onFailure { Log.w(TAG, "Не удалось записать серверную статистику сообщения", it) }
        }
        val directPeerUid = DirectMessagePolicy.peerUid(chatRef.getServerWithin(), uid)
        if (directPeerUid != null) {
            try {
                val token = db.collection("users").document(directPeerUid).get().await().getString("fcmToken")
                if (token != null) {
                    BackendApi.notify(
                        chatId = item.chatId,
                        senderId = uid,
                        receiverUid = directPeerUid,
                        token = token,
                        senderName = data["senderName"] as? String ?: "",
                        text = "Новое сообщение",
                        silent = false,
                        messageId = messageRef.id
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось отправить пуш", e)
            }
        }

    }
}