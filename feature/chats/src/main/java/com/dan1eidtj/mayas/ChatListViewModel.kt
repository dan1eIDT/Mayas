/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature.chats.ChatListScreen

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dan1eidtj.data.ChatMuteActions
import com.dan1eidtj.data.FirestoreListenerCoordinator
import com.dan1eidtj.mayas.db.ChatEntity
import com.dan1eidtj.mayas.db.ChatRepository
import com.dan1eidtj.mayas.mesh.MeshManager
import com.dan1eidtj.data.BackendApi
import com.dan1eidtj.mayas.core_ui.Screen

import com.dan1eidtj.data.MuteState
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
data class ChatFolderData(
    val id: String,
    val name: String,
    val chatIds: List<String> = emptyList(),
    val order: Int = 0
)

class ChatListViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val MAX_CUSTOM_FOLDERS = 10
        private const val SERVER_SYNC_GRACE_MS = 15_000L
        private const val REBUILD_DEBOUNCE_MS = 80L
    }

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private val myUid: String? get() = auth.currentUser?.uid

    val syncState = MutableStateFlow(SyncState.IDLE)

    private val repository = ChatRepository(application)
    private var persistChatsJob: Job? = null
    private var offlineJob: Job? = null
    private var rebuildJob: Job? = null

    private val _chats = MutableStateFlow<List<ChatEntity>>(emptyList())
    val chats: StateFlow<List<ChatEntity>> = _chats.asStateFlow()

    private val _customFolders = MutableStateFlow<List<ChatFolderData>>(emptyList())
    val customFolders: StateFlow<List<ChatFolderData>> = _customFolders.asStateFlow()
    private var foldersListener: ListenerRegistration? = null

    private val chatDocuments = mutableMapOf<String, com.google.firebase.firestore.DocumentSnapshot>()
    private val chatDocListeners = mutableMapOf<String, ListenerRegistration>()

    private val cloudPreviewCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()



    private val _myProfile = MutableStateFlow<Map<String, Any?>>(emptyMap())
    val myProfile: StateFlow<Map<String, Any?>> = _myProfile.asStateFlow()







    private val _partnerPresence = MutableStateFlow<Map<String, Map<String, Any?>>>(emptyMap())
    val partnerPresence: StateFlow<Map<String, Map<String, Any?>>> = _partnerPresence.asStateFlow()



    private val _muteState = MutableStateFlow(MuteState())
    val muteState: StateFlow<MuteState> = _muteState.asStateFlow()



    private val _unreadNotificationsCount = MutableStateFlow(0)
    val unreadNotificationsCount: StateFlow<Int> = _unreadNotificationsCount.asStateFlow()

    private var chatsListener: ListenerRegistration? = null
    private var myProfileListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null
    private val partnerListeners = mutableMapOf<String, ListenerRegistration>()

    private var listeningUid: String? = null




    private val teardown: () -> Unit = { stopListening() }




    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val uid = firebaseAuth.currentUser?.uid
        if (uid != listeningUid) {
            stopListening()
            if (uid != null) startListening()
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
        FirestoreListenerCoordinator.register(teardown, persistent = true)
        startListening()
    }

    private fun removeStaleChatIndex(uid: String, chatId: String) {
        db.collection("userChats")
            .document(uid)
            .collection("chats")
            .document(chatId)
            .delete()
            .addOnFailureListener {
                Log.w("ChatListVM", "Не удалось удалить протухший userChats индекс $chatId", it)
            }
    }

    fun startListening() {
        val uid = myUid ?: return
        if (uid == listeningUid && chatsListener != null) return

        stopListening()
        listeningUid = uid
        syncState.value = SyncState.SYNCING

        viewModelScope.launch {
            val cached = repository.loadCachedChats()
            if (cached.isNotEmpty()) {
                _chats.update { current -> if (current.isEmpty()) cached else current }
            }
        }

        myProfileListener = db.collection("users").document(uid)
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.e("ChatListVM", "Ошибка снапшота своего профиля", error)
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    _muteState.value = MuteState.from(doc)
                    _myProfile.value = mapOf(
                        "name" to (doc.getString("name") ?: doc.getString("username") ?: "Я"),
                        "avatarUrl" to (doc.getString("avatarUrl") ?: ""),
                        "profileIcon" to (doc.getString("profileIcon") ?: "ghost"),
                        "profileGlow" to (doc.getString("profileGlow") ?: "purple"),
                        "useCustomAvatar" to (doc.getBoolean("useCustomAvatar") ?: false),
                        "activity" to (doc.getString("activity") ?: "в сети"),
                        "isPremium" to (doc.getBoolean("isPremium") ?: false),
                        "avatarFrame" to (doc.getString("avatarFrame") ?: "none"),
                        "nameColor" to (doc.getString("nameColor") ?: "gold"),
                        "bannerUrl" to (doc.getString("bannerUrl") ?: ""),
                        "bannerStyle" to (doc.getString("bannerStyle") ?: "none"),
                        "bannerPlacement" to (doc.getString("bannerPlacement") ?: "PROFILE_ONLY"),
                        "emoji" to (doc.getString("emojiStatus") ?: ""),
                        "isGroup" to false,
                        "verification" to runCatching { com.dan1eidtj.data.VerificationInfo.fromMap(doc.data) }.getOrDefault(com.dan1eidtj.data.VerificationInfo())
                    )
                }
            }

        foldersListener = db.collection("users").document(uid)
            .collection("chatFolders")
            .orderBy("order")
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    Log.e("ChatListVM", "Ошибка снапшота папок чатов", error)
                    return@addSnapshotListener
                }
                _customFolders.value = snap?.documents?.mapNotNull { doc ->
                    val name = doc.getString("name") ?: return@mapNotNull null
                    ChatFolderData(
                        id = doc.id,
                        name = name,
                        chatIds = (doc.get("chatIds") as? List<*>)
                            ?.filterIsInstance<String>()
                            ?: emptyList(),
                        order = (doc.getLong("order") ?: 0L).toInt()
                    )
                } ?: emptyList()
            }




        notificationsListener = db.collection("users").document(uid)
            .collection("notifications")
            .whereEqualTo("isRead", false)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("ChatListVM", "Ошибка снапшота уведомлений", error)
                    return@addSnapshotListener
                }
                _unreadNotificationsCount.value = snapshot?.size() ?: 0
            }

        chatsListener = db.collection("userChats")
            .document(uid)
            .collection("chats")



            .addSnapshotListener(MetadataChanges.INCLUDE) { indexSnapshot, error ->
                if (error != null) {
                    offlineJob?.cancel()
                    Log.e("ChatListVM", "Ошибка снапшота userChats", error)
                    val firestoreError = error as? FirebaseFirestoreException
                    val hasNetworkCause = generateSequence(error as Throwable?) { it.cause }
                        .any { it is IOException }

                    syncState.value = when {
                        firestoreError?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                                firestoreError?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                                hasNetworkCause -> SyncState.SERVER_UNAVAILABLE
                        else -> SyncState.ERROR
                    }
                    return@addSnapshotListener
                }

                if (indexSnapshot == null) return@addSnapshotListener

                offlineJob?.cancel()
                if (indexSnapshot.metadata.isFromCache) {


                    syncState.value = SyncState.SYNCING
                    offlineJob = viewModelScope.launch {
                        delay(SERVER_SYNC_GRACE_MS)
                        if (syncState.value == SyncState.SYNCING) {
                            syncState.value = SyncState.SERVER_UNAVAILABLE
                        }
                    }
                } else {
                    syncState.value = SyncState.ONLINE
                }

                val currentChatIds = indexSnapshot.documents
                    .map { it.id }
                    .toSet()

                if (!indexSnapshot.metadata.isFromCache) {
                    viewModelScope.launch(Dispatchers.IO) {
                        repository.pruneChats(currentChatIds.toList())
                    }
                }

                val removedChatIds = chatDocListeners.keys - currentChatIds

                removedChatIds.forEach { chatId ->
                    chatDocListeners[chatId]?.remove()
                    chatDocListeners.remove(chatId)
                    chatDocuments.remove(chatId)
                }

                if (removedChatIds.isNotEmpty()) {
                    scheduleRebuild(uid)
                }

                currentChatIds.forEach { chatId ->
                    if (!chatDocListeners.containsKey(chatId)) {
                        chatDocListeners[chatId] = db.collection("chats")
                            .document(chatId)
                            .addSnapshotListener { chatDoc, chatError ->
                                if (chatError != null) {
                                    Log.e(
                                        "ChatListVM",
                                        "Ошибка снапшота чата $chatId",
                                        chatError
                                    )
                                    if (chatError.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                        chatDocListeners[chatId]?.remove()
                                        chatDocListeners.remove(chatId)
                                        chatDocuments.remove(chatId)
                                        removeStaleChatIndex(uid, chatId)
                                        scheduleRebuild(uid)
                                    }
                                    return@addSnapshotListener
                                }

                                if (chatDoc == null || !chatDoc.exists()) {
                                    chatDocuments.remove(chatId)
                                    scheduleRebuild(uid)
                                    return@addSnapshotListener
                                }

                                val participants =
                                    (chatDoc.get("participants") as? List<*>)
                                        ?.filterIsInstance<String>()
                                        ?: emptyList()

                                if (!participants.contains(uid)) {
                                    chatDocListeners[chatId]?.remove()
                                    chatDocListeners.remove(chatId)
                                    chatDocuments.remove(chatId)
                                    removeStaleChatIndex(uid, chatId)
                                    scheduleRebuild(uid)
                                    return@addSnapshotListener
                                }

                                chatDocuments[chatId] = chatDoc

                                val partnerUids = chatDocuments.values
                                    .mapNotNull { doc ->
                                        val type = doc.getString("type") ?: "DIRECT"
                                        val isGroup =
                                            type == "GROUP" ||
                                                    (doc.getBoolean("isGroup") ?: false) ||
                                                    type == "CHANNEL" ||
                                                    type == "SAVED"

                                        if (isGroup) {
                                            null
                                        } else {
                                            (doc.get("participants") as? List<*>)
                                                ?.filterIsInstance<String>()
                                                ?.firstOrNull { it != uid }
                                        }
                                    }
                                    .toSet()

                                val toRemove = partnerListeners.keys - partnerUids
                                toRemove.forEach { partnerUid ->
                                    partnerListeners[partnerUid]?.remove()
                                    partnerListeners.remove(partnerUid)
                                    _partnerPresence.value =
                                        _partnerPresence.value - partnerUid
                                }

                                partnerUids.forEach { partnerUid ->
                                    if (!partnerListeners.containsKey(partnerUid)) {
                                        partnerListeners[partnerUid] =
                                            db.collection("users")
                                                .document(partnerUid)
                                                .addSnapshotListener { userDoc, userError ->
                                                    if (userError != null) {
                                                        Log.e(
                                                            "ChatListVM",
                                                            "Ошибка снапшота партнёра $partnerUid",
                                                            userError
                                                        )
                                                        return@addSnapshotListener
                                                    }

                                                    if (userDoc == null || !userDoc.exists()) {
                                                        return@addSnapshotListener
                                                    }






                                                    val lastSeenMode = userDoc.getString("privacy_last_seen") ?: "all"
                                                    val hiddenLastSeenFrom = (userDoc.get("privacy_last_seen_hidden_from") as? List<*>)
                                                        ?.filterIsInstance<String>()?.toSet().orEmpty()
                                                    val lastSeenAllowed = when (lastSeenMode) {
                                                        "custom" -> myUid.orEmpty() !in hiddenLastSeenFrom
                                                        "all" -> true
                                                        else -> false
                                                    }
                                                    val photoAllowed =
                                                        (userDoc.getString("privacy_photo") ?: "all") == "all"

                                                    val presence = mapOf(
                                                        "lastSeen" to if (lastSeenAllowed) userDoc.getTimestamp("lastSeen") else null,
                                                        "isInvisible" to (userDoc.getBoolean("isInvisible") ?: false),
                                                        "typing" to userDoc.get("typing"),
                                                        "activity" to (userDoc.getString("activity") ?: ""),
                                                        "name" to (
                                                                userDoc.getString("name")
                                                                    ?: userDoc.getString("username")
                                                                    ?: "Аноним"
                                                                ),
                                                        "avatarUrl" to if (photoAllowed) userDoc.getString("avatarUrl") else null,
                                                        "profileIcon" to (userDoc.getString("profileIcon") ?: "ghost"),
                                                        "useCustomAvatar" to if (photoAllowed) (userDoc.getBoolean("useCustomAvatar") ?: false) else false,
                                                        "profileGlow" to (userDoc.getString("profileGlow") ?: "purple"),
                                                        "isPremium" to (userDoc.getBoolean("isPremium") ?: false),
                                                        "avatarFrame" to (userDoc.getString("avatarFrame") ?: "none"),
                                                        "nameColor" to (userDoc.getString("nameColor") ?: "gold"),
                                                        "isGroup" to false,
                                                        "emoji" to userDoc.getString("emojiStatus"),
                                                        "statusTagDisplayMode" to (userDoc.getString("statusTagDisplayMode") ?: "BOTH"),
                                                        "activeChannelTag" to userDoc.get("activeChannelTag"),
                                                        "verification" to runCatching { com.dan1eidtj.data.VerificationInfo.fromMap(userDoc.data) }.getOrDefault(com.dan1eidtj.data.VerificationInfo())
                                                    )

                                                    if (_partnerPresence.value[partnerUid] == presence) return@addSnapshotListener

                                                    _partnerPresence.value = _partnerPresence.value + (partnerUid to presence)

                                                    scheduleRebuild(uid)
                                                }
                                    }
                                }

                                scheduleRebuild(uid)
                            }
                    }
                }
            }
    }


    private suspend fun refreshCloudChatPreviews() {
        val pending = chatDocuments.values.mapNotNull { doc ->
            val messageId = doc.getString("lastMessageId")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if ((doc.getLong("lastMessageCloudEncryptionVersion") ?: 0L) <= 0L) return@mapNotNull null
            val cached = cloudPreviewCache[doc.id]
            if (cached?.first == messageId) null else doc.id to messageId
        }
        if (pending.isEmpty()) return
        val previews = withContext(Dispatchers.IO) { BackendApi.decryptCloudChatPreviews(pending.map { it.first }) }
        pending.forEach { (chatId, messageId) ->
            previews[chatId]?.let { cloudPreviewCache[chatId] = messageId to it }
        }
    }

    private fun scheduleRebuild(uid: String) {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            delay(REBUILD_DEBOUNCE_MS)
            runCatching { refreshCloudChatPreviews() }
                .onFailure { Log.w("ChatListVM", "Не удалось обновить Cloud Chat превью", it) }
            rebuildChatEntities(uid)
        }
    }


    private fun resolveLastMessagePreview(doc: com.google.firebase.firestore.DocumentSnapshot): String? {
        val raw = doc.getString("lastMessage")
        val lastId = doc.getString("lastMessageId").orEmpty()
        if ((doc.getLong("lastMessageCloudEncryptionVersion") ?: 0L) > 0L) {
            val cached = cloudPreviewCache[doc.id]
            if (cached?.first == lastId) return cached.second
            return if (java.util.Locale.getDefault().language == "ru") "Новое сообщение" else "New message"
        }
        return raw
    }

    private fun rebuildChatEntities(uid: String) {
        val entities = chatDocuments.values.mapNotNull { doc ->
            try {
                val type = doc.getString("type") ?: "DIRECT"
                val isSavedMessages = type == "SAVED"
                val isGroup = isSavedMessages ||
                        type == "GROUP" ||
                        type == "CHANNEL" ||
                        (doc.getBoolean("isGroup") ?: false)

                val participants = (doc.get("participants") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()

                val partnerUid = if (!isGroup) {
                    participants.firstOrNull { it != uid }
                } else {
                    null
                }

                val partner = partnerUid?.let { _partnerPresence.value[it] }

                val resolvedGroupAvatar =
                    doc.getString("groupAvatarUrl")
                        ?: doc.getString("groupAvatar")

                ChatEntity(
                    chatId = doc.id,
                    isGroup = isGroup,
                    chatType = type,
                    groupName = doc.getString("groupName") ?: doc.getString("title"),
                    groupAvatarUrl = resolvedGroupAvatar,
                    groupIcon = doc.getString("profileIcon") ?: doc.getString("groupIcon"),
                    groupProfileGlow = doc.getString("profileGlow") ?: "purple",
                    useCustomAvatar = if (isGroup) {
                        !resolvedGroupAvatar.isNullOrBlank()
                    } else {
                        doc.getBoolean("useCustomAvatar") ?: false
                    },
                    lastMessage = resolveLastMessagePreview(doc),
                    unreadCount = (doc.getLong("unreadCount_$uid") ?: 0L).toInt(),
                    updatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
                    description = doc.getString("description"),
                    ownerId = doc.getString("ownerId"),
                    adminsList = (doc.get("admins") as? List<*>)
                        ?.filterIsInstance<String>()
                        ?: emptyList(),
                    isPublic = doc.getBoolean("isPublic") ?: false,
                    isPinned = doc.getBoolean("pinned_$uid") ?: false,
                    partnerUid = partnerUid,
                    partnerName = partner?.get("name") as? String,
                    partnerAvatarUrl = partner?.get("avatarUrl") as? String,
                    partnerProfileIcon = partner?.get("profileIcon") as? String ?: "ghost",
                    partnerProfileGlow = partner?.get("profileGlow") as? String ?: "purple",
                    partnerUseCustomAvatar = partner?.get("useCustomAvatar") as? Boolean ?: false,
                    partnerIsPremium = partner?.get("isPremium") as? Boolean ?: false,
                    partnerAvatarFrame = partner?.get("avatarFrame") as? String ?: "none",
                    partnerNameColor = partner?.get("nameColor") as? String ?: "gold",
                    partnerEmoji = partner?.get("emoji") as? String,
                    typingText = null,
                    isSavedMessages = isSavedMessages,
                    draftText = doc.getString("draft_$uid")
                )
            } catch (e: Exception) {
                Log.e("ChatListVM", "Ошибка конвертации чата ${doc.id}", e)
                null
            }
        }

        val sorted = entities.sortedByDescending { it.updatedAt }
        _chats.value = sorted
        MeshManager.setKnownContactUids(
            sorted.asSequence().filter { !it.isGroup }.mapNotNull { it.partnerUid }.toSet()
        )
        persistChats(sorted)
    }

    private fun persistChats(list: List<ChatEntity>) {
        if (list.isEmpty()) return
        persistChatsJob?.cancel()
        persistChatsJob = viewModelScope.launch(Dispatchers.IO) {
            delay(400)
            repository.upsertChats(list)
        }
    }

    fun stopListening() {
        chatsListener?.remove()
        chatsListener = null
        offlineJob?.cancel()
        persistChatsJob?.cancel()
        rebuildJob?.cancel()
        rebuildJob = null

        chatDocListeners.values.forEach { it.remove() }
        chatDocListeners.clear()
        chatDocuments.clear()
        cloudPreviewCache.clear()
        _chats.value = emptyList()

        myProfileListener?.remove()
        myProfileListener = null
        notificationsListener?.remove()
        notificationsListener = null
        foldersListener?.remove()
        foldersListener = null
        _customFolders.value = emptyList()
        partnerListeners.values.forEach { it.remove() }
        partnerListeners.clear()
        listeningUid = null
        _myProfile.value = emptyMap()
        _muteState.value = MuteState()
        _partnerPresence.value = emptyMap()
        _unreadNotificationsCount.value = 0
        syncState.value = SyncState.IDLE
    }

    override fun onCleared() {
        super.onCleared()
        auth.removeAuthStateListener(authStateListener)
        FirestoreListenerCoordinator.unregister(teardown)
        stopListening()
    }





    fun setMassMute(active: Boolean): Boolean {
        val uid = myUid ?: return false
        if (active) {


            if (syncState.value != SyncState.ONLINE) return false
            ChatMuteActions.enableMassMute(uid, chatDocuments.keys.toList())
        } else {
            ChatMuteActions.disableMassMute(uid)
        }
        return true
    }

    fun setChatsMuted(chatIds: Collection<String>, muted: Boolean) {
        val uid = myUid ?: return
        ChatMuteActions.setChatsMuted(uid, chatIds, muted, massActive = _muteState.value.massActive)
    }

    fun setMuteNewChatsInMassMode(include: Boolean) {
        val uid = myUid ?: return
        ChatMuteActions.setMuteNewChatsInMassMode(uid, include)
    }

    fun createFolder(name: String, chatIds: List<String>, onError: (String) -> Unit = {}) {
        val uid = myUid ?: return
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        if (_customFolders.value.size >= MAX_CUSTOM_FOLDERS) {
            onError("limit")
            return
        }
        val col = db.collection("users").document(uid).collection("chatFolders")
        col.document().set(
            mapOf(
                "name" to trimmed,
                "chatIds" to chatIds,
                "order" to _customFolders.value.size
            )
        ).addOnFailureListener { e ->
            Log.e("ChatListVM", "Ошибка создания папки", e)
            onError("failed")
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val uid = myUid ?: return
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        db.collection("users").document(uid).collection("chatFolders").document(folderId)
            .update("name", trimmed)
            .addOnFailureListener { e -> Log.e("ChatListVM", "Ошибка переименования папки", e) }
    }

    fun updateFolderChats(folderId: String, chatIds: List<String>) {
        val uid = myUid ?: return
        db.collection("users").document(uid).collection("chatFolders").document(folderId)
            .update("chatIds", chatIds)
            .addOnFailureListener { e -> Log.e("ChatListVM", "Ошибка обновления чатов папки", e) }
    }

    fun deleteFolder(folderId: String) {
        val uid = myUid ?: return
        db.collection("users").document(uid).collection("chatFolders").document(folderId)
            .delete()
            .addOnFailureListener { e -> Log.e("ChatListVM", "Ошибка удаления папки", e) }
    }

    fun moveFolder(folderId: String, direction: Int) {
        val uid = myUid ?: return
        val current = _customFolders.value.sortedBy { it.order }
        val index = current.indexOfFirst { it.id == folderId }
        val targetIndex = index + direction
        if (index == -1 || targetIndex < 0 || targetIndex >= current.size) return
        val reordered = current.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(targetIndex, moved)
        val col = db.collection("users").document(uid).collection("chatFolders")
        val batch = db.batch()
        reordered.forEachIndexed { i, folder -> batch.update(col.document(folder.id), "order", i) }
        batch.commit().addOnFailureListener { e -> Log.e("ChatListVM", "Ошибка изменения порядка папок", e) }
    }

    fun openOrCreateDirectChat(
        myUid: String,
        partnerUid: String,
        onError: ((Exception) -> Unit)? = null,
        onReady: (String) -> Unit
    ) {
        if (myUid.isBlank() || partnerUid.isBlank() || myUid == partnerUid) {
            onError?.invoke(IllegalArgumentException("invalid_chat_participants"))
            return
        }

        val chatId = Screen.getChatId(myUid, partnerUid)
        val chatRef = db.collection("chats").document(chatId)
        viewModelScope.launch {
            try {
                val creationResult = db.runTransaction { transaction ->
                    val existingChat = transaction.get(chatRef)
                    if (existingChat.exists()) return@runTransaction "EXISTS"

                    val myProfile = transaction.get(db.collection("users").document(myUid))
                    val partnerProfile = transaction.get(db.collection("users").document(partnerUid))
                    if (!myProfile.exists() || !partnerProfile.exists()) {
                        return@runTransaction "PROFILE_MISSING"
                    }

                    val myBlocked = (myProfile.get("blocked") as? List<*>)
                        ?.filterIsInstance<String>()
                        .orEmpty()
                    val partnerBlocked = (partnerProfile.get("blocked") as? List<*>)
                        ?.filterIsInstance<String>()
                        .orEmpty()
                    if (partnerUid in myBlocked || myUid in partnerBlocked) {
                        return@runTransaction "BLOCKED"
                    }

                    transaction.set(
                        chatRef,
                        mapOf(
                            "type" to "DIRECT",
                            "participants" to listOf(myUid, partnerUid),
                            "lastMessage" to "",
                            "lastSenderId" to "",
                            "updatedAt" to FieldValue.serverTimestamp(),
                            "typing" to mapOf(myUid to false, partnerUid to false),
                            "unreadCount_$myUid" to 0,
                            "unreadCount_$partnerUid" to 0
                        )
                    )
                    "CREATED"
                }.await()

                if (creationResult == "BLOCKED") {
                    throw IllegalStateException("blocked")
                }
                if (creationResult == "PROFILE_MISSING") {
                    throw IllegalStateException("profile_missing")
                }

                db.collection("userChats")
                    .document(myUid)
                    .collection("chats")
                    .document(chatId)
                    .set(mapOf("chatId" to chatId), SetOptions.merge())
                    .await()

                db.collection("userChats")
                    .document(partnerUid)
                    .collection("chats")
                    .document(chatId)
                    .set(mapOf("chatId" to chatId), SetOptions.merge())
                    .await()

                onReady(chatId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatListVM", "Ошибка создания чата", e)
                onError?.invoke(e)
            }
        }
    }

    fun findPublicChannelByUsername(username: String, onResult: (Map<String, Any?>?) -> Unit) {
        val query = username.lowercase().trim().removePrefix("@")
        if (query.isBlank()) { onResult(null); return }

        db.collection("chats")
            .whereEqualTo("username", query)
            .whereEqualTo("type", "CHANNEL")
            .whereEqualTo("isPublic", true)
            .limit(1)
            .get()
            .addOnSuccessListener { snap ->
                val doc = snap.documents.firstOrNull()
                if (doc == null) {
                    onResult(null)
                } else {
                    val data = doc.data?.toMutableMap() ?: mutableMapOf()
                    data["chatId"] = doc.id
                    onResult(data)
                }
            }
            .addOnFailureListener { e ->
                Log.e("ChatListVM", "Ошибка поиска канала", e)
                onResult(null)
            }
    }

    fun joinPublicChannel(chatId: String, myUid: String, onSuccess: (String) -> Unit, onError: (String) -> Unit) {
        db.collection("chats").document(chatId)
            .update(
                "participants", FieldValue.arrayUnion(myUid),
                "members", FieldValue.arrayUnion(myUid),
                "unreadCount_$myUid", 0
            )
            .addOnSuccessListener { onSuccess(chatId) }
            .addOnFailureListener { e ->
                Log.e("ChatListVM", "Ошибка подписки на канал", e)
                onError(e.localizedMessage ?: "Не удалось подписаться")
            }
    }
}

enum class SyncState { IDLE, SYNCING, ONLINE, OFFLINE, SERVER_UNAVAILABLE, ERROR }