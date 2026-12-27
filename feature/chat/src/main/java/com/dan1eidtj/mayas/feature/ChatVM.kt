package com.dan1eidtj.mayas.feature

import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dan1eidtj.data.BackendApi
import com.dan1eidtj.chat.R
import com.dan1eidtj.mayas.storage.B2MediaClient
import com.dan1eidtj.mayas.storage.MediaFileCache
import java.io.File
import com.dan1eidtj.data.FirestoreListenerCoordinator
import com.dan1eidtj.data.MuteState
import com.dan1eidtj.mayas.core_ui.utils.formatLastSeen
import com.dan1eidtj.mayas.core_ui.ui.components.MessageEffect
import com.dan1eidtj.mayas.core_ui.ui.components.MessageEffects
import com.dan1eidtj.mayas.db.ChatRepository
import com.dan1eidtj.mayas.db.OutboxEntity
import com.dan1eidtj.mayas.db.OutboxStore
import com.dan1eidtj.mayas.crypto.ChatEncryptionMode
import com.dan1eidtj.mayas.crypto.ChatEncryptionPolicy
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.SetOptions
import com.dan1eidtj.mayas.net.getServerOrCache
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import com.dan1eidtj.mayas.net.RealtimeCache
import com.dan1eidtj.mayas.net.RealtimeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

data class Message(
    @get:Exclude var id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val text: String? = null,
    val mediaUrl: String? = null,
    val mediaKey: String? = null,
    val mediaUrls: List<String> = emptyList(),
    val mediaTypes: List<String> = emptyList(),
    @ServerTimestamp val timestamp: Date? = null,
    val readBy: List<String> = emptyList(),
    val replyToText: String? = null,
    val replyToName: String? = null,
    @get:PropertyName("isPremium")
    val isPremium: Boolean = false,
    val messageStyle: String? = null,
    val messageEffect: String? = null,
    val animationId: String? = null,
    val status: Int = 1,
    val reactions: Map<String, String> = emptyMap(),
    val voiceUrl: String? = null,
    val voiceKey: String? = null,
    val voiceDuration: Int = 0,
    val circleVideoUrl: String? = null,
    val circleVideoDuration: Int = 0,

    val type: String = MessageType.TEXT,

    val systemAction: String? = null,

    val systemRefMessageId: String? = null,

    val callType: String? = null,
    val callStatus: String? = null,
    val callDurationSec: Int = 0,

    val forwardedFromName: String? = null,

    val viewedBy: List<String> = emptyList(),
    val commentCount: Int = 0,
    val pollVotes: Map<String, Long> = emptyMap(),




    val ttlSeconds: Long = 0,
    val expireAt: Date? = null,

    @get:PropertyName("isSilent")
    val isSilent: Boolean = false,


    val transport: String? = null,

    @get:Exclude val meshIdentityVerified: Boolean? = null,

    @get:PropertyName("isRead")
    val isRead: Boolean = false,

    val scheduledFor: Date? = null,
    val messageState: String = MessageState.SENT,

    @get:PropertyName("isEdited")
    val isEdited: Boolean = false,
    val editedAt: Date? = null,

    val unprotected: Boolean = false,
)





const val MESSAGE_URL_REGEX = "(https?://[\\w-]+(\\.[\\w-]+)+(/[^\\s]*)?)"

object MessageType {
    const val TEXT = "TEXT"
    const val SYSTEM = "SYSTEM"
    const val CALL = "CALL"
    const val ALBUM = "ALBUM"
    const val VIDEO_CIRCLE = "VIDEO_CIRCLE"
}

object MediaKind {
    const val IMAGE = "IMAGE"
    const val VIDEO = "VIDEO"
}


object MessageState {
    const val SENT = "SENT"
    const val SCHEDULED = "SCHEDULED"
}


object MessageTimerPreset {
    const val OFF = 0L
    const val MIN_1 = 60L
    const val HOUR_1 = 3600L
    const val HOUR_6 = 6 * 3600L
    const val DAY_1 = 24 * 3600L
    const val WEEK_1 = 7 * 24 * 3600L

    val all = listOf(OFF, MIN_1, HOUR_1, HOUR_6, DAY_1, WEEK_1)
}

fun formatTimerDuration(seconds: Long): String {
    return when {
        seconds <= 0 -> "Выкл"
        seconds < 3600 -> "${seconds / 60} мин"
        seconds < 86400 -> "${seconds / 3600} ч"
        seconds < 604800 -> "${seconds / 86400} дн"
        else -> "${seconds / 604800} нед"
    }
}


fun formatCompactCount(count: Int): String {
    return when {
        count < 1000 -> count.toString()
        count < 1_000_000 -> {
            val v = count / 1000.0
            "${String.format(Locale.US, "%.1f", v).removeSuffix(".0")}K"
        }
        else -> {
            val v = count / 1_000_000.0
            "${String.format(Locale.US, "%.1f", v).removeSuffix(".0")}M"
        }
    }
}

object SystemAction {
    const val PINNED = "PINNED"
    const val UNPINNED = "UNPINNED"
    const val GROUP_CREATED = "GROUP_CREATED"
    const val MEMBER_ADDED = "MEMBER_ADDED"
    const val MEMBER_REMOVED = "MEMBER_REMOVED"
    const val MEMBER_LEFT = "MEMBER_LEFT"
    const val PROMOTED_ADMIN = "PROMOTED_ADMIN"
    const val DEMOTED_ADMIN = "DEMOTED_ADMIN"
    const val PROMOTED_MODERATOR = "PROMOTED_MODERATOR"
    const val DEMOTED_MODERATOR = "DEMOTED_MODERATOR"
    const val DISAPPEARING_TIMER_CHANGED = "DISAPPEARING_TIMER_CHANGED"
}

object CallStatus {
    const val MISSED = "MISSED"
    const val DECLINED = "DECLINED"
    const val ANSWERED = "ANSWERED"
}


private fun postSystemMessage(
    db: FirebaseFirestore,
    chatId: String,
    text: String,
    action: String,
    refMessageId: String? = null,
) {
    val chatRef = db.collection("chats").document(chatId)
    chatRef.get().addOnSuccessListener { chatSnapshot ->
        val fields = chatSnapshot.data ?: emptyMap()
        val mode = ChatEncryptionMode.fromFirestore(fields)
        if (!ChatEncryptionPolicy.allowsLegacyWriteForChat(mode, chatSnapshot.getString("type"))) {
            return@addOnSuccessListener
        }

        val msgRef = chatRef.collection("messages").document()
        val payload = mutableMapOf<String, Any?>(
            "type" to MessageType.SYSTEM,
            "text" to text,
            "systemAction" to action
        )
        if (refMessageId != null) payload["systemRefMessageId"] = refMessageId
        com.dan1eidtj.data.AppScope.scope.launch(Dispatchers.IO) {
            runCatching { BackendApi.sendCloudChatMessage(chatId, msgRef.id, payload) }
                .onFailure { Log.e("SystemMessage", "Не удалось отправить системное сообщение через Cloud Chat", it) }
        }

    }.addOnFailureListener { e ->
        Log.e("SystemMessage", "Не удалось проверить режим шифрования чата", e)
    }
}



class ChatVM(application: Application) : AndroidViewModel(application) {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val repository = ChatRepository(application)
    private var currentEncryptionMode by mutableStateOf(ChatEncryptionMode.UNSUPPORTED)
    var signalChatResetRequired by mutableStateOf(false)
        private set
    var signalChatResetBusy by mutableStateOf(false)
        private set
    private var legacyMessagesSnapshot: List<Message> = emptyList()

    var messages by mutableStateOf<List<Message>>(emptyList())
        private set

    var pendingMessages by mutableStateOf<List<Message>>(emptyList())
        private set

    private fun removePendingMessage(chatId: String, messageId: String) {
        if (currentChatId == chatId) {
            pendingMessages = pendingMessages.filterNot { it.id == messageId }
        }
    }

    var lastSeenText by mutableStateOf("Загрузка...")
        private set

    var typingText by mutableStateOf("")
        private set

    var partnerUid by mutableStateOf("")
        private set

    private var blockedUserIds by mutableStateOf<Set<String>>(emptySet())
    private var partnerHasBlockedMe by mutableStateOf(false)

    val isDirectMessageBlocked: Boolean
        get() = !isGroupChat && chatType == "DIRECT" && partnerUid.isNotBlank() &&
                (partnerUid in blockedUserIds || partnerHasBlockedMe)

    val chatEncryptionMode: ChatEncryptionMode
        get() = currentEncryptionMode

    var isGroupChat by mutableStateOf(false)
    var chatType by mutableStateOf("DIRECT")
    var isPublicChannel by mutableStateOf(false)
        private set
    var commentsEnabled by mutableStateOf(false)
        private set
    var discussionInviteCode by mutableStateOf("")
        private set
    var chatAdmins by mutableStateOf<List<String>>(emptyList())
    var chatOwnerId by mutableStateOf<String?>(null)
    var chatAdminPermissions by mutableStateOf<Map<String, Map<String, Boolean>>>(emptyMap())

    var draftText by mutableStateOf<String?>(null)
        private set
    private var draftAppliedForChatId: String? = null
    private var draftSaveJob: Job? = null
    private var sendTail: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    fun consumeDraft() {
        draftText = null
    }

    fun onComposingTextChanged(chatId: String, text: String) {
        val uid = myUid ?: return
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(600)
            persistDraft(chatId, uid, text)
        }
    }

    fun clearDraftNow(chatId: String) {
        val uid = myUid ?: return
        draftSaveJob?.cancel()
        draftSaveJob = null
        persistDraft(chatId, uid, "")
    }

    private fun persistDraft(chatId: String, uid: String, text: String) {
        if (currentEncryptionMode != ChatEncryptionMode.LEGACY) return
        val trimmed = text.trim()
        val chatRef = db.collection("chats").document(chatId)
        val update: Map<String, Any> = if (trimmed.isBlank()) {
            mapOf(
                "draft_$uid" to FieldValue.delete(),
                "draftUpdatedAt_$uid" to FieldValue.delete()
            )
        } else {
            mapOf(
                "draft_$uid" to trimmed,
                "draftUpdatedAt_$uid" to FieldValue.serverTimestamp()
            )
        }
        chatRef.set(update, SetOptions.merge())
            .addOnFailureListener { e -> Log.e("ChatVM", "Не удалось сохранить черновик", e) }
    }

    private fun hasChatPermission(perm: String): Boolean {
        val uid = myUid ?: return false
        if (uid == chatOwnerId) return true
        return chatAdminPermissions[uid]?.get(perm) == true
    }

    val canPostInChat: Boolean
        get() = chatType != "CHANNEL" || hasChatPermission(AdminPermission.CAN_POST)

    val canSendMessageInChat: Boolean
        get() = canPostInChat && !isDirectMessageBlocked

    var partnerName by mutableStateOf("Загрузка...")
        private set


    var partnerAvatarUrl by mutableStateOf<String?>(null)
        private set

    var partnerEmoji by mutableStateOf<String?>(null)
        private set





    var pinnedMessages by mutableStateOf<List<Message>>(emptyList())
        private set

    private var legacyPinnedId: String? = null
    private var legacyPinnedText: String? = null
    private var pinnedFromSub: List<Message> = emptyList()

    private fun recomputePinnedMessages() {
        pinnedMessages = pinnedFromSub.ifEmpty {
            val id = legacyPinnedId
            val text = legacyPinnedText
            if (!id.isNullOrBlank() && !text.isNullOrBlank()) {
                listOf(Message(id = id, text = text, senderName = ""))
            } else emptyList()
        }
    }

    var chatTheme by mutableStateOf<String?>(null)
        private set




    var chatDisappearingTimerSec by mutableStateOf(0L)
        private set

    private var soundPool: SoundPool? = null
    private var messageSentSoundId: Int = 0
    private var messageReceivedSoundId: Int = 0

    private var messagesListener: ListenerRegistration? = null
    private var userListener: ListenerRegistration? = null
    private var contactOverridesListener: ListenerRegistration? = null
    private var chatDocListener: ListenerRegistration? = null
    private var pinnedMessagesListener: ListenerRegistration? = null




    private var currentChatId: String? = null
    private var listeningUid: String? = null






    private val teardown: () -> Unit = { stopAllListeners() }



    private var userListenerChatId: String? = null
    private var partnerProfileName: String = ""
    private var partnerProfileAvatarUrl: String? = null
    private var partnerProfileUsesCustomAvatar: Boolean = true
    private var partnerContactFirstName: String = ""
    private var partnerContactLastName: String = ""
    private var partnerContactLegacyName: String = ""
    private var partnerContactDeviceName: String = ""
    private var partnerPersonalAvatarUrl: String = ""
    private val typingStateByChat = mutableMapOf<String, Boolean>()

    private fun applyPartnerContactOverrides() {
        val localName = listOf(partnerContactFirstName.trim(), partnerContactLastName.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { partnerContactLegacyName.trim() }
            .ifBlank { partnerContactDeviceName.trim() }
        partnerName = localName.ifBlank { partnerProfileName.ifBlank { "User" } }
        partnerAvatarUrl = partnerPersonalAvatarUrl.takeIf { it.isNotBlank() } ?: partnerProfileAvatarUrl
        partnerUseCustomAvatar = if (partnerPersonalAvatarUrl.isNotBlank()) true else partnerProfileUsesCustomAvatar
    }

    var partnerUseCustomAvatar by mutableStateOf(true)
        private set

    var partnerProfileIcon by mutableStateOf("face")
        private set

    var partnerProfileGlow by mutableStateOf("purple")
        private set

    var partnerIsPremium by mutableStateOf(false)
        private set

    var partnerVerifiedIcon by mutableStateOf("verified")
        private set

    var partnerVerification by mutableStateOf(com.dan1eidtj.data.VerificationInfo())
        private set

    var partnerRank by mutableStateOf(com.dan1eidtj.data.Rank.USER)
        private set

    var partnerAvatarFrame by mutableStateOf("rainbow")
        private set

    var partnerNameColor by mutableStateOf("gold")
        private set

    var myIsPremium by mutableStateOf(false)
        private set

    var myNotMayasUntilMillis by mutableStateOf(0L)
        private set

    var myMessageStyle by mutableStateOf<String?>(null)
        private set

    var myEffectId by mutableStateOf<String?>(null)
        private set

    var myAnimationId by mutableStateOf<String?>(null)
        private set

    var myVerifiedIcon by mutableStateOf("verified")
        private set

    var myVerification by mutableStateOf(com.dan1eidtj.data.VerificationInfo())
        private set

    var myRank by mutableStateOf(com.dan1eidtj.data.Rank.USER)
        private set

    var isRecording by mutableStateOf(false)
        private set

    private var recordingJob: Job? = null
    var recordingDuration by mutableStateOf(0)
        private set

    var playingUrl by mutableStateOf<String?>(null)
        private set

    var isVoicePlaying by mutableStateOf(false)
        private set

    var voiceProgress by mutableStateOf(0f)
        private set

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var progressJob: Job? = null


    private var myProfileListener: ListenerRegistration? = null

    var searchResults by mutableStateOf<List<Message>>(emptyList())
        private set

    var isSearching by mutableStateOf(false)
        private set

    private var searchJob: Job? = null
    private var activeSearchQuery: String = ""
    private var activeSearchChatId: String? = null

    fun searchMessages(chatId: String, query: String) {
        searchJob?.cancel()
        val needle = query.trim()
        activeSearchQuery = needle
        activeSearchChatId = chatId
        if (needle.isEmpty()) {
            searchResults = emptyList()
            isSearching = false
            return
        }
        isSearching = true

        searchJob = viewModelScope.launch {
            delay(180)
            if (currentChatId != chatId || activeSearchChatId != chatId || activeSearchQuery != needle) {
                return@launch
            }

            val results = withContext(Dispatchers.Default) {
                messages.asSequence()
                    .filter { message -> message.text?.contains(needle, ignoreCase = true) == true }
                    .distinctBy { it.id }
                    .sortedByDescending { it.timestamp?.time ?: 0L }
                    .toList()
            }

            if (currentChatId == chatId && activeSearchChatId == chatId && activeSearchQuery == needle) {
                searchResults = results
                isSearching = false
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        activeSearchQuery = ""
        activeSearchChatId = null
        searchResults = emptyList()
        isSearching = false
    }


    fun resolveMention(username: String, onResult: (targetId: String?, isGroup: Boolean) -> Unit) {
        val clean = username.trim().lowercase().removePrefix("@")
        if (clean.isBlank()) {
            onResult(null, false)
            return
        }
        db.collection("users")
            .whereEqualTo("username", clean)
            .limit(1)
            .get()
            .addOnSuccessListener { users ->
                val userDoc = users.documents.firstOrNull()
                if (userDoc != null) {
                    onResult(userDoc.id, false)
                    return@addOnSuccessListener
                }
                db.collection("chats")
                    .whereEqualTo("username", clean)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { chats ->
                        val chatDoc = chats.documents.firstOrNull()
                        onResult(chatDoc?.id, chatDoc != null)
                    }
                    .addOnFailureListener { e ->
                        Log.e("ChatVM", "Не удалось найти чат по username", e)
                        onResult(null, false)
                    }
            }
            .addOnFailureListener { e ->
                Log.e("ChatVM", "Не удалось найти пользователя по username", e)
                onResult(null, false)
            }
    }

    fun playVoice(rawUrlOrKey: String) {
        if (playingUrl == rawUrlOrKey) {
            if (isVoicePlaying) {
                mediaPlayer?.pause()
                isVoicePlaying = false
                progressJob?.cancel()
            } else {
                mediaPlayer?.start()
                isVoicePlaying = true
                startProgressUpdate()
            }
            return
        }

        stopVoice()
        playingUrl = rawUrlOrKey

        viewModelScope.launch {




            val localFile = runCatching { MediaFileCache.obtain(getApplication(), rawUrlOrKey) }.getOrNull()

            if (localFile == null) {
                Log.e("ChatVM", "Не удалось получить голосовое: $rawUrlOrKey")
                playingUrl = null
                mediaLoadFailures++
                return@launch
            }

            if (playingUrl != rawUrlOrKey) return@launch

            mediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(localFile.absolutePath)
                setOnPreparedListener {
                    start()
                    isVoicePlaying = true
                    startProgressUpdate()
                }
                setOnCompletionListener {
                    stopVoice()
                }
                setOnErrorListener { _, _, _ ->
                    stopVoice()
                    true
                }
                prepareAsync()
            }
        }
    }

    private fun startProgressUpdate() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isVoicePlaying) {
                val duration = mediaPlayer?.duration ?: 1
                val current = mediaPlayer?.currentPosition ?: 0
                voiceProgress = current.toFloat() / duration
                delay(100)
            }
        }
    }

    fun stopVoice() {
        progressJob?.cancel()
        mediaPlayer?.release()
        mediaPlayer = null
        isVoicePlaying = false
        playingUrl = null
        voiceProgress = 0f
    }

    val myUid: String?
        get() = auth.currentUser?.uid


    private suspend fun addUserChatIndex(uid: String, chatId: String) {
        if (uid.isBlank() || chatId.isBlank()) return

        db.collection("userChats")
            .document(uid)
            .collection("chats")
            .document(chatId)
            .set(mapOf("chatId" to chatId), SetOptions.merge())
            .await()
    }

    private suspend fun removeUserChatIndex(uid: String, chatId: String) {
        if (uid.isBlank() || chatId.isBlank()) return

        db.collection("userChats")
            .document(uid)
            .collection("chats")
            .document(chatId)
            .delete()
            .await()
    }

    private var myName: String = "Вы"




    var mediaSendFailures by mutableStateOf(0)
        private set

    var mediaLoadFailures by mutableStateOf(0)
        private set

    var outbox by mutableStateOf<List<OutboxEntity>>(emptyList())
        private set

    val activeUploads: Int
        get() = outbox.count { it.state != OutboxEntity.STATE_FAILED }

    private var outboxJob: Job? = null

    private fun observeOutbox(chatId: String) {
        OutboxManager.start(getApplication())
        outboxJob?.cancel()
        outboxJob = viewModelScope.launch {
            OutboxStore(getApplication()).observe(chatId).collect { outbox = it }
        }
    }

    fun retryOutbox(chatId: String) {
        viewModelScope.launch(Dispatchers.IO) { OutboxManager.retryFailed(getApplication(), chatId) }
    }

    fun cancelOutbox(id: String) {
        viewModelScope.launch(Dispatchers.IO) { OutboxManager.cancel(getApplication(), id) }
    }

    private fun equippedMessageEffect(): String? = when (myEffectId) {
        "confetti" -> MessageEffect.CONFETTI
        "hearts" -> MessageEffect.HEART
        "snow" -> MessageEffect.SNOW
        "fireworks" -> MessageEffect.FIREWORKS
        "sparkles" -> MessageEffect.SPARKLES
        else -> null
    }

    private fun baseMessageFields(replyText: String?, replyName: String?): MutableMap<String, Any?> {
        val fields = mutableMapOf<String, Any?>(
            "senderName" to myName,
            "isPremium" to myIsPremium,
            "messageStyle" to myMessageStyle
        )
        myAnimationId?.let { fields["animationId"] = it }
        equippedMessageEffect()?.let { fields["messageEffect"] = it }
        if (replyText != null && replyName != null) {
            fields["replyToText"] = replyText
            fields["replyToName"] = replyName
        }
        return fields
    }

    private suspend fun enqueueOutbox(
        chatId: String,
        kind: String,
        files: List<OutboxManager.SourceFile>,
        target: String,
        fields: Map<String, Any?>,
        preview: String,
        caption: String?,
        durationSec: Int
    ) {
        val partner = partnerUid
        val group = isGroupChat
        try {
            val chatSnapshot = withContext(Dispatchers.IO) {


                db.collection("chats").document(chatId)
                    .get(com.google.firebase.firestore.Source.SERVER).await()
            }
            val chatFields = chatSnapshot.data ?: emptyMap()
            val mode = ChatEncryptionMode.fromFirestore(chatFields)
            check(ChatEncryptionPolicy.allowsLegacyWriteForChat(mode, chatSnapshot.getString("type"))) {
                "unsupported_chat_encryption"
            }
            OutboxManager.enqueue(
                getApplication(),
                OutboxManager.Spec(chatId, kind, files, target, fields, preview, caption, durationSec, partner, group)
            )
            withContext(Dispatchers.Main) { playSound(messageSentSoundId) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ChatVM", "Не удалось поставить сообщение в очередь", e)
            files.forEach { it.file.delete() }
            mediaSendFailures++
        }
    }

    suspend fun resolveDownloadUrl(key: String): String? = B2MediaClient.resolveDownloadUrl(key)






    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val uid = firebaseAuth.currentUser?.uid
        if (uid != listeningUid) {
            stopAllListeners()
            typingStateByChat.clear()
            blockedUserIds = emptySet()
            if (uid != null) {
                listeningUid = uid
                attachMyProfileListener(uid)
                currentChatId?.let { observeChat(it) }
            }
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
        FirestoreListenerCoordinator.register(teardown, persistent = true)
        myUid?.let { uid ->
            listeningUid = uid
            attachMyProfileListener(uid)
        }
    }

    private fun attachMyProfileListener(uid: String) {
        myProfileListener?.remove()
        myProfileListener = db.collection("users").document(uid)
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.e("ChatVM", "Ошибка снапшота своего профиля", error)
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    myName = doc.getString("name") ?: doc.getString("username") ?: "Вы"
                    blockedUserIds = (doc.get("blocked") as? List<*>)
                        ?.mapNotNull { it as? String }
                        ?.toSet()
                        ?: emptySet()
                    myIsPremium = doc.getBoolean("isPremium") ?: false
                    myNotMayasUntilMillis = doc.getTimestamp("notMayasUntil")?.toDate()?.time ?: 0L
                    myVerifiedIcon = doc.getString("verifiedIcon") ?: "verified"
                    myVerification = com.dan1eidtj.data.VerificationInfo.fromMap(doc.data)
                    myRank = com.dan1eidtj.data.Rank.fromMap(doc.data)
                    myMessageStyle = doc.getString("messageStyle")
                    myEffectId = doc.getString("effectId")
                    myAnimationId = doc.getString("animationId")
                } else {
                    blockedUserIds = emptySet()
                    myIsPremium = false
                    myNotMayasUntilMillis = 0L
                }
            }
    }

    private fun stopAllListeners() {
        messagesListener?.remove(); messagesListener = null
        legacyMessagesSnapshot = emptyList()
        chatDocListener?.remove(); chatDocListener = null
        pinnedMessagesListener?.remove(); pinnedMessagesListener = null
        userListener?.remove(); userListener = null
        contactOverridesListener?.remove(); contactOverridesListener = null
        userListenerChatId = null
        partnerProfileName = ""
        partnerProfileAvatarUrl = null
        partnerContactFirstName = ""
        partnerContactLastName = ""
        partnerContactLegacyName = ""
        partnerContactDeviceName = ""
        partnerPersonalAvatarUrl = ""
        partnerHasBlockedMe = false
        myProfileListener?.remove(); myProfileListener = null
        listeningUid = null
    }

    fun initSoundPool(context: Context) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(5)
            .setAudioAttributes(audioAttributes)
            .build()
    }

    private fun playSound(soundId: Int) {
        if (soundId != 0) {
            soundPool?.play(soundId, 1f, 1f, 1, 0, 1f)
        }
    }

    class EffectReplayEvent(
        val id: String,
        val messageId: String,
        val effect: String,
        val byUid: String
    )

    var effectReplayEvent by mutableStateOf<EffectReplayEvent?>(null)
        private set

    var messagesLoaded by mutableStateOf(false)
        private set

    private var effectReplayBaselineSet = false
    private var lastHandledReplayId: String? = null
    private var lastReplaySentAt = 0L

    private fun handleEffectReplay(doc: com.google.firebase.firestore.DocumentSnapshot) {
        val map = doc.get("effectReplay") as? Map<*, *>
        val id = map?.get("id") as? String
        if (!effectReplayBaselineSet) {
            effectReplayBaselineSet = true
            lastHandledReplayId = id
            return
        }
        if (map == null || id == null || id == lastHandledReplayId) return
        lastHandledReplayId = id

        val by = map["by"] as? String ?: return
        if (by == myUid) return
        val effect = map["effect"] as? String ?: return
        if (!MessageEffects.isValid(effect)) return
        val messageId = map["messageId"] as? String ?: ""
        val atMs = (map["at"] as? com.google.firebase.Timestamp)?.toDate()?.time
        if (atMs != null && System.currentTimeMillis() - atMs > EFFECT_REPLAY_FRESH_MS) return

        effectReplayEvent = EffectReplayEvent(id, messageId, effect, by)
    }

    fun consumeEffectReplay(id: String) {
        if (effectReplayEvent?.id == id) effectReplayEvent = null
    }

    fun replayMessageEffect(chatId: String, message: Message) {
        val uid = myUid ?: return
        val effect = message.messageEffect
        if (!MessageEffects.isValid(effect)) return
        val now = System.currentTimeMillis()
        if (now - lastReplaySentAt < EFFECT_REPLAY_MIN_INTERVAL_MS) return
        lastReplaySentAt = now

        val eventId = java.util.UUID.randomUUID().toString()
        lastHandledReplayId = eventId
        db.collection("chats").document(chatId).update(
            "effectReplay",
            mapOf(
                "id" to eventId,
                "messageId" to message.id,
                "effect" to effect,
                "by" to uid,
                "at" to FieldValue.serverTimestamp()
            )
        ).addOnFailureListener { e -> Log.e("ChatVM", "Не удалось отправить повтор эффекта", e) }
    }

    private var persistMessagesJob: Job? = null
    private val readReceiptInFlight = mutableSetOf<String>()
    private val viewedReceiptInFlight = mutableSetOf<String>()

    private fun persistMessages(chatId: String, list: List<Message>) {
        persistMessagesJob?.cancel()
        persistMessagesJob = viewModelScope.launch(Dispatchers.IO) {
            delay(500)
            val entities = list
                .takeLast(MESSAGE_CACHE_LIMIT)
                .map { message -> MessageCache.toEntity(chatId, message) }
            repository.persistMessages(chatId, entities)
        }
    }




    private var messageWindow = MESSAGE_PAGE_SIZE
    private var hasMoreMessages = true
    private var isLoadingOlderMessages = false

    private fun rebuildCombinedMessages(chatId: String) {
        if (currentChatId != chatId) return
        val merged = legacyMessagesSnapshot
            .distinctBy { it.id }
            .sortedWith(compareBy<Message> { it.timestamp?.time ?: 0L }.thenBy { it.id })
        messages = merged
        val confirmedIds = merged.asSequence().map { it.id }.toHashSet()
        pendingMessages = pendingMessages.filterNot { it.id in confirmedIds }
        messagesLoaded = true
    }











    private fun cloudPayloadString(payload: kotlinx.serialization.json.JsonObject, key: String): String? =
        runCatching { payload[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun cloudPayloadLong(payload: kotlinx.serialization.json.JsonObject, key: String): Long =
        runCatching { payload[key]?.jsonPrimitive?.longOrNull ?: 0L }.getOrDefault(0L)

    private fun cloudPayloadStrings(payload: kotlinx.serialization.json.JsonObject, key: String): List<String> =
        runCatching { payload[key]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList() }
            .getOrDefault(emptyList())

    private fun applyCloudPayload(message: Message, payload: kotlinx.serialization.json.JsonObject): Message = message.copy(
        text = cloudPayloadString(payload, "text"),
        type = cloudPayloadString(payload, "type") ?: message.type,
        replyToText = cloudPayloadString(payload, "replyToText"),
        replyToName = cloudPayloadString(payload, "replyToName"),
        messageStyle = cloudPayloadString(payload, "messageStyle"),
        messageEffect = cloudPayloadString(payload, "messageEffect"),
        animationId = cloudPayloadString(payload, "animationId"),
        forwardedFromName = cloudPayloadString(payload, "forwardedFromName"),
        mediaUrl = cloudPayloadString(payload, "mediaUrl"),
        mediaUrls = cloudPayloadStrings(payload, "mediaUrls"),
        mediaTypes = cloudPayloadStrings(payload, "mediaTypes"),
        mediaKey = cloudPayloadString(payload, "mediaKey"),
        voiceUrl = cloudPayloadString(payload, "voiceUrl"),
        voiceKey = cloudPayloadString(payload, "voiceKey"),
        voiceDuration = cloudPayloadLong(payload, "voiceDuration").toInt(),
        circleVideoUrl = cloudPayloadString(payload, "circleVideoUrl"),
        circleVideoDuration = cloudPayloadLong(payload, "circleVideoDuration").toInt(),
        systemAction = cloudPayloadString(payload, "systemAction"),
        systemRefMessageId = cloudPayloadString(payload, "systemRefMessageId"),
        callType = cloudPayloadString(payload, "callType"),
        callStatus = cloudPayloadString(payload, "callStatus"),
        callDurationSec = cloudPayloadLong(payload, "callDurationSec").toInt(),
        ttlSeconds = cloudPayloadLong(payload, "ttlSeconds"),
        isPremium = runCatching { payload["isPremium"]?.jsonPrimitive?.booleanOrNull ?: message.isPremium }.getOrDefault(message.isPremium),
        isSilent = runCatching { payload["isSilent"]?.jsonPrimitive?.booleanOrNull ?: message.isSilent }.getOrDefault(message.isSilent)
    )

    private fun startMessagesListener(chatId: String, uid: String) {
        messagesListener?.remove()
        messagesListener = db.collection("chats/$chatId/messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(messageWindow.toLong())
            .addSnapshotListener { snap, error ->
                if (currentChatId != chatId) return@addSnapshotListener
                if (error != null) {
                    Log.e("ChatVM", "Ошибка снапшота сообщений", error)
                    return@addSnapshotListener
                }
                if (snap != null) {
                    val cloudDocs = snap.documents
                    viewModelScope.launch {
                        try {
                            val cloudIds = cloudDocs.filter { it.getLong("cloudEncryptionVersion") != null }.map { it.id }
                            var decryptFailed = false

                            val fingerprints = cloudDocs.filter { it.getLong("cloudEncryptionVersion") != null }
                                .associate { it.id to it.getString("cloudIv").orEmpty() }
                            var missing = fingerprints.filter { (id, iv) -> RealtimeCache.get(chatId, id, iv) == null }
                            if (RealtimeClient.connected && missing.size in 1..3) {
                                RealtimeCache.await(chatId, missing, 350)
                                missing = missing.filter { (id, iv) -> RealtimeCache.get(chatId, id, iv) == null }
                            }
                            val stale = missing.keys.toList()
                            try {
                                if (stale.isNotEmpty()) {
                                    val fresh = withContext(Dispatchers.IO) {
                                        BackendApi.decryptCloudChatMessages(chatId, stale)
                                    }
                                    fresh.forEach { (id, payload) ->
                                        fingerprints[id]?.let { RealtimeCache.put(chatId, id, it, payload) }
                                    }
                                }
                            } catch (e: java.io.IOException) {

                                decryptFailed = true
                            }
                            val decoded = fingerprints.mapNotNull { (id, iv) ->
                                RealtimeCache.get(chatId, id, iv)?.let { id to it }
                            }.toMap()
                            if (currentChatId != chatId) return@launch
                            val list = cloudDocs.mapNotNull { doc ->
                                val base = doc.toObject(Message::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                    ?.copy(id = doc.id) ?: return@mapNotNull null
                                if (decryptFailed && doc.id in fingerprints && doc.id !in decoded) {
                                    return@mapNotNull legacyMessagesSnapshot.firstOrNull { it.id == doc.id }
                                }
                                val restored = decoded[doc.id]?.let { applyCloudPayload(base, it) } ?: base
                                restored.copy(status = if (restored.readBy.size > 1) 2 else 1)
                            }
                            val newestIncoming = list.lastOrNull()
                            if (messages.isNotEmpty() && newestIncoming != null && newestIncoming.senderId != uid &&
                                messages.none { it.id == newestIncoming.id }) playSound(messageReceivedSoundId)
                            hasMoreMessages = list.size >= messageWindow
                            isLoadingOlderMessages = false
                            legacyMessagesSnapshot = list
                            rebuildCombinedMessages(chatId)

                            if (!decryptFailed) persistMessages(chatId, list)
                            if (activeSearchChatId == chatId && activeSearchQuery.isNotBlank()) searchMessages(chatId, activeSearchQuery)
                            if (chatType == "CHANNEL") markAsViewed(chatId, list, uid) else markAsRead(chatId, list, uid)
                        } catch (e: Exception) {
                            Log.e("ChatVM", "Не удалось расшифровать Cloud Chat историю", e)
                        }
                    }
                    return@addSnapshotListener
                }
            }
    }

    fun loadOlderMessages(chatId: String) {
        val uid = myUid ?: return
        if (currentChatId != chatId || !hasMoreMessages || isLoadingOlderMessages) return
        isLoadingOlderMessages = true
        messageWindow += MESSAGE_PAGE_SIZE
        startMessagesListener(chatId, uid)
    }

    fun observeChat(chatId: String) {
        val uid = myUid ?: return
        if (currentChatId != chatId) {
            clearSearch()
            draftAppliedForChatId = null
            draftSaveJob?.cancel()
            userListener?.remove()
            userListener = null
            contactOverridesListener?.remove()
            contactOverridesListener = null
            userListenerChatId = null
        }
        if (currentChatId != chatId) {
            isPublicChannel = false
            commentsEnabled = false
            discussionInviteCode = ""
            chatType = "DIRECT"
            currentEncryptionMode = ChatEncryptionMode.UNSUPPORTED
            signalChatResetRequired = false
            legacyMessagesSnapshot = emptyList()
            effectReplayBaselineSet = false
            lastHandledReplayId = null
            effectReplayEvent = null
            messagesLoaded = false
            messages = emptyList()
            pendingMessages = emptyList()
            messageWindow = MESSAGE_PAGE_SIZE
            hasMoreMessages = true
            isLoadingOlderMessages = false
        }
        currentChatId = chatId
        observeOutbox(chatId)

        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { repository.loadCachedMessages(chatId, MESSAGE_CACHE_LIMIT) }
                .mapNotNull { MessageCache.fromEntity(it) }
            if (cached.isNotEmpty() && !messagesLoaded && messages.isEmpty() && currentChatId == chatId) {
                messages = cached
            }
        }

        startMessagesListener(chatId, uid)

        pinnedMessagesListener?.remove()
        pinnedMessagesListener = db.collection("chats").document(chatId)
            .collection("pinnedMessages")
            .orderBy("pinnedAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    Log.e("ChatVM", "Ошибка снапшота закреплённых сообщений", error)
                    return@addSnapshotListener
                }
                pinnedFromSub = snap?.documents?.mapNotNull { doc ->
                    val msgId = doc.getString("messageId") ?: doc.id
                    Message(
                        id = msgId,
                        senderName = doc.getString("senderName") ?: "",
                        text = doc.getString("text"),
                        mediaUrl = doc.getString("mediaUrl"),
                        mediaUrls = (doc.get("mediaUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                        circleVideoUrl = doc.getString("circleVideoUrl"),
                        circleVideoDuration = (doc.getLong("circleVideoDuration") ?: 0L).toInt(),
                        type = doc.getString("type") ?: MessageType.TEXT
                    )
                } ?: emptyList()
                recomputePinnedMessages()
            }

        chatDocListener?.remove()
        chatDocListener = db.collection("chats").document(chatId)
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.e("ChatVM", "Ошибка снапшота чата", error)
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    val detectedMode = ChatEncryptionMode.fromFirestore(doc.data ?: emptyMap())
                    val modeChanged = currentEncryptionMode != detectedMode
                    currentEncryptionMode = detectedMode
                    signalChatResetRequired = ChatEncryptionMode.hasSignalMetadata(doc.data ?: emptyMap())
                    if (detectedMode != ChatEncryptionMode.LEGACY) {
                        draftSaveJob?.cancel()
                        draftText = null
                        draftAppliedForChatId = chatId
                        if (modeChanged) {
                            viewModelScope.launch(Dispatchers.IO) { repository.clearDraftLocally(chatId) }
                        }
                    }
                    handleEffectReplay(doc)
                    legacyPinnedId = doc.getString("pinnedMessageId")
                    legacyPinnedText = doc.getString("pinnedMessage")
                    recomputePinnedMessages()
                    chatTheme = doc.getString("theme")
                    chatDisappearingTimerSec = doc.getLong("disappearingTimerSec") ?: 0L

                    val type = doc.getString("type") ?: "DIRECT"
                    if (draftAppliedForChatId != chatId) {
                        draftText = if (detectedMode == ChatEncryptionMode.LEGACY) {
                            doc.getString("draft_$uid")
                        } else {
                            null
                        }
                        draftAppliedForChatId = chatId
                    }

                    val isGroupField = doc.getBoolean("isGroup") ?: false
                    isGroupChat = type == "GROUP" || type == "CHANNEL" || isGroupField
                    chatType = type
                    commentsEnabled = type == "CHANNEL" && (doc.getBoolean("commentsEnabled") ?: false)
                    discussionInviteCode = if (type == "CHANNEL") doc.getString("discussionInviteCode").orEmpty() else ""
                    isPublicChannel = type == "CHANNEL" && (doc.getBoolean("isPublic") ?: false)
                    @Suppress("UNCHECKED_CAST")
                    chatAdmins = (doc.get("admins") as? List<*>)?.map { it.toString() } ?: emptyList()
                    chatOwnerId = doc.getString("ownerId")

                    @Suppress("UNCHECKED_CAST")
                    chatAdminPermissions = (doc.get("adminPermissions") as? Map<String, Map<String, Boolean>>) ?: emptyMap()

                    if (isGroupChat) {
                        partnerName = doc.getString("title") ?: doc.getString("groupName") ?: "Группа"
                        partnerAvatarUrl = doc.getString("groupAvatar") ?: doc.getString("groupAvatarUrl")
                        partnerUseCustomAvatar = !partnerAvatarUrl.isNullOrBlank()
                        partnerEmoji = doc.getString("emoji") ?: if (type == "CHANNEL") "📢" else "👥"
                        partnerProfileIcon = doc.getString("profileIcon") ?: "default"
                        partnerProfileGlow = doc.getString("profileGlow") ?: "purple"
                        partnerNameColor = doc.getString("nameColor") ?: "gold"

                        val members = (doc.get("participants") as? List<*>) ?: (doc.get("members") as? List<*>)
                        val membersCount = members?.size ?: 0
                        lastSeenText = if (type == "CHANNEL") "${formatCompactCount(membersCount)} подписчиков"
                        else "${formatCompactCount(membersCount)} участников"
                        typingText = ""
                    } else {
                        setupDirectChatListener(chatId, uid)
                    }
                } else {
                    isGroupChat = false
                    setupDirectChatListener(chatId, uid)
                }
            }
    }

    private fun setupDirectChatListener(chatId: String, uid: String) {
        val targetUid = chatId.split("_").firstOrNull { it != uid }
        partnerUid = targetUid ?: ""


        if (targetUid != null && userListenerChatId != chatId) {
            partnerHasBlockedMe = false
            userListener?.remove()
            contactOverridesListener?.remove()
            partnerProfileName = ""
            partnerProfileAvatarUrl = null
            partnerProfileUsesCustomAvatar = true
            partnerContactFirstName = ""
            partnerContactLastName = ""
            partnerContactLegacyName = ""
            partnerContactDeviceName = ""
            partnerPersonalAvatarUrl = ""
            userListenerChatId = chatId

            contactOverridesListener = db.collection("users").document(uid)
                .collection("private").document("savedContacts")
                .addSnapshotListener { savedDoc, savedError ->
                    if (savedError != null) {
                        Log.w("ChatVM", "Не удалось получить локальные данные контакта", savedError)
                        return@addSnapshotListener
                    }
                    val contacts = savedDoc?.get("contacts") as? Map<*, *>
                    val contact = contacts?.get(targetUid) as? Map<*, *>
                    partnerContactFirstName = contact?.get("customFirstName") as? String ?: ""
                    partnerContactLastName = contact?.get("customLastName") as? String ?: ""
                    partnerContactLegacyName = contact?.get("customName") as? String ?: ""
                    partnerContactDeviceName = contact?.get("deviceName") as? String ?: ""
                    partnerPersonalAvatarUrl = contact?.get("personalAvatarUrl") as? String ?: ""
                    applyPartnerContactOverrides()
                }

            userListener = db.collection("users").document(targetUid)
                .addSnapshotListener { doc, error ->
                    if (error != null) {
                        Log.e("ChatVM", "Ошибка снапшота партнёра", error)
                        return@addSnapshotListener
                    }
                    if (doc != null && doc.exists() && !isGroupChat) {
                        val partnerBlocked = doc.get("blocked") as? List<*>
                        partnerHasBlockedMe = partnerBlocked?.contains(uid) == true



                        val lastSeenMode = doc.getString("privacy_last_seen") ?: "all"
                        val hiddenLastSeenFrom = (doc.get("privacy_last_seen_hidden_from") as? List<*>)
                            ?.filterIsInstance<String>()?.toSet().orEmpty()
                        val lastSeenAllowed = when (lastSeenMode) {
                            "custom" -> uid !in hiddenLastSeenFrom
                            "all" -> true
                            else -> false
                        }
                        val photoAllowed = (doc.getString("privacy_photo") ?: "all") == "all"

                        val lastSeen = if (lastSeenAllowed) doc.getTimestamp("lastSeen") else null
                        lastSeenText = if (lastSeenAllowed) formatLastSeen(lastSeen) else "был(а) недавно"

                        val typingMap = doc.get("typing") as? Map<*, *>
                        val isTypingInThisChat = typingMap?.get(chatId) == true

                        typingText = if (isTypingInThisChat) "печатает..." else ""
                        partnerProfileName = doc.getString("name") ?: doc.getString("username") ?: "User"
                        partnerProfileAvatarUrl = if (photoAllowed) doc.getString("avatarUrl") else null
                        partnerProfileUsesCustomAvatar = if (photoAllowed) doc.getBoolean("useCustomAvatar") ?: true else false
                        applyPartnerContactOverrides()
                        partnerEmoji = doc.getString("emojiStatus")
                        partnerProfileIcon = doc.getString("profileIcon") ?: "face"
                        partnerProfileGlow = doc.getString("profileGlow") ?: "purple"
                        partnerIsPremium = doc.getBoolean("isPremium") ?: false
                        partnerVerifiedIcon = doc.getString("verifiedIcon") ?: "verified"
                        partnerVerification = com.dan1eidtj.data.VerificationInfo.fromMap(doc.data)
                        partnerRank = com.dan1eidtj.data.Rank.fromMap(doc.data)
                        partnerAvatarFrame = doc.getString("avatarFrame") ?: "rainbow"



                        partnerNameColor = doc.getString("nameColor") ?: "gold"
                    } else if (doc == null || !doc.exists()) {
                        partnerHasBlockedMe = false
                    }
                }
        }
        if (targetUid == null) partnerHasBlockedMe = false
    }

    fun clearUnreadCount(chatId: String) {
        val uid = myUid ?: return
        db.collection("chats").document(chatId).update("unreadCount_$uid", 0)
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка сброса счётчика", e) }
    }

    private fun incrementUnreadCount(chatId: String, receiverUid: String) {
        db.collection("chats").document(chatId)
            .update("unreadCount_$receiverUid", FieldValue.increment(1))
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка инкремента счётчика", e) }
    }

    fun sendMessage(
        chatId: String,
        text: String,
        replyText: String?,
        replyName: String?,
        timerOverrideSec: Long? = null,
        silent: Boolean = false,
        effect: String? = null,
        scheduledFor: Date? = null,
        onSuccess: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (text.isBlank()) return
        if (isDirectMessageBlocked) {
            onError?.invoke("blocked")
            return
        }
        if (!canPostInChat) {
            onError?.invoke("forbidden")
            return
        }
        val sendingUid = myUid ?: run {
            onError?.invoke("not_authenticated")
            return
        }


        val previousSend = sendTail
        val currentSend = kotlinx.coroutines.CompletableDeferred<Unit>()
        sendTail = currentSend

        viewModelScope.launch(NonCancellable + Dispatchers.Main) {
            try {
                if (auth.currentUser?.uid != sendingUid) {
                    throw IllegalStateException("not_authenticated")
                }
                val chatSnapshot = withContext(Dispatchers.IO) {
                    db.collection("chats").document(chatId).getServerOrCache()
                }
                if (!chatSnapshot.exists()) throw IllegalStateException("chat_not_found")
                when (ChatEncryptionMode.fromFirestore(chatSnapshot.data ?: emptyMap())) {
                    ChatEncryptionMode.LEGACY -> {
                        sendLegacyMessage(
                            chatId = chatId,
                            text = text,
                            replyText = replyText,
                            replyName = replyName,
                            expectedSenderUid = sendingUid,
                            timerOverrideSec = timerOverrideSec,
                            silent = silent,
                            effect = effect,
                            scheduledFor = scheduledFor,
                            onSuccess = onSuccess,
                            onError = onError,
                            previousSend = previousSend,
                            currentSend = currentSend
                        )
                    }
                    ChatEncryptionMode.UNSUPPORTED -> throw IllegalStateException("unsupported_chat_encryption")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentSend.complete(Unit)
                persistDraft(chatId, sendingUid, text)
                Log.e("ChatVM", "Не удалось отправить сообщение с учётом режима шифрования", e)
                onError?.invoke(e.message?.takeIf { it in setOf(
                    "blocked", "forbidden", "not_authenticated", "chat_not_found",
                    "unsupported_chat_encryption"
                ) } ?: "send_failed")
            }
        }
    }



    private fun sendLegacyMessage(
        chatId: String,
        text: String,
        replyText: String?,
        replyName: String?,
        expectedSenderUid: String,
        timerOverrideSec: Long? = null,

        silent: Boolean = false,

        effect: String? = null,

        scheduledFor: Date? = null,
        onSuccess: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null,
        previousSend: kotlinx.coroutines.Deferred<Unit>?,
        currentSend: kotlinx.coroutines.CompletableDeferred<Unit>
    ) {
        fun reject(reason: String) {
            currentSend.complete(Unit)
            persistDraft(chatId, expectedSenderUid, text)
            onError?.invoke(reason)
        }
        if (text.isBlank()) {
            currentSend.complete(Unit)
            return
        }
        if (isDirectMessageBlocked) {
            reject("blocked")
            return
        }
        if (!canPostInChat) {
            reject("forbidden")
            return
        }
        val originalText = text
        @Suppress("NAME_SHADOWING")
        val text = com.dan1eidtj.data.plugins.PluginManager.transformOutgoingText(text)

        val uid = expectedSenderUid
        if (uid.isBlank() || auth.currentUser?.uid != uid) {
            reject("not_authenticated")
            return
        }
        val sendingIsGroupChat = isGroupChat
        val sendingPartnerUid = partnerUid
        val isScheduled = scheduledFor != null && scheduledFor.after(Date())
        val effectiveTimerSec = timerOverrideSec ?: chatDisappearingTimerSec

        val messageData = mutableMapOf<String, Any?>(
            "text" to text,
            "senderId" to uid,
            "senderName" to myName,
            "readBy" to listOf(uid),
            "isPremium" to myIsPremium,
            "messageStyle" to myMessageStyle,
            "isSilent" to silent
        )
        myAnimationId?.let { messageData["animationId"] = it }
        val effectiveEffect = effect ?: equippedMessageEffect()
        if (effectiveEffect != null && MessageEffects.registry.containsKey(effectiveEffect)) {
            messageData["messageEffect"] = effectiveEffect
        }

        if (isScheduled) {



            messageData["timestamp"] = scheduledFor
            messageData["scheduledFor"] = scheduledFor
            messageData["messageState"] = MessageState.SCHEDULED
        } else {
            messageData["timestamp"] = FieldValue.serverTimestamp()
            messageData["messageState"] = MessageState.SENT

            if (effectiveTimerSec > 0) {
                messageData["ttlSeconds"] = effectiveTimerSec
                messageData["expireAt"] = Date(System.currentTimeMillis() + effectiveTimerSec * 1000)
            }
        }

        if (replyText != null && replyName != null) {
            messageData["replyToText"] = replyText
            messageData["replyToName"] = replyName
        }

        val chatRef = db.collection("chats").document(chatId)
        val msgRef = chatRef.collection("messages").document()
        val optimisticExpireAt = if (!isScheduled && effectiveTimerSec > 0) {
            Date(System.currentTimeMillis() + effectiveTimerSec * 1000)
        } else null
        val optimisticMessage = Message(
            id = msgRef.id,
            senderId = uid,
            senderName = myName,
            text = text,
            timestamp = scheduledFor?.takeIf { isScheduled } ?: Date(),
            readBy = listOf(uid),
            replyToText = replyText,
            replyToName = replyName,
            isPremium = myIsPremium,
            messageStyle = myMessageStyle,
            messageEffect = effectiveEffect?.takeIf { MessageEffects.registry.containsKey(it) },
            animationId = myAnimationId,
            status = 0,
            ttlSeconds = if (!isScheduled) effectiveTimerSec else 0L,
            expireAt = optimisticExpireAt,
            isSilent = silent,
            scheduledFor = scheduledFor?.takeIf { isScheduled },
            messageState = if (isScheduled) MessageState.SCHEDULED else MessageState.SENT
        )
        if (currentChatId == chatId) {
            pendingMessages = pendingMessages.filterNot { it.id == msgRef.id } + optimisticMessage
        }
        val cloudPayload = messageData.filterKeys { key -> key !in setOf(
            "senderId", "senderName", "readBy", "timestamp", "messageState", "expireAt"
        ) }.toMutableMap()
        cloudPayload["type"] = MessageType.TEXT

        if (com.dan1eidtj.mayas.net.ServerRouter.emergencySendActive && !isScheduled && effectiveTimerSec <= 0) {
            val direct = messageData + mapOf("type" to MessageType.TEXT, "unprotected" to true)

            db.runTransaction { tx ->
                tx.set(msgRef, direct)
                null
            }.addOnCompleteListener { task ->
                currentSend.complete(Unit)
                removePendingMessage(chatId, msgRef.id)
                if (task.isSuccessful) {
                    onSuccess?.invoke()
                } else {
                    Log.e("ChatVM", "Аварийная отправка отклонена", task.exception)
                    persistDraft(chatId, uid, originalText)
                    onError?.invoke("send_failed")
                }
            }
            return
        }
        viewModelScope.launch(NonCancellable + Dispatchers.IO) {
            try {
                try {
                    previousSend?.await()
                    BackendApi.sendCloudChatMessage(chatId, msgRef.id, cloudPayload)
                } finally {
                    currentSend.complete(Unit)
                }
                if (currentChatId == chatId) withContext(Dispatchers.Main) {
                    pendingMessages = pendingMessages.filterNot { it.id == msgRef.id }
                }
                if (!isScheduled) {
                    runCatching { BackendApi.recordMessageSent(chatId, msgRef.id) }
                        .onFailure { Log.w("ChatVM", "Не удалось записать серверную статистику сообщения", it) }
                    if (!sendingIsGroupChat && sendingPartnerUid.isNotBlank()) {
                        sendPushNotification(chatId, uid, sendingPartnerUid, "Новое сообщение", silent, messageId = msgRef.id)
                    } else if (sendingIsGroupChat) {
                        sendChatFanOutPush(chatId, "Новое сообщение", silent, msgRef.id)
                    }
                    withContext(Dispatchers.Main) { playSound(messageSentSoundId) }
                }
                withContext(Dispatchers.Main) { onSuccess?.invoke() }
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    removePendingMessage(chatId, msgRef.id)
                    persistDraft(chatId, uid, originalText)
                }
                Log.e("ChatVM", "Ошибка отправки Cloud Chat", error)
                withContext(Dispatchers.Main) { onError?.invoke("send_failed") }
            }
        }

    }

    private fun sendChatFanOutPush(chatId: String, messageText: String, silent: Boolean, messageId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                BackendApi.notifyChat(chatId = chatId, text = "Новое сообщение", silent = silent, messageId = messageId)
            } catch (e: Exception) {
                Log.e("ChatVM", "Chat fan-out push failed", e)
            }
        }
    }


    fun cancelScheduledMessage(chatId: String, messageId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { BackendApi.deleteCloudChatMessage(chatId, messageId) }
                .onFailure { Log.e("ChatVM", "Не удалось отменить отложенное сообщение через Cloud Chat", it) }
        }
    }










    fun setDisappearingTimer(chatId: String, seconds: Long) {
        db.collection("chats").document(chatId)
            .update("disappearingTimerSec", seconds)
            .addOnSuccessListener {
                chatDisappearingTimerSec = seconds
                val text = if (seconds <= 0) "Таймер исчезающих сообщений отключён"
                else "Таймер исчезающих сообщений: ${formatTimerDuration(seconds)}"
                postSystemMessage(db, chatId, text, SystemAction.DISAPPEARING_TIMER_CHANGED)
            }
            .addOnFailureListener { e -> Log.e("ChatVM", "Не удалось установить таймер чата", e) }
    }

    fun sendMediaMessage(
        chatId: String,
        text: String,
        fileBytes: ByteArray,
        replyText: String?,
        replyName: String?
    ) {
        if (myUid == null || !canSendMessageInChat || auth.currentUser == null) return
        val fields = baseMessageFields(replyText, replyName)
        fields["text"] = text.ifBlank { null }
        val preview = if (text.isNotBlank()) text else getApplication<Application>().getString(com.dan1eidtj.chat.R.string.photo_message)

        viewModelScope.launch(Dispatchers.IO) {
            val file = File(getApplication<Application>().cacheDir, "upload_${System.currentTimeMillis()}.jpg")
            file.writeBytes(fileBytes)
            enqueueOutbox(
                chatId = chatId,
                kind = OutboxEntity.KIND_IMAGE,
                files = listOf(OutboxManager.SourceFile(file, "image/jpeg", "jpg", com.dan1eidtj.mayas.storage.MediaKind.MEDIA, null)),
                target = "mediaUrl",
                fields = fields,
                preview = preview,
                caption = text.ifBlank { null },
                durationSec = 0
            )
        }
    }
    data class AlbumItem(val bytes: ByteArray, val contentType: String, val kind: String)

    fun sendAlbumMessage(
        chatId: String,
        text: String,
        items: List<AlbumItem>,
        replyText: String?,
        replyName: String?
    ) {
        if (myUid == null || !canSendMessageInChat || items.isEmpty() || auth.currentUser == null) return
        val fields = baseMessageFields(replyText, replyName)
        fields["text"] = text.ifBlank { null }
        fields["type"] = MessageType.ALBUM
        fields["mediaTypes"] = items.map { it.kind }

        val photoCount = items.count { it.kind == MediaKind.IMAGE }
        val videoCount = items.count { it.kind == MediaKind.VIDEO }
        val resources = getApplication<Application>()
        val preview = text.ifBlank {
            when {
                videoCount == 0 -> resources.getString(com.dan1eidtj.chat.R.string.album_preview_photos, photoCount)
                photoCount == 0 -> resources.getString(com.dan1eidtj.chat.R.string.album_preview_videos, videoCount)
                else -> resources.getString(com.dan1eidtj.chat.R.string.album_preview_mixed, photoCount, videoCount)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val stamp = System.currentTimeMillis()
            val files = items.mapIndexed { index, item ->
                val extension = if (item.kind == MediaKind.VIDEO) "mp4" else "jpg"
                val file = File(getApplication<Application>().cacheDir, "upload_${stamp}_$index.$extension")
                file.writeBytes(item.bytes)
                OutboxManager.SourceFile(file, item.contentType, extension, com.dan1eidtj.mayas.storage.MediaKind.MEDIA, null)
            }
            enqueueOutbox(
                chatId = chatId,
                kind = OutboxEntity.KIND_ALBUM,
                files = files,
                target = "mediaUrls",
                fields = fields,
                preview = preview,
                caption = text.ifBlank { null },
                durationSec = 0
            )
        }
    }

    suspend fun createDirectChat(myUid: String, partnerUid: String): String {
        val chatId = listOf(myUid, partnerUid)
            .sorted()
            .joinToString("_")

        val chatRef = db.collection("chats").document(chatId)

        val snapshot = chatRef.get().await()

        if (!snapshot.exists()) {
            chatRef.set(
                mapOf(
                    "type" to "DIRECT",
                    "participants" to listOf(myUid, partnerUid),
                    "lastMessage" to "",
                    "lastSenderId" to "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "typing" to mapOf(
                        myUid to false,
                        partnerUid to false
                    ),
                    "unreadCount_$myUid" to 0,
                    "unreadCount_$partnerUid" to 0
                )
            ).await()
        }

        addUserChatIndex(myUid, chatId)
        addUserChatIndex(partnerUid, chatId)

        return chatId
    }


    private suspend fun sendCloudDirectMessage(
        chatId: String,
        senderUid: String,
        senderName: String,
        text: String,
        replyText: String? = null,
        replyName: String? = null,
        onSuccess: (() -> Unit)? = null
    ) {
        val trimmed = text.trim()
        require(trimmed.isNotBlank()) { "empty_message" }
        val chatRef = db.collection("chats").document(chatId)
        val messageRef = chatRef.collection("messages").document()
        val chatSnapshot = chatRef.get().await()
        check(chatSnapshot.exists()) { "chat_not_found" }
        check(ChatEncryptionMode.fromFirestore(chatSnapshot.data ?: emptyMap()) == ChatEncryptionMode.LEGACY) {
            "unsupported_chat_encryption"
        }
        val peerUid = DirectMessagePolicy.peerUid(chatSnapshot, senderUid)
            ?: throw IllegalStateException("not_direct_chat")
        check(DirectMessagePolicy.canSendNow(db, chatRef, senderUid)) { "blocked" }
        val payload = mutableMapOf<String, Any?>("type" to MessageType.TEXT, "text" to trimmed)
        if (replyText != null && replyName != null) {
            payload["replyToText"] = replyText
            payload["replyToName"] = replyName
        }
        BackendApi.sendCloudChatMessage(chatId, messageRef.id, payload)
        runCatching { BackendApi.recordMessageSent(chatId, messageRef.id) }
            .onFailure { Log.w("ChatVM", "Не удалось записать статистику ответа на историю", it) }
        sendPushNotification(chatId, senderUid, peerUid, "Новое сообщение", false, messageId = messageRef.id)

        playSound(messageSentSoundId)
        onSuccess?.invoke()
    }


    fun sendStoryReply(
        peerUid: String,
        text: String,
        storyLabel: String,
        senderDisplayName: String,
        onSuccess: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val uid = myUid ?: run {
            onError?.invoke("not_authenticated")
            return
        }
        if (peerUid.isBlank() || peerUid == uid || text.isBlank()) {
            onError?.invoke("invalid_story_reply")
            return
        }
        viewModelScope.launch {
            try {
                val chatId = withContext(Dispatchers.IO) { createDirectChat(uid, peerUid) }
                val chatRef = db.collection("chats").document(chatId)
                check(withContext(Dispatchers.IO) { DirectMessagePolicy.canSendNow(db, chatRef, uid) }) { "blocked" }
                val chatSnapshot = withContext(Dispatchers.IO) { chatRef.getServerOrCache() }
                when (ChatEncryptionMode.fromFirestore(chatSnapshot.data ?: emptyMap())) {
                    ChatEncryptionMode.LEGACY -> sendCloudDirectMessage(
                        chatId = chatId,
                        senderUid = uid,
                        senderName = senderDisplayName,
                        text = text,
                        replyText = storyLabel,
                        replyName = senderDisplayName,
                        onSuccess = onSuccess
                    )
                    ChatEncryptionMode.UNSUPPORTED -> throw IllegalStateException("unsupported_chat_encryption")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ChatVM", "Не удалось отправить ответ на историю", e)
                val reason = e.message?.takeIf {
                    it in setOf("not_authenticated", "blocked", "unsupported_chat_encryption")
                } ?: "send_failed"
                onError?.invoke(reason)
            }
        }
    }

    suspend fun ensureSavedMessagesChat(myUid: String): String {
        val chatId = "saved_$myUid"
        val chatRef = db.collection("chats").document(chatId)
        val snapshot = chatRef.get().await()

        if (!snapshot.exists()) {
            chatRef.set(
                mapOf(
                    "type" to "SAVED",
                    "isGroup" to true,
                    "participants" to listOf(myUid),
                    "ownerId" to myUid,
                    "groupName" to "Избранное",
                    "groupIcon" to "bookmark",
                    "lastMessage" to "",
                    "lastSenderId" to "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "pinned_$myUid" to true,
                    "unreadCount_$myUid" to 0
                )
            ).await()
        }

        addUserChatIndex(myUid, chatId)

        return chatId
    }


    fun forwardMessage(message: Message, targetChatId: String) {
        if (myUid == null) return
        viewModelScope.launch {
            try {
                val targetChat = withContext(Dispatchers.IO) {
                    db.collection("chats").document(targetChatId).get().await()
                }
                when (ChatEncryptionMode.fromFirestore(targetChat.data ?: emptyMap())) {
                    ChatEncryptionMode.LEGACY -> forwardLegacyMessage(message, targetChatId)
                    ChatEncryptionMode.UNSUPPORTED -> Log.w("ChatVM", "Пересылка запрещена: неизвестный режим шифрования")
                }
            } catch (e: Exception) {
                Log.e("ChatVM", "Не удалось переслать сообщение", e)
            }
        }
    }

    private fun forwardLegacyMessage(message: Message, targetChatId: String) {
        val uid = myUid ?: return
        val messageData = mutableMapOf<String, Any?>(
            "forwardedFromName" to message.senderName,
            "type" to MessageType.TEXT
        )
        message.text?.takeIf { it.isNotBlank() }?.let { messageData["text"] = it }
        if (message.mediaUrl != null) messageData["mediaUrl"] = message.mediaUrl
        if (message.mediaUrls.isNotEmpty()) {
            messageData["mediaUrls"] = message.mediaUrls
            messageData["mediaTypes"] = message.mediaTypes
            messageData["type"] = MessageType.ALBUM
        }
        if (message.voiceUrl != null) {
            messageData["voiceUrl"] = message.voiceUrl
            messageData["voiceDuration"] = message.voiceDuration
        }
        if (message.circleVideoUrl != null) {
            messageData["circleVideoUrl"] = message.circleVideoUrl
            messageData["circleVideoDuration"] = message.circleVideoDuration
            messageData["type"] = MessageType.VIDEO_CIRCLE
        }
        val chatRef = db.collection("chats").document(targetChatId)
        val msgRef = chatRef.collection("messages").document()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val chat = chatRef.get().await()
                check(chat.exists()) { "chat_not_found" }
                check(ChatEncryptionPolicy.allowsLegacyWriteForChat(
                    ChatEncryptionMode.fromFirestore(chat.data ?: emptyMap()), chat.getString("type")
                )) { "unsupported_chat_encryption" }
                check(DirectMessagePolicy.canSendNow(db, chatRef, uid)) { "blocked" }
                BackendApi.sendCloudChatMessage(targetChatId, msgRef.id, messageData)
                runCatching { BackendApi.recordMessageSent(targetChatId, msgRef.id) }
                    .onFailure { Log.w("ChatVM", "Не удалось записать статистику пересылки", it) }
            } catch (e: Exception) {
                Log.e("ChatVM", "Ошибка пересылки Cloud Chat", e)
            }
        }
    }


    fun createGroupChat(
        title: String,
        description: String,
        isPublic: Boolean,
        selectedUserIds: List<String>,
        groupAvatar: String? = null,
        onSuccess: (String) -> Unit
    ) {
        val uid = myUid ?: return
        if (title.isBlank() || selectedUserIds.isEmpty()) return

        val newChatId = db.collection("chats").document().id
        val allMembers = selectedUserIds.toMutableList().apply {
            if (!contains(uid)) add(uid)
        }

        val groupData = mutableMapOf<String, Any?>(
            "chatId" to newChatId,
            "type" to "GROUP",
            "isGroup" to true,
            "groupName" to title.trim(),
            "description" to description.trim(),
            "ownerId" to uid,
            "admins" to listOf(uid),
            "isPublic" to isPublic,
            "participants" to allMembers,
            "members" to allMembers,
            "pinnedMessage" to null,
            "lastMessage" to "Группа создана",
            "lastSenderId" to "system",
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (!groupAvatar.isNullOrBlank()) groupData["groupAvatar"] = groupAvatar

        db.collection("chats").document(newChatId)
            .set(groupData)
            .addOnSuccessListener {
                viewModelScope.launch {
                    allMembers.forEach { memberUid ->
                        try {
                            addUserChatIndex(memberUid, newChatId)
                        } catch (e: Exception) {
                            Log.e("ChatVM", "Ошибка создания userChats для $memberUid", e)
                        }
                    }
                }

                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        BackendApi.sendCloudChatMessage(newChatId, "group_created_${newChatId.take(24)}", mapOf(
                            "type" to MessageType.SYSTEM,
                            "text" to "$myName создал(а) группу \"$title\"",
                            "systemAction" to SystemAction.GROUP_CREATED
                        ))
                    }.onFailure { Log.e("ChatVM", "Не удалось отправить событие создания группы через Cloud Chat", it) }
                }
                onSuccess(newChatId)
            }
    }

    fun createChannel(
        title: String,
        description: String,
        isPublic: Boolean,
        username: String?,
        channelAvatar: String? = null,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val uid = myUid ?: return
        if (title.isBlank()) return

        val cleanUsername = username?.lowercase()?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
        if (isPublic && cleanUsername.isNullOrBlank()) {
            onError("У публичного канала должен быть @username")
            return
        }

        fun writeChannel() {
            val newChatId = db.collection("chats").document().id

            val channelData = mutableMapOf<String, Any?>(
                "chatId" to newChatId,
                "type" to "CHANNEL",
                "isGroup" to true,
                "groupName" to title.trim(),
                "description" to description.trim(),
                "ownerId" to uid,
                "admins" to listOf(uid),
                "isPublic" to false,
                "participants" to listOf(uid),
                "members" to listOf(uid),
                "pinnedMessage" to null,
                "lastMessage" to "Канал создан",
                "lastSenderId" to "system",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!channelAvatar.isNullOrBlank()) channelData["groupAvatar"] = channelAvatar

            db.collection("chats").document(newChatId)
                .set(channelData)
                .addOnSuccessListener {
                    viewModelScope.launch {
                        try {
                            if (cleanUsername != null) {
                                BackendApi.changeChannelUsername(newChatId, cleanUsername, isPublic)
                            }
                        } catch (e: Exception) {
                            Log.e("ChatVM", "Не удалось зарезервировать username канала", e)


                            if (cleanUsername != null) {
                                runCatching { BackendApi.changeChannelUsername(newChatId, "", false) }
                                    .onFailure { cleanupError -> Log.e("ChatVM", "Не удалось очистить резерв username", cleanupError) }
                            }
                            db.collection("chats").document(newChatId).delete()
                            val message = when (e.message?.substringBefore(' ')) {
                                "USERNAME_TAKEN" -> "Юзернейм @$cleanUsername уже занят"
                                "INVALID_USERNAME" -> "Некорректный username канала"
                                else -> e.localizedMessage ?: "Ошибка создания канала"
                            }
                            onError(message)
                            return@launch
                        }

                        try {
                            addUserChatIndex(uid, newChatId)
                        } catch (e: Exception) {
                            Log.e("ChatVM", "Ошибка создания userChats канала", e)
                        }
                        runCatching {
                            BackendApi.sendCloudChatMessage(newChatId, "channel_created_${newChatId.take(24)}", mapOf(
                                "type" to MessageType.SYSTEM,
                                "text" to "Канал \"$title\" создан"
                            ))
                        }.onFailure { Log.e("ChatVM", "Не удалось отправить событие создания канала через Cloud Chat", it) }
                        onSuccess(newChatId)
                    }
                }
                .addOnFailureListener { e ->
                    Log.e("ChatVM", "Ошибка создания канала", e)
                    onError(e.localizedMessage ?: "Ошибка создания канала")
                }
        }

        if (cleanUsername != null) {
            checkChannelUsername(cleanUsername) { isAvailable ->
                if (isAvailable) writeChannel()
                else onError("Юзернейм @$cleanUsername уже занят")
            }
        } else {
            writeChannel()
        }
    }


    fun checkChannelUsername(username: String, excludeChatId: String? = null, onResult: (Boolean) -> Unit) {
        val clean = username.lowercase().trim().removePrefix("@")
        if (!Regex("^[a-z0-9_]{5,32}$").matches(clean)) {
            onResult(false)
            return
        }
        var channelDone = false
        var userDone = false
        var claimDone = false
        var isTaken = false

        fun finish() {
            if (channelDone && userDone && claimDone) onResult(!isTaken)
        }

        db.collection("chats")
            .whereEqualTo("username", clean)
            .limit(2)
            .get()
            .addOnSuccessListener { snap ->
                if (snap.documents.any { it.id != excludeChatId }) isTaken = true
                channelDone = true
                finish()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("ChatVM", "Не удалось проверить username каналов", e)
                isTaken = true
                channelDone = true
                finish()
            }

        db.collection("users")
            .whereEqualTo("username", clean)
            .limit(1)
            .get()
            .addOnSuccessListener { snap ->
                if (!snap.isEmpty) isTaken = true
                userDone = true
                finish()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("ChatVM", "Не удалось проверить username пользователей", e)
                isTaken = true
                userDone = true
                finish()
            }

        db.collection("usernameClaims").document(clean).get()
            .addOnSuccessListener { snap ->

                if (snap.exists()) {
                    val sameChannelClaim = snap.getString("kind") == "CHANNEL" && snap.getString("chatId") == excludeChatId
                    if (!sameChannelClaim) isTaken = true
                }
                claimDone = true
                finish()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("ChatVM", "Не удалось проверить usernameClaims", e)
                isTaken = true
                claimDone = true
                finish()
            }
    }

    fun updateChannelUsername(
        chatId: String,
        newUsername: String,
        makePublic: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanUsername = newUsername.lowercase().trim().removePrefix("@").takeIf { it.isNotBlank() }.orEmpty()
        if (makePublic && cleanUsername.isBlank()) {
            onError("У публичного канала должен быть @username")
            return
        }
        viewModelScope.launch {
            try {
                BackendApi.changeChannelUsername(chatId, cleanUsername, makePublic)
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", "Не удалось изменить username канала через backend", e)
                onError(when (e.message?.substringBefore(' ')) {
                    "USERNAME_TAKEN" -> "Юзернейм @$cleanUsername уже занят"
                    "INVALID_USERNAME" -> "Некорректный username канала"
                    else -> e.localizedMessage ?: "Ошибка сохранения"
                })
            }
        }
    }



    object AdminPermission {
        const val CAN_POST = "canPost"
        const val CAN_DELETE_MESSAGES = "canDeleteMessages"
        const val CAN_BAN_USERS = "canBanUsers"
        const val CAN_ADD_ADMINS = "canAddAdmins"
        const val CAN_EDIT_INFO = "canEditInfo"
        const val CAN_INVITE_USERS = "canInviteUsers"

        fun default(): Map<String, Boolean> = mapOf(
            CAN_POST to true,
            CAN_DELETE_MESSAGES to true,
            CAN_BAN_USERS to false,
            CAN_ADD_ADMINS to false,
            CAN_EDIT_INFO to false,
            CAN_INVITE_USERS to true
        )
    }

    fun promoteToAdmin(
        chatId: String,
        uid: String,
        permissions: Map<String, Boolean> = AdminPermission.default(),
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "admins" to FieldValue.arrayUnion(uid),
                    "adminPermissions.$uid" to permissions
                )
            )
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось назначить админа") }
    }

    fun updateAdminPermissions(
        chatId: String,
        uid: String,
        permissions: Map<String, Boolean>,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db.collection("chats").document(chatId)
            .update("adminPermissions.$uid", permissions)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось обновить права") }
    }

    fun removeAdmin(
        chatId: String,
        uid: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "admins" to FieldValue.arrayRemove(uid),
                    "adminPermissions.$uid" to FieldValue.delete()
                )
            )
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось снять права") }
    }

    fun banUser(
        chatId: String,
        uid: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "bannedUids" to FieldValue.arrayUnion(uid),
                    "participants" to FieldValue.arrayRemove(uid),
                    "members" to FieldValue.arrayRemove(uid),

                    "admins" to FieldValue.arrayRemove(uid),
                    "adminPermissions.$uid" to FieldValue.delete()
                )
            )
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось забанить") }
    }

    fun unbanUser(
        chatId: String,
        uid: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db.collection("chats").document(chatId)
            .update("bannedUids", FieldValue.arrayRemove(uid))
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось разбанить") }
    }


    fun generateInviteCode(
        chatId: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val code = (1..10).map { chars.random() }.joinToString("")
        db.collection("chats").document(chatId)
            .update("inviteCode", code)
            .addOnSuccessListener { onSuccess(code) }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось создать ссылку") }
    }


    fun getInviteInfo(code: String, onResult: (InvitePreview?) -> Unit) {
        db.collection("chats")
            .whereEqualTo("inviteCode", code)
            .limit(1)
            .get()
            .addOnSuccessListener { snap ->
                val doc = snap.documents.firstOrNull()
                if (doc == null) {
                    onResult(null)
                    return@addOnSuccessListener
                }
                val type = doc.getString("type") ?: "GROUP"
                @Suppress("UNCHECKED_CAST")
                val participants = (doc.get("participants") as? List<String>)
                    ?: (doc.get("members") as? List<String>) ?: emptyList()

                onResult(
                    InvitePreview(
                        chatId = doc.id,
                        name = doc.getString("title") ?: doc.getString("groupName") ?: "Чат",
                        avatarUrl = doc.getString("groupAvatar") ?: doc.getString("groupAvatarUrl"),
                        icon = doc.getString("groupIcon") ?: "group",
                        glowColor = doc.getString("glowColor") ?: "accent",
                        membersCount = participants.size,
                        isChannel = type == "CHANNEL",
                    )
                )
            }
            .addOnFailureListener { onResult(null) }
    }


    fun joinByInviteCode(
        code: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val uid = myUid ?: return onError("Не авторизован")
        db.collection("chats")
            .whereEqualTo("inviteCode", code)
            .limit(1)
            .get()
            .addOnSuccessListener { snap ->
                val doc = snap.documents.firstOrNull()
                if (doc == null) {
                    onError("Ссылка недействительна")
                    return@addOnSuccessListener
                }
                @Suppress("UNCHECKED_CAST")
                val banned = (doc.get("bannedUids") as? List<String>) ?: emptyList()
                if (uid in banned) {
                    onError("Вы забанены в этом чате")
                    return@addOnSuccessListener
                }
                doc.reference
                    .update(
                        mapOf(
                            "participants" to FieldValue.arrayUnion(uid),
                            "members" to FieldValue.arrayUnion(uid),
                            "unreadCount_$uid" to 0
                        )
                    )
                    .addOnSuccessListener { onSuccess(doc.id) }
                    .addOnFailureListener { e -> onError(e.localizedMessage ?: "Не удалось вступить") }
            }
            .addOnFailureListener { e -> onError(e.localizedMessage ?: "Ошибка проверки ссылки") }
    }

    private fun sendPushNotification(
        chatId: String,
        senderId: String,
        receiverUid: String,
        messageText: String,
        silent: Boolean = false,
        senderNameOverride: String? = null,
        messageId: String? = null
    ) {
        if (receiverUid.isBlank()) return

        viewModelScope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            try {
                val doc = db.collection("users").document(receiverUid).getServerOrCache()

                if (MuteState.from(doc).isMuted(chatId)) return@launch
                val token = doc.getString("fcmToken")
                if (token.isNullOrBlank()) {
                    Log.w("ChatVM", "Push не отправлен: у получателя нет fcmToken (он не открывал приложение с уведомлениями?)")
                    return@launch
                }

                com.dan1eidtj.mayas.net.withRetry(com.dan1eidtj.mayas.net.RetryPolicy(maxAttempts = 2, baseDelayMs = 1_500L)) {
                    BackendApi.notify(
                        chatId = chatId,
                        senderId = senderId,
                        receiverUid = receiverUid,
                        token = token,
                        senderName = senderNameOverride?.takeIf { it.isNotBlank() } ?: myName,
                        text = "Новое сообщение",
                        silent = silent,
                        messageId = messageId
                    )
                }
                Log.i("ChatVM", "Push отправлен воркеру за ${System.currentTimeMillis() - startedAt} мс")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", "Push notification failed (${System.currentTimeMillis() - startedAt} мс)", e)
            }
        }
    }

    fun resetSignalChat(chatId: String, onError: (String) -> Unit = {}) {
        if (signalChatResetBusy) return
        signalChatResetBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { BackendApi.resetSignalChat(chatId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", "Не удалось сбросить старый защищённый чат", e)
                onError(e.message ?: "reset_failed")
            } finally {
                signalChatResetBusy = false
            }
        }
    }

    fun editMessage(
        chatId: String,
        messageId: String,
        newText: String,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        val trimmed = newText.trim()
        if (trimmed.isBlank()) return

        val target = messages.find { it.id == messageId }
        if (target == null) {
            onError("not_found")
            return
        }
        if (target.senderId != myUid) {
            onError("forbidden")
            return
        }
        if (target.type != MessageType.TEXT) {
            onError("unsupported_type")
            return
        }
        if (trimmed == target.text) {
            onSuccess()
            return
        }

        val chatRef = db.collection("chats").document(chatId)
        val msgRef = chatRef.collection("messages").document(messageId)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                BackendApi.editCloudChatMessage(chatId, messageId, trimmed)
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                Log.e("ChatVM", "Ошибка редактирования Cloud Chat сообщения", e)
                withContext(Dispatchers.Main) { onError(e.message ?: "unknown") }
            }
        }

    }


    fun deleteMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            try {
                BackendApi.deleteCloudChatMessage(chatId, messageId)
                withContext(Dispatchers.IO) { repository.deleteMessageLocally(messageId) }
            } catch (e: Exception) {
                Log.e("ChatVM", "Ошибка удаления сообщения", e)
            }
        }
    }

    val reactorProfiles = mutableStateMapOf<String, ReactorProfile>()
    private val requestedReactorProfiles = mutableSetOf<String>()
    private val pendingReactionRequests = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun reactorProfile(uid: String): ReactorProfile? {
        if (uid == partnerUid && !isGroupChat) {
            return ReactorProfile(partnerAvatarUrl, partnerUseCustomAvatar, partnerName)
        }
        val cached = reactorProfiles[uid]
        if (cached == null && requestedReactorProfiles.add(uid)) {
            db.collection("users").document(uid).get()
                .addOnSuccessListener { doc ->
                    reactorProfiles[uid] = ReactorProfile(
                        avatarUrl = doc.getString("avatarUrl"),
                        useCustomAvatar = doc.getBoolean("useCustomAvatar") ?: true,
                        name = doc.getString("name") ?: doc.getString("username")
                    )
                }
                .addOnFailureListener { requestedReactorProfiles.remove(uid) }
        }
        return cached
    }

    private fun notifyReaction(chatId: String, msg: Message, emoji: String) {
        val me = myUid ?: return
        val receiver = msg.senderId
        if (receiver.isBlank() || receiver == me) return

        db.collection("users").document(receiver).get().addOnSuccessListener { doc ->
            if (doc.get("pushEnabled")?.toString() == "false" || doc.get("notifReactions")?.toString() == "false") {
                return@addOnSuccessListener
            }
            if (MuteState.from(doc).isMuted(chatId)) return@addOnSuccessListener
            val token = doc.getString("fcmToken") ?: return@addOnSuccessListener
            val text = getApplication<Application>().getString(com.dan1eidtj.chat.R.string.reaction_push_text, emoji)
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    BackendApi.notify(
                        chatId = chatId,
                        senderId = me,
                        receiverUid = receiver,
                        token = token,
                        senderName = myName,
                        text = text,
                        silent = false
                    )
                } catch (e: Exception) {
                    Log.e("ChatVM", "Не удалось отправить пуш о реакции", e)
                }
            }
        }
    }

    fun toggleReaction(
        chatId: String,
        messageId: String,
        emoji: String,
        onResult: (ReactionResult) -> Unit
    ) {
        val uid = myUid
        if (uid.isNullOrBlank() || chatId.isBlank() || messageId.isBlank()) {
            onResult(ReactionResult.FAILED)
            return
        }
        val message = messages.find { it.id == messageId }
        if (message == null) {
            onResult(ReactionResult.FAILED)
            return
        }
        val requestKey = "$chatId/$messageId/$uid/$emoji"
        if (!pendingReactionRequests.add(requestKey)) return

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    BackendApi.toggleMessageReaction(chatId, messageId, emoji)
                }
                when (result.action) {
                    "ADDED" -> {
                        notifyReaction(chatId, message, emoji)
                        onResult(ReactionResult.ADDED)
                    }
                    "REMOVED" -> onResult(ReactionResult.REMOVED)
                    "LIMIT_REACHED" -> onResult(ReactionResult.LIMIT_REACHED)
                    else -> {
                        Log.e("ChatVM", "Сервер вернул неизвестное действие реакции: ${result.action}")
                        onResult(ReactionResult.FAILED)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", "Не удалось изменить реакцию через сервер", e)
                onResult(ReactionResult.FAILED)
            } finally {
                pendingReactionRequests.remove(requestKey)
            }
        }
    }

    fun pinMessage(chatId: String, message: Message) {
        val uid = myUid ?: return
        val data = mapOf(
            "messageId" to message.id,
            "senderName" to message.senderName,
            "pinnedAt" to FieldValue.serverTimestamp(),
            "pinnedBy" to uid
        )
        db.collection("chats").document(chatId)
            .collection("pinnedMessages").document(message.id)
            .set(data)
            .addOnSuccessListener {
                postSystemMessage(
                    db, chatId,
                    text = "$myName закрепил(а) сообщение",
                    action = SystemAction.PINNED,
                    refMessageId = message.id
                )
            }
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка закрепления сообщения", e) }
    }

    fun unpinMessage(chatId: String, messageId: String) {
        db.collection("chats").document(chatId)
            .collection("pinnedMessages").document(messageId)
            .delete()
            .addOnSuccessListener {
                postSystemMessage(db, chatId, text = "$myName открепил(а) сообщение", action = SystemAction.UNPINNED)

                if (legacyPinnedId == messageId) {
                    db.collection("chats").document(chatId)
                        .update("pinnedMessageId", null, "pinnedMessage", null)
                }
            }
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка открепления сообщения", e) }
    }

    fun unpinAllMessages(chatId: String) {
        val chatRef = db.collection("chats").document(chatId)
        chatRef.collection("pinnedMessages").get()
            .addOnSuccessListener { snap ->
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.update(chatRef, mapOf("pinnedMessageId" to null, "pinnedMessage" to null))
                batch.commit()
                    .addOnSuccessListener {
                        postSystemMessage(db, chatId, text = "$myName открепил(а) все сообщения", action = SystemAction.UNPINNED)
                    }
            }
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка открепления всех сообщений", e) }
    }





    suspend fun fetchRecentMessages(chatId: String, limit: Long = 300): List<Message> {
        if (chatId.isBlank()) return emptyList()
        return try {
            val docs = db.collection("chats").document(chatId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(limit)
                .get().await().documents
            val encryptedIds = docs.filter { it.getLong("cloudEncryptionVersion") != null }.map { it.id }
            val payloads = if (encryptedIds.isEmpty()) emptyMap() else BackendApi.decryptCloudChatMessages(chatId, encryptedIds)
            docs.mapNotNull { doc ->
                val base = doc.toObject(Message::class.java)?.copy(id = doc.id) ?: return@mapNotNull null
                payloads[doc.id]?.let { applyCloudPayload(base, it) } ?: base
            }
        } catch (e: Exception) {
            Log.e("ChatVM", "Ошибка загрузки сообщений профиля", e)
            emptyList()
        }
    }

    suspend fun fetchPinnedMessages(chatId: String): List<Message> {
        if (chatId.isBlank()) return emptyList()
        return try {
            val pinnedIds = db.collection("chats").document(chatId)
                .collection("pinnedMessages")
                .orderBy("pinnedAt", Query.Direction.DESCENDING)
                .get().await().documents.mapNotNull { it.getString("messageId") ?: it.id }
            if (pinnedIds.isNotEmpty()) {
                val recent = fetchRecentMessages(chatId, 500)
                return recent.filter { it.id in pinnedIds }.sortedByDescending { pinnedIds.indexOf(it.id) }
            }
            emptyList()

        } catch (e: Exception) {
            Log.e("ChatVM", "Ошибка загрузки закреплённых сообщений профиля", e)
            emptyList()
        }
    }


    fun logCallMessage(
        chatId: String,
        callType: String,
        status: String,
        durationSec: Int = 0
    ) {
        val uid = myUid ?: return

        val text = when (status) {
            CallStatus.MISSED -> "Пропущенный звонок"
            CallStatus.DECLINED -> "Звонок отклонён"
            else -> {
                val minutes = durationSec / 60
                val seconds = durationSec % 60
                "Звонок, $minutes:${seconds.toString().padStart(2, '0')}"
            }
        }

        val chatRef = db.collection("chats").document(chatId)
        val msgRef = chatRef.collection("messages").document()

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val chat = chatRef.get().await()
                if (!chat.exists() || !DirectMessagePolicy.canSendNow(db, chatRef, uid)) return@launch
                BackendApi.sendCloudChatMessage(chatId, msgRef.id, mapOf(
                    "type" to MessageType.CALL,
                    "text" to text,
                    "callType" to callType,
                    "callStatus" to status,
                    "callDurationSec" to durationSec
                ))
                if (!isGroupChat && partnerUid.isNotBlank() && status == CallStatus.MISSED) {
                    sendPushNotification(chatId, uid, partnerUid, "Новое сообщение", messageId = msgRef.id)
                }
            } catch (e: Exception) {
                Log.e("ChatVM", "Не удалось сохранить сообщение о звонке через Cloud Chat", e)
            }
        }

    }

    fun setChatTheme(chatId: String, theme: String) {
        db.collection("chats").document(chatId)
            .update("theme", theme)
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка обновления темы", e) }
    }

    fun reportUser(reporterUid: String, targetUid: String, chatId: String, reason: String, onSuccess: () -> Unit) {
        db.collection("reports").add(
            mapOf(
                "reporterUid" to reporterUid,
                "targetUid" to targetUid,
                "chatId" to chatId,
                "reason" to reason,
                "timestamp" to FieldValue.serverTimestamp()
            )
        ).addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> Log.e("ChatVM", "Ошибка отправки жалобы", e) }
    }

    fun clearChat(chatId: String, onSuccess: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                BackendApi.clearCloudChatMessages(chatId, deleteChat = false)
                repository.clearChatHistoryLocally(chatId)
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (error: Exception) {
                Log.e("ChatVM", "Ошибка очистки Cloud Chat", error)
            }
        }
    }

    fun blockUser(
        myUid: String,
        partnerUid: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit = {}
    ) {
        if (myUid.isBlank() || partnerUid.isBlank() || myUid == partnerUid) {
            onFailure(IllegalArgumentException("Invalid user ids for block action"))
            return
        }
        db.collection("users").document(myUid)
            .set(mapOf("blocked" to FieldValue.arrayUnion(partnerUid)), SetOptions.merge())
            .addOnSuccessListener {
                blockedUserIds = blockedUserIds + partnerUid
                onSuccess()
            }
            .addOnFailureListener { e ->
                Log.e("ChatVM", "Ошибка блокировки пользователя", e)
                onFailure(e)
            }
    }

    fun unblockUser(
        myUid: String,
        partnerUid: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit = {}
    ) {
        if (myUid.isBlank() || partnerUid.isBlank() || myUid == partnerUid) {
            onFailure(IllegalArgumentException("Invalid user ids for unblock action"))
            return
        }
        db.collection("users").document(myUid)
            .set(mapOf("blocked" to FieldValue.arrayRemove(partnerUid)), SetOptions.merge())
            .addOnSuccessListener {
                blockedUserIds = blockedUserIds - partnerUid
                onSuccess()
            }
            .addOnFailureListener { e ->
                Log.e("ChatVM", "Ошибка разблокировки пользователя", e)
                onFailure(e)
            }
    }

    private fun markAsRead(chatId: String, list: List<Message>, uid: String) {
        queueMessageReceiptUpdates(
            chatId = chatId,
            list = list.filter { it.senderId != uid && uid !in it.readBy },
            uid = uid,
            field = "readBy",
            inFlight = readReceiptInFlight,
            errorLabel = "Ошибка отметки прочтения"
        )
    }

    private fun markAsViewed(chatId: String, list: List<Message>, uid: String) {
        queueMessageReceiptUpdates(
            chatId = chatId,
            list = list.filter { it.senderId != uid && uid !in it.viewedBy },
            uid = uid,
            field = "viewedBy",
            inFlight = viewedReceiptInFlight,
            errorLabel = "Ошибка отметки просмотра"
        )
    }

    private fun queueMessageReceiptUpdates(
        chatId: String,
        list: List<Message>,
        uid: String,
        field: String,
        inFlight: MutableSet<String>,
        errorLabel: String
    ) {
        val selected = list.filter { message ->
            synchronized(inFlight) { inFlight.add("$chatId/${message.id}") }
        }
        if (selected.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            try {


                BackendApi.updateCloudChatReceipts(chatId, selected.map { it.id }, field)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", errorLabel, e)
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    synchronized(inFlight) {
                        selected.forEach { message -> inFlight.remove("$chatId/${message.id}") }
                    }
                }
            }
        }
    }

    fun setTyping(chatId: String, isTyping: Boolean) {
        val uid = myUid ?: return
        if (isGroupChat || typingStateByChat[chatId] == isTyping) return



        typingStateByChat[chatId] = isTyping
        db.collection("users").document(uid)
            .update("typing.$chatId", isTyping)
            .addOnFailureListener { error ->
                if (typingStateByChat[chatId] == isTyping) typingStateByChat.remove(chatId)
                Log.w("ChatVM", "Не удалось обновить typing для чата $chatId", error)
            }
    }

    fun deleteGroup(chatId: String, onSuccess: () -> Unit, onError: (String) -> Unit = {}) {
        db.collection("chats").document(chatId).get()
            .addOnSuccessListener { chatDoc ->
                if (!chatDoc.exists()) {
                    onSuccess()
                    return@addOnSuccessListener
                }
                val participantIds = (chatDoc.get("participants") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.distinct()
                    ?: emptyList()
                val isChannel = chatDoc.getString("type") == "CHANNEL"
                val username = chatDoc.getString("username").orEmpty()



                if (isChannel && username.isNotBlank()) {
                    viewModelScope.launch {
                        try {
                            BackendApi.changeChannelUsername(chatId, "", false)
                            deleteGroupDocuments(chatDoc, chatId, participantIds, onSuccess, onError)
                        } catch (e: Exception) {
                            Log.e("ChatVM", "Не удалось освободить username перед удалением канала", e)
                            onError(e.localizedMessage ?: "Не удалось освободить username канала")
                        }
                    }
                } else {
                    deleteGroupDocuments(chatDoc, chatId, participantIds, onSuccess, onError)
                }
            }
            .addOnFailureListener { e ->
                Log.e("ChatVM", "Ошибка чтения группы перед удалением", e)
                onError(e.localizedMessage ?: "Ошибка чтения группы перед удалением")
            }
    }

    private fun deleteGroupDocuments(
        chatDoc: DocumentSnapshot,
        chatId: String,
        participantIds: List<String>,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                BackendApi.clearCloudChatMessages(chatId, deleteChat = true)
                participantIds.forEach { memberUid ->
                    runCatching { removeUserChatIndex(memberUid, chatId) }
                        .onFailure { Log.e("ChatVM", "Ошибка удаления userChats/$memberUid/$chatId", it) }
                }
                repository.clearChatHistoryLocally(chatId)
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (error: Exception) {
                Log.e("ChatVM", "Ошибка удаления группы через Cloud Chat", error)
                withContext(Dispatchers.Main) {
                    onError(error.localizedMessage ?: "Ошибка удаления группы")
                }
            }
        }
    }

    fun subscribeToPublicChannel(chatId: String, myUid: String, onSuccess: () -> Unit, onError: (String) -> Unit = {}) {
        db.collection("chats").document(chatId).update(
            "participants", FieldValue.arrayUnion(myUid),
            "members", FieldValue.arrayUnion(myUid),
            "unreadCount_$myUid", 0
        ).addOnSuccessListener {
            viewModelScope.launch {
                try {
                    addUserChatIndex(myUid, chatId)
                } catch (e: Exception) {
                    Log.e("ChatVM", "Ошибка создания userChats индекса при подписке", e)
                }
                onSuccess()
            }
        }.addOnFailureListener { e ->
            onError(e.message ?: "Не удалось подписаться")
        }
    }

    fun leaveGroup(chatId: String, myUid: String, onSuccess: () -> Unit) {
        db.collection("chats").document(chatId).update(
            "participants", FieldValue.arrayRemove(myUid),
            "members", FieldValue.arrayRemove(myUid),
            "admins", FieldValue.arrayRemove(myUid),
            "moderators", FieldValue.arrayRemove(myUid)
        ).addOnSuccessListener {
            viewModelScope.launch {
                try {
                    removeUserChatIndex(myUid, chatId)
                } catch (e: Exception) {
                    Log.e("ChatVM", "Ошибка удаления собственного userChats индекса", e)
                }
                onSuccess()
            }
        }
    }

    fun sendCircleVideoMessage(
        chatId: String,
        videoFile: File,
        durationSec: Int,
        replyText: String?,
        replyName: String?
    ) {
        if (durationSec < 1 || !canSendMessageInChat || !videoFile.exists() || myUid == null || auth.currentUser == null) {
            videoFile.delete()
            return
        }
        val fields = baseMessageFields(replyText, replyName)
        fields["type"] = MessageType.VIDEO_CIRCLE
        fields["circleVideoDuration"] = durationSec
        val preview = getApplication<Application>()
            .getString(com.dan1eidtj.chat.R.string.circle_video_preview_format, durationSec)

        viewModelScope.launch(Dispatchers.IO) {
            enqueueOutbox(
                chatId = chatId,
                kind = OutboxEntity.KIND_CIRCLE,
                files = listOf(OutboxManager.SourceFile(videoFile, "video/mp4", "mp4", com.dan1eidtj.mayas.storage.MediaKind.MEDIA, "circle")),
                target = "circleVideoUrl",
                fields = fields,
                preview = preview,
                caption = null,
                durationSec = durationSec
            )
        }
    }

    fun startRecording() {
        isRecording = true
        recordingDuration = 0
        recordingJob = viewModelScope.launch {
            while (isRecording) {
                delay(1000)
                recordingDuration++
            }
        }
    }

    fun cancelRecording() {
        isRecording = false
        recordingJob?.cancel()
        recordingDuration = 0
    }

    fun stopRecording(chatId: String, audioFile: File?, replyText: String?, replyName: String?) {
        isRecording = false
        recordingJob?.cancel()
        val duration = recordingDuration
        recordingDuration = 0

        if (audioFile == null || duration < 1 || !audioFile.exists() || myUid == null || auth.currentUser == null) {
            audioFile?.delete()
            return
        }
        val fields = baseMessageFields(replyText, replyName)
        fields["voiceDuration"] = duration
        val preview = getApplication<Application>()
            .getString(com.dan1eidtj.chat.R.string.voice_message_duration, duration)

        viewModelScope.launch(Dispatchers.IO) {
            enqueueOutbox(
                chatId = chatId,
                kind = OutboxEntity.KIND_VOICE,
                files = listOf(OutboxManager.SourceFile(audioFile, "audio/mp4", "m4a", com.dan1eidtj.mayas.storage.MediaKind.VOICE, null)),
                target = "voiceUrl",
                fields = fields,
                preview = preview,
                caption = null,
                durationSec = duration
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        auth.removeAuthStateListener(authStateListener)
        FirestoreListenerCoordinator.unregister(teardown)
        stopAllListeners()
        soundPool?.release()
        soundPool = null
        stopVoice()
    }
}


data class GroupMemberUi(
    val uid: String,
    val name: String,
    val username: String,
    val avatarUrl: String?,
    val useCustomAvatar: Boolean,
    val profileIcon: String,
    val isPremium: Boolean,
    val profileGlow: String,
    val isOwner: Boolean,
    val isAdmin: Boolean,
    val isModerator: Boolean,
    val verification: com.dan1eidtj.data.VerificationInfo = com.dan1eidtj.data.VerificationInfo(),


    val globalRank: com.dan1eidtj.data.Rank = com.dan1eidtj.data.Rank.USER,
    val memberTag: String? = null,
    val emojiStatus: String? = null,
    val statusTagDisplayMode: String = "BOTH",
    val channelTagName: String? = null,
    val channelTagLabel: String? = null,
    val channelTagStyle: String = "violet"
)


class GroupMembersVM(application: Application) : AndroidViewModel(application) {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    val myUid: String get() = auth.currentUser?.uid ?: ""

    var isLoading by mutableStateOf(true)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var members by mutableStateOf<List<GroupMemberUi>>(emptyList())
        private set
    var memberIds by mutableStateOf<List<String>>(emptyList())
        private set
    var bannedMembers by mutableStateOf<List<GroupMemberUi>>(emptyList())
        private set
    var inviteCode by mutableStateOf<String?>(null)
        private set
    var isMyAdmin by mutableStateOf(false)
        private set
    var isMyOwner by mutableStateOf(false)
        private set
    var canIBan by mutableStateOf(false)
        private set
    var canIInvite by mutableStateOf(false)
        private set
    var canManageMemberTags by mutableStateOf(false)
        private set

    private var memberTags: Map<String, String> = emptyMap()
    private var chatListener: ListenerRegistration? = null
    private var ownerId: String = ""
    private var adminsList: List<String> = emptyList()
    private var adminPermissions: Map<String, Map<String, Boolean>> = emptyMap()
    private var bannedIds: List<String> = emptyList()

    fun observeGroup(chatId: String) {
        chatListener?.remove()
        isLoading = true
        chatListener = db.collection("chats").document(chatId)
            .addSnapshotListener { doc, err ->
                if (err != null || doc == null || !doc.exists()) {
                    errorMessage = "Не удалось загрузить участников"
                    isLoading = false
                    return@addSnapshotListener
                }
                ownerId = doc.getString("ownerId") ?: ""
                @Suppress("UNCHECKED_CAST")
                adminsList = (doc.get("admins") as? List<String>) ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                adminPermissions = (doc.get("adminPermissions") as? Map<String, Map<String, Boolean>>) ?: emptyMap()
                @Suppress("UNCHECKED_CAST")
                val participants = (doc.get("participants") as? List<String>)
                    ?: (doc.get("members") as? List<String>) ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                bannedIds = (doc.get("bannedUids") as? List<String>) ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                memberTags = (doc.get("memberTags") as? Map<*, *>)
                    ?.mapNotNull { (tagUid, tagValue) ->
                        if (tagUid is String && tagValue is String) tagUid to tagValue else null
                    }?.toMap() ?: emptyMap()
                inviteCode = doc.getString("inviteCode")
                memberIds = participants

                isMyOwner = myUid == ownerId
                val myPerms = adminPermissions[myUid] ?: emptyMap()
                isMyAdmin = isMyOwner || myUid in adminsList
                canIBan = isMyOwner || myPerms[ChatVM.AdminPermission.CAN_BAN_USERS] == true
                canIInvite = isMyOwner || myPerms[ChatVM.AdminPermission.CAN_INVITE_USERS] == true
                canManageMemberTags = isMyOwner || myPerms[ChatVM.AdminPermission.CAN_EDIT_INFO] == true

                loadProfiles(participants, bannedIds)
            }
    }

    private fun loadProfiles(participantIds: List<String>, bannedUids: List<String>) {
        viewModelScope.launch {
            try {
                members = participantIds.mapNotNull { uid -> fetchMemberUi(uid) }
                isLoading = false
            } catch (e: Exception) {
                errorMessage = "Не удалось загрузить участников"
                isLoading = false
            }
            bannedMembers = bannedUids.mapNotNull { uid -> fetchMemberUi(uid) }
        }
    }

    private suspend fun fetchMemberUi(uid: String): GroupMemberUi? {
        return try {
            val snap = db.collection("users").document(uid).get().await()
            val perms = adminPermissions[uid] ?: emptyMap()
            val fullAdmin = perms[ChatVM.AdminPermission.CAN_ADD_ADMINS] == true
            GroupMemberUi(
                uid = uid,
                name = snap.getString("name") ?: snap.getString("username") ?: "Без имени",
                username = snap.getString("username") ?: "",
                avatarUrl = snap.getString("avatarUrl"),
                useCustomAvatar = snap.getBoolean("useCustomAvatar") ?: false,
                profileIcon = snap.getString("profileIcon") ?: "ghost",
                isPremium = snap.getBoolean("isPremium") ?: false,
                profileGlow = snap.getString("profileGlow") ?: "purple",
                isOwner = uid == ownerId,
                isAdmin = uid != ownerId && uid in adminsList && fullAdmin,
                isModerator = uid != ownerId && uid in adminsList && !fullAdmin,
                verification = com.dan1eidtj.data.VerificationInfo.fromMap(snap.data),
                globalRank = com.dan1eidtj.data.Rank.fromMap(snap.data),
                memberTag = memberTags[uid],
                emojiStatus = snap.getString("emojiStatus"),
                statusTagDisplayMode = when (snap.getString("statusTagDisplayMode")) {
                    "STATUS_ONLY", "TAG_ONLY" -> snap.getString("statusTagDisplayMode") ?: "BOTH"
                    else -> "BOTH"
                },
                channelTagName = (snap.get("activeChannelTag") as? Map<*, *>)?.get("name") as? String,
                channelTagLabel = (snap.get("activeChannelTag") as? Map<*, *>)?.get("label") as? String,
                channelTagStyle = ((snap.get("activeChannelTag") as? Map<*, *>)?.get("style") as? String)
                    ?.lowercase(java.util.Locale.ROOT)
                    ?.takeIf { it in setOf("violet", "blue", "green", "gold", "red") }
                    ?: "violet"
            )
        } catch (e: Exception) {
            null
        }
    }

    fun setMemberTag(chatId: String, uid: String, tag: String, onResult: (Boolean, String?) -> Unit) {
        if (!canManageMemberTags) {
            onResult(false, "MEMBER_TAG_FORBIDDEN")
            return
        }
        viewModelScope.launch {
            try {
                BackendApi.setGroupMemberTag(chatId, uid, tag)
                onResult(true, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("GroupMembersVM", "Не удалось изменить метку участника", e)
                val message = when {
                    e.message?.contains("MEMBER_TAG_FORBIDDEN") == true -> "MEMBER_TAG_FORBIDDEN"
                    e.message?.contains("NOT_A_GROUP_MEMBER") == true -> "NOT_A_GROUP_MEMBER"
                    else -> "MEMBER_TAG_SAVE_FAILED"
                }
                onResult(false, message)
            }
        }
    }

    fun searchAddableUsers(existingIds: List<String>, query: String, onResult: (List<GroupMemberUi>) -> Unit) {
        val clean = query.trim().lowercase().removePrefix("@")
        if (clean.length < 2) { onResult(emptyList()); return }
        db.collection("users")
            .orderBy("username")
            .startAt(clean)
            .endAt(clean + "\uf8ff")
            .limit(15)
            .get()
            .addOnSuccessListener { snap ->
                val found = snap.documents.mapNotNull { doc ->
                    if (doc.id in existingIds) return@mapNotNull null
                    GroupMemberUi(
                        uid = doc.id,
                        name = doc.getString("name") ?: doc.getString("username") ?: "Без имени",
                        username = doc.getString("username") ?: "",
                        avatarUrl = doc.getString("avatarUrl"),
                        useCustomAvatar = doc.getBoolean("useCustomAvatar") ?: false,
                        profileIcon = doc.getString("profileIcon") ?: "ghost",
                        isPremium = doc.getBoolean("isPremium") ?: false,
                        profileGlow = doc.getString("profileGlow") ?: "purple",
                        isOwner = false, isAdmin = false, isModerator = false
                    )
                }
                onResult(found)
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    fun addMembers(chatId: String, uids: List<String>, onResult: (Boolean) -> Unit) {
        if (uids.isEmpty()) { onResult(false); return }
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "participants" to FieldValue.arrayUnion(*uids.toTypedArray()),
                    "members" to FieldValue.arrayUnion(*uids.toTypedArray())
                )
            )
            .addOnSuccessListener {
                viewModelScope.launch {
                    uids.distinct().forEach { memberUid ->
                        try {
                            db.collection("userChats")
                                .document(memberUid)
                                .collection("chats")
                                .document(chatId)
                                .set(mapOf("chatId" to chatId), SetOptions.merge())
                                .await()
                        } catch (e: Exception) {
                            Log.e("GroupMembersVM", "Ошибка создания userChats для $memberUid", e)
                        }
                    }
                    onResult(true)
                }
            }
            .addOnFailureListener { onResult(false) }
    }

    fun promoteToAdmin(chatId: String, uid: String, onResult: (Boolean) -> Unit) {
        val perms = ChatVM.AdminPermission.default() + mapOf(
            ChatVM.AdminPermission.CAN_ADD_ADMINS to true,
            ChatVM.AdminPermission.CAN_EDIT_INFO to true
        )
        db.collection("chats").document(chatId)
            .update(mapOf("admins" to FieldValue.arrayUnion(uid), "adminPermissions.$uid" to perms))
            .addOnSuccessListener { onResult(true) }
            .addOnFailureListener { onResult(false) }
    }

    fun promoteToModerator(chatId: String, uid: String, onResult: (Boolean) -> Unit) {
        val perms = mapOf(
            ChatVM.AdminPermission.CAN_POST to true,
            ChatVM.AdminPermission.CAN_DELETE_MESSAGES to true,
            ChatVM.AdminPermission.CAN_BAN_USERS to true,
            ChatVM.AdminPermission.CAN_ADD_ADMINS to false,
            ChatVM.AdminPermission.CAN_EDIT_INFO to false,
            ChatVM.AdminPermission.CAN_INVITE_USERS to true
        )
        db.collection("chats").document(chatId)
            .update(mapOf("admins" to FieldValue.arrayUnion(uid), "adminPermissions.$uid" to perms))
            .addOnSuccessListener { onResult(true) }
            .addOnFailureListener { onResult(false) }
    }

    fun demoteAdmin(chatId: String, uid: String, onResult: (Boolean, String?) -> Unit) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "admins" to FieldValue.arrayRemove(uid),
                    "adminPermissions.$uid" to FieldValue.delete()
                )
            )
            .addOnSuccessListener { onResult(true, null) }
            .addOnFailureListener { e -> onResult(false, e.localizedMessage) }
    }

    fun demoteModerator(chatId: String, uid: String, onResult: (Boolean) -> Unit) {
        demoteAdmin(chatId, uid) { success, _ -> onResult(success) }
    }

    fun kickMember(chatId: String, uid: String, onResult: (Boolean, String?) -> Unit) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "participants" to FieldValue.arrayRemove(uid),
                    "members" to FieldValue.arrayRemove(uid),
                    "admins" to FieldValue.arrayRemove(uid),
                    "adminPermissions.$uid" to FieldValue.delete()
                )
            )
            .addOnSuccessListener {
                db.collection("userChats").document(uid).collection("chats").document(chatId).delete()
                    .addOnCompleteListener { onResult(true, null) }
            }
            .addOnFailureListener { e -> onResult(false, e.localizedMessage) }
    }

    fun banMember(chatId: String, uid: String, onResult: (Boolean, String?) -> Unit) {
        db.collection("chats").document(chatId)
            .update(
                mapOf(
                    "participants" to FieldValue.arrayRemove(uid),
                    "members" to FieldValue.arrayRemove(uid),
                    "admins" to FieldValue.arrayRemove(uid),
                    "adminPermissions.$uid" to FieldValue.delete(),
                    "bannedUids" to FieldValue.arrayUnion(uid)
                )
            )
            .addOnSuccessListener {
                db.collection("userChats").document(uid).collection("chats").document(chatId).delete()
                    .addOnCompleteListener { onResult(true, null) }
            }
            .addOnFailureListener { e -> onResult(false, e.localizedMessage) }
    }

    fun unbanMember(chatId: String, uid: String, onResult: (Boolean) -> Unit) {
        db.collection("chats").document(chatId)
            .update("bannedUids", FieldValue.arrayRemove(uid))
            .addOnSuccessListener { onResult(true) }
            .addOnFailureListener { onResult(false) }
    }

    fun generateInviteLink(chatId: String, onResult: (String?) -> Unit) {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val code = (1..10).map { chars.random() }.joinToString("")
        db.collection("chats").document(chatId)
            .update("inviteCode", code)
            .addOnSuccessListener { onResult(code) }
            .addOnFailureListener { onResult(null) }
    }

    override fun onCleared() {
        super.onCleared()
        chatListener?.remove()
    }
}

private const val EFFECT_REPLAY_FRESH_MS = 30_000L
private const val EFFECT_REPLAY_MIN_INTERVAL_MS = 1_500L
private const val MESSAGE_CACHE_LIMIT = 300
private const val MESSAGE_PAGE_SIZE = 120