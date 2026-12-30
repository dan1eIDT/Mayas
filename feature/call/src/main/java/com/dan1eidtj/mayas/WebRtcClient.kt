/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.mayas

import android.content.Context
import org.webrtc.RtpTransceiver
import org.webrtc.MediaStreamTrack
import org.webrtc.VideoTrack
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription


interface WebRtcClient {

    suspend fun prepare() = Unit

    fun restartIce() = Unit

    fun init(listener: Listener)


    fun startLocalAudio()


    fun createOffer()


    fun createAnswer(remoteOfferSdp: String)


    fun setRemoteAnswer(remoteAnswerSdp: String)


    fun addRemoteIceCandidate(candidate: IceCandidateData)


    fun setMuted(muted: Boolean)
    fun setHeld(held: Boolean)

    fun close()

    interface Listener {

        fun onLocalIceCandidate(candidate: IceCandidateData)


        fun onLocalOfferCreated(sdp: String)


        fun onLocalAnswerCreated(sdp: String)


        fun onRemoteDescriptionSet()


        fun onIceConnected()


        fun onIceFailed()

        fun onIceDisconnected() = Unit

        fun onNetworkChanged() = Unit

        fun onError(message: String)
    }
}

class WebRtcClientImpl(
    private val appContext: Context
) : WebRtcClient {

    private var cached: com.dan1eidtj.data.IceConfig? = null
    private var cachedUntil = 0L

    override suspend fun prepare() {
        if (android.os.SystemClock.elapsedRealtime() < cachedUntil) return
        val fresh = kotlinx.coroutines.withTimeoutOrNull(4_000) {
            try {
                com.dan1eidtj.data.BackendApi.iceConfig()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "ice config failed", e)
                null
            }
        }
        if (fresh == null || fresh.servers.isEmpty()) {
            cached = null
            return
        }
        cached = fresh
        cachedUntil = android.os.SystemClock.elapsedRealtime() + fresh.ttlSeconds.coerceIn(60, 3600) * 500
    }

    private fun iceServers(): List<PeerConnection.IceServer> {
        val remote = cached?.servers.orEmpty().mapNotNull { server ->
            runCatching {
                PeerConnection.IceServer.builder(server.urls)
                    .setUsername(server.username)
                    .setPassword(server.credential)
                    .createIceServer()
            }.getOrNull()
        }
        return remote + PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
    }

    private var eglBase: EglBase? = null
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var listener: WebRtcClient.Listener? = null

    private val closeLock = Any()

    private var adm: org.webrtc.audio.JavaAudioDeviceModule? = null
    private var news: org.webrtc.DataChannel? = null
    private var spin: android.hardware.display.DisplayManager.DisplayListener? = null
    private var networkWatch: android.net.ConnectivityManager.NetworkCallback? = null
    private var audioSender: org.webrtc.RtpSender? = null
    private var videoSender: org.webrtc.RtpSender? = null
    private var screenCapturer: org.webrtc.ScreenCapturerAndroid? = null
    private var screenSource: org.webrtc.VideoSource? = null
    private var screenTrack: VideoTrack? = null
    private var screenHelper: org.webrtc.SurfaceTextureHelper? = null
    private var remoteAudio: org.webrtc.AudioTrack? = null

    override fun init(listener: WebRtcClient.Listener) {
        close()

        this.listener = listener
        watchNetwork()
        Krutilki.load(appContext)
        Zamochnaya.client = this

        val initOptions = PeerConnectionFactory.InitializationOptions
            .builder(appContext)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)

        val eglBaseInstance = EglBase.create()
        eglBase = eglBaseInstance

        adm = org.webrtc.audio.JavaAudioDeviceModule.builder(appContext)
            .setAudioBufferCallback { buffer, format, channels, rate, bytes, time ->
                Podslushka.mix(buffer, format, channels, rate, bytes)
                time
            }
            .createAudioDeviceModule()
        peerConnectionFactory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBaseInstance.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBaseInstance.eglBaseContext))
            .createPeerConnectionFactory()

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers()).apply {
            if (cached?.relayOnly == true) iceTransportsType = PeerConnection.IceTransportsType.RELAY
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        peerConnection = peerConnectionFactory?.createPeerConnection(
            rtcConfig,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    listener.onLocalIceCandidate(
                        IceCandidateData(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
                    )
                }

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
                    when (newState) {
                        PeerConnection.IceConnectionState.CONNECTED -> listener.onIceConnected()
                        PeerConnection.IceConnectionState.DISCONNECTED -> listener.onIceDisconnected()



                        PeerConnection.IceConnectionState.FAILED -> listener.onIceFailed()
                        else -> Unit
                    }
                }

                override fun onAddStream(stream: MediaStream) {



                }

                override fun onSignalingChange(newState: PeerConnection.SignalingState) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
                override fun onRemoveStream(stream: MediaStream) = Unit
                override fun onDataChannel(dataChannel: org.webrtc.DataChannel) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddTrack(
                    receiver: org.webrtc.RtpReceiver,
                    streams: Array<out MediaStream>
                ) {
                    when (val track = receiver.track()) {
                        is VideoTrack -> Zamochnaya.remoteVideo.value = track
                        is org.webrtc.AudioTrack -> {
                            remoteAudio = track
                            track.setVolume(Krutilki.volume.toDouble())
                        }
                    }






                }
            }
        )
    }

    private fun openNews() {
        val channel = peerConnection?.createDataChannel(
            "news",
            org.webrtc.DataChannel.Init().apply {
                negotiated = true
                id = 1
            }
        ) ?: return
        channel.registerObserver(object : org.webrtc.DataChannel.Observer {
            override fun onBufferedAmountChange(previous: Long) = Unit
            override fun onStateChange() {
                if (channel.state() == org.webrtc.DataChannel.State.OPEN) shout()
            }
            override fun onMessage(buffer: org.webrtc.DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                when (String(bytes)) {
                    "live" -> Zamochnaya.theirs.value = true
                    "off" -> Zamochnaya.theirs.value = false
                    "watch" -> { wanted = true; gate() }
                    "skip" -> { wanted = false; gate() }
                }
            }
        })
        news = channel
    }

    private var wanted = false
    private var watching = false

    private fun shout() {
        say(if (screenCapturer != null) "live" else "off")
        say(if (watching) "watch" else "skip")
    }

    private fun say(text: String) {
        runCatching {
            news?.send(org.webrtc.DataChannel.Buffer(java.nio.ByteBuffer.wrap(text.toByteArray()), false))
        }
    }

    fun setWatching(on: Boolean) {
        watching = on
        say(if (on) "watch" else "skip")
    }

    private fun gate() {
        runCatching {
            val sender = videoSender ?: return
            val parameters = sender.parameters
            parameters.encodings.forEach { it.active = wanted }
            sender.parameters = parameters
        }
    }

    private fun captureSize(): Pair<Int, Int> {
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        displays().getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        val long = maxOf(metrics.widthPixels, metrics.heightPixels)
        val scale = minOf(1f, Kinoshnik.picked.side.toFloat() / long)
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return 1280 to 720
        return (metrics.widthPixels * scale).toInt() / 16 * 16 to (metrics.heightPixels * scale).toInt() / 16 * 16
    }

    private fun displays() =
        appContext.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager

    private fun tune(sender: org.webrtc.RtpSender) {
        val params = sender.parameters
        params.degradationPreference =
            if (Kinoshnik.picked.fps > 30) org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
            else org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
        params.encodings.forEach {
            it.maxBitrateBps = Kinoshnik.picked.bitrate
            it.maxFramerate = Kinoshnik.picked.fps
        }
        sender.parameters = params
    }

    override fun startLocalAudio() {
        if (news == null) openNews()
        rebuildMic()
    }

    fun rebuildMic() {
        val factory = peerConnectionFactory ?: return
        val constraints = MediaConstraints().apply {
            fun flag(name: String, on: Boolean) =
                mandatory.add(MediaConstraints.KeyValuePair(name, on.toString()))
            flag("googEchoCancellation", Krutilki.echo)
            flag("googNoiseSuppression", Krutilki.noise && !Podslushka.active)
            flag("googAutoGainControl", Krutilki.gain && !Podslushka.active)
            flag("googHighpassFilter", Krutilki.noise && !Podslushka.active)
        }
        val source = factory.createAudioSource(constraints)
        val track = factory.createAudioTrack(LOCAL_AUDIO_TRACK_ID, source)
        track.setEnabled(localAudioTrack?.enabled() ?: true)
        val oldTrack = localAudioTrack
        val oldSource = localAudioSource
        val sender = audioSender
        if (sender == null) {
            audioSender = peerConnection?.addTrack(track, listOf(LOCAL_STREAM_ID))
        } else {
            sender.setTrack(track, false)
        }
        localAudioTrack = track
        localAudioSource = source
        oldTrack?.dispose()
        oldSource?.dispose()
    }

    fun pulse(result: (Pulse) -> Unit) = synchronized(closeLock) {
        runCatching {
            peerConnection?.getStats { report ->
                var mine = 0.0
                var theirs = 0.0
                var ping: Int? = null
                var frames = 0L
                for (stat in report.statsMap.values) {
                    val m = stat.members
                    val level = m["audioLevel"] as? Double ?: 0.0
                    when {
                        stat.type == "media-source" && m["kind"] == "audio" -> mine = level
                        stat.type == "inbound-rtp" && m["kind"] == "audio" -> theirs = level
                        stat.type == "inbound-rtp" && m["kind"] == "video" ->
                            frames = (m["framesDecoded"] as? Number)?.toLong() ?: 0L
                        stat.type == "candidate-pair" && m["nominated"] == true ->
                            ping = (m["currentRoundTripTime"] as? Double)?.let { (it * 1000).toInt() }
                    }
                }
                result(Pulse(mine > 0.02, theirs > 0.02, ping, frames))
            }
        }
        Unit
    }

    fun setRemoteVolume(volume: Float) {
        remoteAudio?.setVolume(volume.toDouble())
    }

    val eglContext: EglBase.Context? get() = eglBase?.eglBaseContext

    fun startDemo(permission: android.content.Intent) {
        val factory = peerConnectionFactory ?: return
        val sender = videoSender ?: error("нет видеоканала")
        stopDemo()
        val capturer = org.webrtc.ScreenCapturerAndroid(
            permission,
            object : android.media.projection.MediaProjection.Callback() {
                override fun onStop() {
                    appContext.stopService(android.content.Intent(appContext, Podglyadyvatel::class.java))
                }
            }
        )
        val helper = org.webrtc.SurfaceTextureHelper.create("demka", eglContext)
        val source = factory.createVideoSource(true)
        capturer.initialize(helper, appContext, source.capturerObserver)
        var size = captureSize()
        capturer.startCapture(size.first, size.second, Kinoshnik.picked.fps)
        val track = factory.createVideoTrack("mayas-demka", source)
        sender.setTrack(track, false)
        tune(sender)
        gate()
        screenCapturer = capturer
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val listener = object : android.hardware.display.DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId != android.view.Display.DEFAULT_DISPLAY) return
                    val next = captureSize()
                    if (next == size) return
                    size = next
                    screenCapturer?.changeCaptureFormat(next.first, next.second, Kinoshnik.picked.fps)
                }
            }
            displays().registerDisplayListener(listener, android.os.Handler(android.os.Looper.getMainLooper()))
            spin = listener
        }
        screenHelper = helper
        screenSource = source
        screenTrack = track
        capturer.mediaProjection?.let { Podslushka.start(it) }
        rebuildMic()
        Zamochnaya.sharing.value = true
        shout()
    }

    fun stopDemo() {
        val capturer = screenCapturer ?: return
        screenCapturer = null
        spin?.let { displays().unregisterDisplayListener(it) }
        spin = null
        shout()
        Podslushka.stop()
        videoSender?.setTrack(null, false)
        runCatching { capturer.stopCapture() }
        capturer.dispose()
        screenTrack?.dispose()
        screenSource?.dispose()
        screenHelper?.dispose()
        screenTrack = null
        screenSource = null
        screenHelper = null
        Zamochnaya.sharing.value = false
        rebuildMic()
    }

    private var restarting = false

    override fun restartIce() {
        restarting = true
        createOffer()
    }

    private fun connectivity() =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager

    private fun watchNetwork() {
        if (networkWatch != null) return
        val watch = object : android.net.ConnectivityManager.NetworkCallback() {
            private var current: android.net.Network? = null

            override fun onAvailable(network: android.net.Network) {
                val previous = current
                current = network
                if (previous != null && previous != network) listener?.onNetworkChanged()
            }
        }
        runCatching { connectivity().registerDefaultNetworkCallback(watch) }
            .onSuccess { networkWatch = watch }
    }

    override fun createOffer() {
        val connection = peerConnection ?: return

        val constraints = MediaConstraints()
        if (restarting) {
            restarting = false
            constraints.mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        }

        if (videoSender == null) {
            videoSender = connection.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                RtpTransceiver.RtpTransceiverInit(
                    RtpTransceiver.RtpTransceiverDirection.SEND_RECV,
                    listOf(LOCAL_STREAM_ID)
                )
            )?.sender
            Zamochnaya.canShare.value = videoSender != null
        }

        connection.createOffer(
            object : SdpObserverAdapter() {

                override fun onCreateSuccess(sdp: SessionDescription?) {
                    if (sdp == null) {
                        listener?.onError("createOffer returned null SDP")
                        return
                    }
                    connection.setLocalDescription(
                        object : SdpObserverAdapter() {
                            override fun onSetSuccess() {
                                listener?.onLocalOfferCreated(
                                    sdp.description
                                )
                            }
                            override fun onSetFailure(error: String?) {
                                listener?.onError(
                                    "setLocalDescription OFFER failed: $error"
                                )
                            }
                        },
                        sdp
                    )
                }
                override fun onCreateFailure(error: String?) {
                    listener?.onError(
                        "createOffer failed: $error"
                    )
                }
            },
            constraints
        )
    }

    override fun createAnswer(remoteOfferSdp: String) {
        val connection = peerConnection ?: return


        connection.setRemoteDescription(
            object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    listener?.onRemoteDescriptionSet()
                    connection.transceivers
                        .firstOrNull { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }
                        ?.let {
                            it.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                            videoSender = it.sender
                            Zamochnaya.canShare.value = true
                        }
                    val constraints = MediaConstraints()
                    connection.createAnswer(
                        object : SdpObserverAdapter() {
                            override fun onCreateSuccess(
                                sdp: SessionDescription?
                            ) {
                                if (sdp == null) {
                                    listener?.onError(
                                        "createAnswer returned null SDP"
                                    )
                                    return
                                }
                                connection.setLocalDescription(
                                    object : SdpObserverAdapter() {

                                        override fun onSetSuccess() {

                                            listener?.onLocalAnswerCreated(
                                                sdp.description
                                            )
                                        }
                                        override fun onSetFailure(
                                            error: String?
                                        ) {
                                            listener?.onError(
                                                "setLocalDescription ANSWER failed: $error"
                                            )
                                        }
                                    },
                                    sdp
                                )
                            }
                            override fun onCreateFailure(
                                error: String?
                            ) {
                                listener?.onError(
                                    "createAnswer failed: $error"
                                )
                            }
                        },
                        constraints
                    )
                }
                override fun onSetFailure(
                    error: String?
                ) {
                    listener?.onError(
                        "setRemoteDescription OFFER failed: $error")
                }
            },
            SessionDescription(
                SessionDescription.Type.OFFER,
                remoteOfferSdp
            )
        )
    }

    override fun setRemoteAnswer(remoteAnswerSdp: String) {
        if (peerConnection?.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return
        peerConnection?.setRemoteDescription(
            object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    listener?.onRemoteDescriptionSet()
                }
                override fun onSetFailure(error: String?) {
                    listener?.onError("setRemoteDescription(answer) failed: $error")
                }
            },
            SessionDescription(SessionDescription.Type.ANSWER, remoteAnswerSdp)
        )
    }

    override fun addRemoteIceCandidate(candidate: IceCandidateData) {
        peerConnection?.addIceCandidate(
            IceCandidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
        )
    }

    private var userMuted = false
    private var held = false

    override fun setMuted(muted: Boolean) {
        userMuted = muted
        adm?.setMicrophoneMute(userMuted || held)
    }

    override fun setHeld(held: Boolean) {
        this.held = held
        adm?.setMicrophoneMute(userMuted || held)
        adm?.setSpeakerMute(held)
    }

    override fun close() {
        synchronized(closeLock) {


            if (peerConnectionFactory == null && peerConnection == null && localAudioTrack == null) {
                return
            }

            appContext.stopService(android.content.Intent(appContext, Podglyadyvatel::class.java))
            runCatching { stopDemo() }
            Zamochnaya.reset()
            audioSender = null
            videoSender = null
            wanted = false
            watching = false
            remoteAudio = null

            networkWatch?.let { runCatching { connectivity().unregisterNetworkCallback(it) } }
            networkWatch = null

            runCatching {
                news?.unregisterObserver()
                news?.close()
                news?.dispose()
            }
            news = null

            runCatching { peerConnection?.close() }
                .onFailure { android.util.Log.w(TAG, "peerConnection.close() failed", it) }
            runCatching { peerConnection?.dispose() }
                .onFailure { android.util.Log.w(TAG, "peerConnection.dispose() failed", it) }
            peerConnection = null



            runCatching { localAudioTrack?.dispose() }
                .onFailure { android.util.Log.w(TAG, "localAudioTrack.dispose() failed", it) }
            localAudioTrack = null

            runCatching { localAudioSource?.dispose() }
                .onFailure { android.util.Log.w(TAG, "localAudioSource.dispose() failed", it) }
            localAudioSource = null




            runCatching { peerConnectionFactory?.dispose() }
                .onFailure { android.util.Log.w(TAG, "peerConnectionFactory.dispose() failed", it) }
            peerConnectionFactory = null
            adm?.release()
            adm = null

            runCatching { eglBase?.release() }
                .onFailure { android.util.Log.w(TAG, "eglBase.release() failed", it) }
            eglBase = null

            listener = null
        }
    }


    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    private companion object {
        const val TAG = "WebRtcClientImpl"
        const val LOCAL_AUDIO_TRACK_ID = "mayas-local-audio"
        const val LOCAL_STREAM_ID = "mayas-local-stream"
    }
}

data class Pulse(val me: Boolean = false, val them: Boolean = false, val ping: Int? = null, val frames: Long = 0)
