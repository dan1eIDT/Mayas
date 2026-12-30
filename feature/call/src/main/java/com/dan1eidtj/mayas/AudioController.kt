package com.dan1eidtj.mayas

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.util.Log


interface AudioController {


    var onInterrupted: ((Boolean) -> Unit)?

    fun start()

    fun setLoudspeakerEnabled(enabled: Boolean)

    fun onWiredHeadsetStateChanged(connected: Boolean)

    fun release()
}

class SystemAudioController(
    context: Context
) : AudioController {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var previousSpeakerphoneOn = false
    private var focusRequest: AudioFocusRequest? = null






    override var onInterrupted: ((Boolean) -> Unit)? = null
    private var active = false
    private var loudspeaker = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = route()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = route()
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onInterrupted?.invoke(true)
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                route()
                onInterrupted?.invoke(false)
            }
            else -> Unit
        }
    }

    override fun start() {
        previousMode = audioManager.mode
        previousSpeakerphoneOn = audioManager.isSpeakerphoneOn

        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        requestAudioFocus()
        active = true
        loudspeaker = false
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        route()
    }

    override fun setLoudspeakerEnabled(enabled: Boolean) {
        loudspeaker = enabled
        route()
    }

    override fun onWiredHeadsetStateChanged(connected: Boolean) {
        route()
    }

    override fun release() {
        if (!active) return
        active = false
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        stopBluetooth()
        abandonAudioFocus()
        releaseProximityWakeLock()
        audioManager.isSpeakerphoneOn = previousSpeakerphoneOn
        audioManager.mode = previousMode
    }

    private fun route() {
        if (!active) return
        val headset = if (Build.VERSION.SDK_INT >= 31) {
            audioManager.availableCommunicationDevices.firstOrNull { it.type in BLUETOOTH || it.type in WIRED }
        } else {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type in BLUETOOTH || it.type in WIRED }
        }
        val vr = Build.MANUFACTURER.lowercase() in setOf("oculus", "meta", "pico")
        if (loudspeaker || headset == null) {
            stopBluetooth()
            audioManager.isSpeakerphoneOn = loudspeaker || vr
        } else if (Build.VERSION.SDK_INT >= 31) {
            audioManager.setCommunicationDevice(headset)
        } else {
            audioManager.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            if (headset.type in BLUETOOTH) {
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
            } else {
                stopBluetooth()
            }
        }
        if (vr || loudspeaker || headset != null) releaseProximityWakeLock() else acquireProximityWakeLock()
    }

    @Suppress("DEPRECATION")
    private fun stopBluetooth() {
        if (Build.VERSION.SDK_INT >= 31) {
            audioManager.clearCommunicationDevice()
        } else if (audioManager.isBluetoothScoOn) {
            audioManager.isBluetoothScoOn = false
            audioManager.stopBluetoothSco()
        }
    }

    private fun acquireProximityWakeLock() {
        if (proximityWakeLock?.isHeld == true) return
        if (powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityWakeLock = powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "Mayas:ProximityWakeLock"
            ).apply { setReferenceCounted(false) }
            proximityWakeLock?.acquire()
        }
    }

    private fun releaseProximityWakeLock() {
        proximityWakeLock?.takeIf { it.isHeld }?.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()

            focusRequest = request
            val result = audioManager.requestAudioFocus(request)
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                Log.w(TAG, "Audio focus request denied: $result")
            }
        } else {
            @Suppress("DEPRECATION")
            val result = audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            )
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                Log.w(TAG, "Audio focus request denied: $result")
            }
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }

    private companion object {
        const val TAG = "SystemAudioController"
        val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26)
        val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, 22)
    }
}