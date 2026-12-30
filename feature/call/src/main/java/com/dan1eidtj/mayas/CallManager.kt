/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.mayas

import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.retryWhen
import android.Manifest
import android.util.Log
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import com.dan1eidtj.mayas.WebRtcClient
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class CallManager(
    private val callRepository: CallRepository,
    private val webRtcClient: WebRtcClient,
    private val audioController: AudioController,
    private val callFeedbackController: CallFeedbackController,
    private val callPushNotifier: CallPushNotifier,
    private val currentUserIdProvider: () -> String,
    private val showError: (String) -> Unit,
) {

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var dialing = false
    private var lastDeadCallId: String? = null
    private var dropJob: Job? = null
    private var lastOffer: String? = null
    private var connectedAt = 0L
    private var declined = false
    private var busy = false
    private var lastAnswer: String? = null
    private var activeCallJob: Job? = null
    private var incomingCallsJob: Job? = null
    private var remoteCandidatesJob: Job? = null

    companion object {
        private const val OFFER_WAIT_TIMEOUT_MS = 15_000L
        private const val REJECTED_DISPLAY_DELAY_MS = 2000L
    }

    private var currentRole: CallParticipantRole? = null
    private var remoteAnswerApplied = false
    private var remoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidateData>()



    private var wasConnectedThisCall = false
    private var missedCallLogged = false

    private val db by lazy { FirebaseFirestore.getInstance() }

    private var acceptingCallId: String? = null

    private val resetLock = Any()

    private val _callState = MutableStateFlow(CallState.IDLE)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _callError = MutableStateFlow<String?>(null)
    val callError: StateFlow<String?> = _callError.asStateFlow()
    private val _activeCall = MutableStateFlow<CallSession?>(null)
    val activeCall: StateFlow<CallSession?> = _activeCall.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(false)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    init {
        audioController.onInterrupted = { held -> webRtcClient.setHeld(held) }
        managerScope.launch {
            _callState.collectLatest { state ->
                when (state) {
                    CallState.OUTGOING, CallState.RINGING, CallState.INCOMING -> {
                        kotlinx.coroutines.delay(45_000)
                        if (acceptingCallId == null) {
                            if (currentRole == CallParticipantRole.CALLER) showError("Не отвечает")
                            endCall()
                        }
                    }
                    CallState.CONNECTING -> {
                        kotlinx.coroutines.delay(30_000)
                        showError("Не удалось соединиться. Попробуйте другую сеть.")
                        endCall()
                    }
                    else -> Unit
                }
            }
        }
    }

    private val webRtcListener = object : WebRtcClient.Listener {
        override fun onLocalIceCandidate(candidate: IceCandidateData) {
            val callId = _activeCall.value?.callId ?: return
            val role = currentRole ?: return
            managerScope.launch {
                callRepository.addIceCandidate(callId, role, candidate)
            }
        }

        override fun onLocalOfferCreated(sdp: String) {
            val callId = _activeCall.value?.callId ?: return
            managerScope.launch {
                callRepository.updateOffer(callId, sdp)
            }
        }

        override fun onLocalAnswerCreated(sdp: String) {
            val callId = _activeCall.value?.callId ?: return
            managerScope.launch {
                callRepository.updateAnswer(callId, sdp)
            }
        }

        override fun onRemoteDescriptionSet() {
            managerScope.launch {
                remoteDescriptionSet = true
                pendingRemoteCandidates.forEach { webRtcClient.addRemoteIceCandidate(it) }
            }
        }

        @RequiresPermission(Manifest.permission.VIBRATE)
        override fun onIceConnected() {
            val callId = _activeCall.value?.callId ?: return
            wasConnectedThisCall = true
            if (connectedAt == 0L) connectedAt = android.os.SystemClock.elapsedRealtime()
            dropJob?.cancel()
            Zamochnaya.reconnecting.value = false
            callFeedbackController.stop()

            managerScope.launch {
                callRepository.updateCallState(callId, CallState.CONNECTED).onFailure { error ->
                    Log.e("CallManager", "Не удалось обновить статус звонка на CONNECTED", error)
                    showError("Звонок соединён, но статус не синхронизировался с сервером.")
                }
            }
        }

        override fun onIceFailed() {
            reconnect()
        }

        override fun onIceDisconnected() {
            reconnect()
        }

        override fun onNetworkChanged() {
            managerScope.launch {
                if (!wasConnectedThisCall) return@launch
                dropJob?.cancel()
                dropJob = null
                reconnect()
            }
        }

        override fun onError(message: String) {
            showError(message)
            endCall()
        }
    }

    private fun reconnect() {
        managerScope.launch {
            val callId = _activeCall.value?.callId ?: return@launch
            if (dropJob?.isActive == true) return@launch
            Zamochnaya.reconnecting.value = true
            dropJob = managerScope.launch {
                kotlinx.coroutines.delay(1_500)
                repeat(4) {
                    if (_activeCall.value?.callId != callId) return@launch
                    if (currentRole == CallParticipantRole.CALLER) webRtcClient.restartIce()
                    kotlinx.coroutines.delay(8_000)
                }
                showError("Связь потеряна")
                endCall()
            }
        }
    }

    fun startListeningForIncomingCalls() {
        incomingCallsJob?.cancel()
        incomingCallsJob = managerScope.launch {
            callRepository.observeIncomingCalls(currentUserIdProvider())
                .retryWhen { error, _ ->
                    Log.w("CallManager", "incoming listener died", error)
                    kotlinx.coroutines.delay(5_000)
                    true
                }
                .collect { session ->
                val current = _activeCall.value
                if (session != null && current != null && current.callId != session.callId) {
                    managerScope.launch { callRepository.markBusy(session.callId) }
                }
                if (session != null && current == null && !dialing && session.callId != lastDeadCallId) {
                    val age = System.currentTimeMillis() - session.createdAt
                    if (age > 120_000) {
                        managerScope.launch { callRepository.deleteCall(session.callId) }
                        return@collect
                    }
                    if (!canCommunicateWith(session.callerId, reportError = false)) {
                        Log.i("CallManager", "Входящий звонок ${session.callId} отброшен из-за блокировки")
                        callRepository.updateCallState(session.callId, CallState.REJECTED)
                        callRepository.deleteCall(session.callId)
                        return@collect
                    }
                    if (_activeCall.value != null || dialing) return@collect

                    _activeCall.value = session
                    _callState.value = CallState.INCOMING
                    currentRole = CallParticipantRole.RECEIVER
                    wasConnectedThisCall = false
                    missedCallLogged = false
                    callFeedbackController.startIncoming()
                    attachToCall(session.callId)
                }
            }
        }
    }

    fun stopListeningForIncomingCalls() {
        incomingCallsJob?.cancel()
        incomingCallsJob = null
    }

    fun startOutgoingCall(receiverId: String, type: CallType) {
        managerScope.launch {
            if (dialing || _activeCall.value != null) return@launch
            dialing = true
            if (!canCommunicateWith(receiverId, reportError = true)) {
                dialing = false
                return@launch
            }
            webRtcClient.prepare()
            val result = callRepository.createOutgoingCall(
                callerId = currentUserIdProvider(),
                receiverId = receiverId,
                type = type
            )
            dialing = false
            result.onSuccess { session ->
                _activeCall.value = session
                _callState.value = CallState.OUTGOING
                currentRole = CallParticipantRole.CALLER
                callFeedbackController.startOutgoing()
                managerScope.launch {
                    when (val result = callPushNotifier.notifyIncomingCall(session)) {
                        is PushNotifyResult.Success -> {
                            Log.d(
                                "CallManager",
                                "Пуш отправлен"
                            )
                        }

                        is PushNotifyResult.Error -> {
                            showError(
                                "⚠️ ${result.message}\n\n" +
                                        "Попросите собеседника открыть приложение " +
                                        "или свяжитесь другим способом."
                            )
                        }
                    }
                }
                audioController.start()

                webRtcClient.init(webRtcListener)
                webRtcClient.startLocalAudio()
                webRtcClient.createOffer()

                observeRemoteCandidates(session.callId, fromRole = CallParticipantRole.RECEIVER)
                attachToCall(session.callId)
            }.onFailure { error ->
                Log.e("CallManager", "startOutgoingCall failed1", error)
                if (error.message == "CALL_BLOCKED") {
                    showError("Звонок недоступен: один из пользователей заблокировал другого.")
                } else {
                    showError("Не удалось позвонить. Проверьте интернет.")
                }
                callFeedbackController.stop()
                _callState.value = CallState.ENDED
                _activeCall.value = null
            }
        }
    }

    private suspend fun canCommunicateWith(peerUid: String, reportError: Boolean): Boolean {
        val currentUid = currentUserIdProvider()
        if (currentUid.isBlank() || peerUid.isBlank() || currentUid == peerUid) {
            if (reportError) showError("Не удалось начать звонок: некорректный собеседник.")
            return false
        }
        return try {
            val currentProfile = db.collection("users").document(currentUid).get().await()
            val peerProfile = db.collection("users").document(peerUid).get().await()
            val blockedByMe = (currentProfile.get("blocked") as? List<*>)?.contains(peerUid) == true
            val blockedMe = (peerProfile.get("blocked") as? List<*>)?.contains(currentUid) == true
            if (blockedByMe || blockedMe) {
                if (reportError) showError("Звонок недоступен: один из пользователей заблокировал другого.")
                false
            } else {
                true
            }
        } catch (error: Exception) {
            Log.e("CallManager", "Не удалось проверить блокировку перед звонком", error)
            if (reportError) showError("Не удалось проверить блокировку. Повторите попытку.")
            false
        }
    }

    fun acceptCall(callId: String) {

        if (acceptingCallId == callId) {
            Log.d("CallManager", "acceptCall($callId) проигнорирован — уже в процессе/принят")
            return
        }
        acceptingCallId = callId

        callFeedbackController.stop()

        managerScope.launch {
            currentRole = CallParticipantRole.RECEIVER
            webRtcClient.prepare()
            if (lastDeadCallId == callId) return@launch
            remoteDescriptionSet = false
            remoteAnswerApplied = false
            pendingRemoteCandidates.clear()

            val cachedSession = _activeCall.value?.takeIf { it.callId == callId }
            val session = cachedSession
                ?: withTimeoutOrNull(OFFER_WAIT_TIMEOUT_MS) {
                    callRepository.observeCall(callId).first { it != null }
                }

            if (session == null) {
                resetLocalState()
                return@launch
            }

            _activeCall.value = session

            if (cachedSession == null) {
                attachToCall(callId)
            }

            audioController.start()

            webRtcClient.init(webRtcListener)
            webRtcClient.startLocalAudio()
            observeRemoteCandidates(callId, fromRole = CallParticipantRole.CALLER)

            val offer = session.offer
                ?: withTimeoutOrNull(OFFER_WAIT_TIMEOUT_MS) {
                    callRepository.observeCall(callId).first { it?.offer != null }?.offer
                }

            if (offer == null) {
                endCall()
                return@launch
            }

            lastOffer = offer
            webRtcClient.createAnswer(offer)

            callRepository.updateCallState(callId, CallState.CONNECTING).onFailure { error ->
                Log.e("CallManager", "Не удалось обновить статус звонка на CONNECTING", error)
                showError("Не удалось подключиться к звонку. Проверьте соединение и попробуйте снова.")
                endCall()
            }
        }
    }

    fun endCall() {
        managerScope.launch {
            val session = _activeCall.value ?: return@launch
            lastDeadCallId = session.callId
            tryLogMissedCall(session)
            resetLocalState()
            managerScope.launch {
                callRepository.updateCallState(session.callId, CallState.ENDED)
                callRepository.deleteCall(session.callId)
            }
        }
    }

    fun toggleMute() {
        val newValue = !_isMuted.value
        webRtcClient.setMuted(newValue)
        _isMuted.value = newValue
    }

    fun toggleSpeaker() {
        val newValue = !_isSpeakerOn.value
        audioController.setLoudspeakerEnabled(newValue)
        _isSpeakerOn.value = newValue
    }

    fun rejectCall() {
        managerScope.launch {
            val session = _activeCall.value ?: return@launch
            lastDeadCallId = session.callId
            tryLogMissedCall(session)
            activeCallJob?.cancel()
            callFeedbackController.stop()
            _callState.value = CallState.REJECTED
            managerScope.launch { callRepository.updateCallState(session.callId, CallState.REJECTED) }
            kotlinx.coroutines.delay(REJECTED_DISPLAY_DELAY_MS)
            if (_activeCall.value?.callId == session.callId) resetLocalState()
            callRepository.deleteCall(session.callId)
        }
    }

    private fun attachToCall(callId: String) {
        activeCallJob?.cancel()
        activeCallJob = managerScope.launch {
            callRepository.observeCall(callId)
                .catch { Log.w("CallManager", "call listener died", it) }
                .collect { session ->
                if (session == null) {
                    handleCallEndedRemotely()
                    return@collect
                }
                _activeCall.value = session

                _callState.value = if (currentRole == CallParticipantRole.RECEIVER &&
                    session.state == CallState.OUTGOING
                ) {
                    CallState.INCOMING
                } else {
                    session.state
                }

                val answer = session.answer
                if (currentRole == CallParticipantRole.CALLER && answer != null && answer != lastAnswer) {
                    lastAnswer = answer
                    webRtcClient.setRemoteAnswer(answer)
                }
                val offer = session.offer
                if (currentRole == CallParticipantRole.RECEIVER && lastOffer != null &&
                    offer != null && offer != lastOffer
                ) {
                    lastOffer = offer
                    webRtcClient.createAnswer(offer)
                }

                if (session.state == CallState.REJECTED) {
                    declined = true
                    busy = session.busy
                    if (busy && currentRole == CallParticipantRole.CALLER) showError("Абонент занят")
                    _callState.value = CallState.REJECTED
                    callFeedbackController.stop()
                    kotlinx.coroutines.delay(REJECTED_DISPLAY_DELAY_MS)
                    resetLocalState()
                }

                if (session.state == CallState.ENDED) {
                    handleCallEndedRemotely()
                }
            }
        }
    }

    private fun observeRemoteCandidates(callId: String, fromRole: CallParticipantRole) {
        remoteCandidatesJob?.cancel()
        remoteCandidatesJob = managerScope.launch {
            callRepository.observeIceCandidates(callId, fromRole)
                .catch { Log.w("CallManager", "ice listener died", it) }
                .collect { candidate ->
                pendingRemoteCandidates.add(candidate)
                if (remoteDescriptionSet) webRtcClient.addRemoteIceCandidate(candidate)
            }
        }
    }

    private fun handleCallEndedRemotely() {
        _activeCall.value?.let { session -> tryLogMissedCall(session) }
        resetLocalState()
    }

    private fun resetLocalState() {
        synchronized(resetLock) {
            writeHistory()
            connectedAt = 0L
            declined = false
            busy = false
            dropJob?.cancel()
            dropJob = null
            lastOffer = null
            lastAnswer = null
            activeCallJob?.cancel()
            activeCallJob = null
            remoteCandidatesJob?.cancel()
            remoteCandidatesJob = null

            callFeedbackController.stop()
            webRtcClient.setMuted(false)
            webRtcClient.setHeld(false)
            webRtcClient.close()
            audioController.release()

            currentRole = null
            remoteAnswerApplied = false
            remoteDescriptionSet = false
            pendingRemoteCandidates.clear()
            acceptingCallId = null
            wasConnectedThisCall = false
            missedCallLogged = false

            _activeCall.value = null
            _callState.value = CallState.IDLE
            _callError.value = null
            _isMuted.value = false
            _isSpeakerOn.value = false
        }
    }


    private fun writeHistory() {
        val session = _activeCall.value ?: return
        if (currentRole != CallParticipantRole.CALLER) return
        val seconds = if (connectedAt == 0L) 0 else
            ((android.os.SystemClock.elapsedRealtime() - connectedAt) / 1000).toInt()
        val status = when {
            connectedAt != 0L -> "ANSWERED"
            declined && !busy -> "DECLINED"
            else -> "MISSED"
        }
        val text = when {
            status == "ANSWERED" -> "Звонок, ${seconds.toLong().toCallDurationText()}"
            busy -> "Звонок: занято"
            status == "DECLINED" -> "Звонок отклонён"
            else -> "Пропущенный звонок"
        }
        val chatId = listOf(session.callerId, session.receiverId).sorted().joinToString("_")
        managerScope.launch {
            try {
                com.dan1eidtj.data.BackendApi.sendCloudChatMessage(
                    chatId,
                    db.collection("chats").document(chatId).collection("messages").document().id,
                    mapOf(
                        "type" to "CALL",
                        "text" to text,
                        "callType" to session.type.name,
                        "callStatus" to status,
                        "callDurationSec" to seconds
                    )
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CallManager", "call history not saved", e)
            }
        }
    }

    private fun tryLogMissedCall(session: CallSession) {
        if (missedCallLogged) return
        if (currentRole != CallParticipantRole.RECEIVER) return
        if (wasConnectedThisCall) return
        missedCallLogged = true

        val receiverId = currentUserIdProvider()
        val callerId = session.callerId
        if (callerId.isBlank() || receiverId.isBlank()) return

        managerScope.launch {
            try {
                val callerDoc = db.collection("users").document(callerId).get().await()
                val callerName = callerDoc.getString("name")
                    ?: callerDoc.getString("username")
                    ?: "Неизвестный"
                val chatId = listOf(callerId, receiverId).sorted().joinToString("_")

                db.collection("users").document(receiverId)
                    .collection("notifications")
                    .add(
                        mapOf(
                            "type" to "missed_call",
                            "title" to "Пропущенный звонок",
                            "body" to callerName,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "isRead" to false,
                            "chatId" to chatId,
                            "callerId" to callerId,
                            "callType" to session.type.name
                        )
                    ).await()
            } catch (e: Exception) {
                Log.e("CallManager", "Не удалось записать пропущенный звонок", e)
            }
        }
    }
}
