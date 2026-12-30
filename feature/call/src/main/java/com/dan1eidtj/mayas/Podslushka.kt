package com.dan1eidtj.mayas

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Podslushka {
    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null

    val active: Boolean
        @Synchronized get() = projection != null

    @Synchronized
    fun start(source: MediaProjection) {
        if (Build.VERSION.SDK_INT >= 29) projection = source
    }

    @Synchronized
    fun stop() {
        projection = null
        record?.let {
            runCatching { it.stop() }
            it.release()
        }
        record = null
    }

    @SuppressLint("MissingPermission", "NewApi")
    private fun open(source: MediaProjection, channels: Int, rate: Int): AudioRecord? = runCatching {
        val mask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val config = AudioPlaybackCaptureConfiguration.Builder(source)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(mask)
            .build()
        val min = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(format)
            .setBufferSizeInBytes(min * 2)
            .build()
            .apply { startRecording() }
    }.getOrNull()

    @Synchronized
    fun mix(mic: ByteBuffer, format: Int, channels: Int, rate: Int, bytes: Int) {
        val source = projection ?: return
        if (format != AudioFormat.ENCODING_PCM_16BIT || bytes <= 0) return
        val input = record ?: open(source, channels, rate)?.also { record = it } ?: return
        val phone = ByteArray(bytes)
        val read = input.read(phone, 0, bytes, AudioRecord.READ_NON_BLOCKING)
        if (read <= 0) return
        val extra = ByteBuffer.wrap(phone).order(ByteOrder.nativeOrder())
        val out = mic.duplicate().order(ByteOrder.nativeOrder())
        for (i in 0 until read - 1 step 2) {
            val sum = out.getShort(i) + extra.getShort(i)
            out.putShort(i, sum.coerceIn(-32768, 32767).toShort())
        }
    }
}
