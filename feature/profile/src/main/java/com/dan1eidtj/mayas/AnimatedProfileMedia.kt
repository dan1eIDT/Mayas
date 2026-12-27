/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.dan1eidtj.profile.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.max

internal enum class AnimatedMediaError(val messageRes: Int) {
    UNREADABLE(R.string.animated_error_unreadable),
    NOT_ANIMATED(R.string.animated_error_not_animated),
    TOO_LARGE(R.string.animated_error_too_large),
    TOO_BIG_DIMENSIONS(R.string.animated_error_dimensions),
    TOO_LONG(R.string.animated_error_too_long)
}

internal sealed class AnimatedMediaResult {
    class Image(val bytes: ByteArray, val contentType: String, val extension: String) : AnimatedMediaResult()
    class Video(val videoFile: File, val posterFile: File) : AnimatedMediaResult()
    class Failed(val error: AnimatedMediaError) : AnimatedMediaResult()
}

internal object AnimatedProfileMedia {
    private const val MAX_AVATAR_IMAGE_BYTES = 5 * 1024 * 1024
    private const val MAX_BANNER_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_AVATAR_VIDEO_BYTES = 8 * 1024 * 1024
    private const val MAX_BANNER_VIDEO_BYTES = 15 * 1024 * 1024
    private const val MAX_AVATAR_SIDE = 1024
    private const val MAX_BANNER_SIDE = 2048
    private const val MAX_AVATAR_VIDEO_SIDE = 1080
    private const val MAX_BANNER_VIDEO_SIDE = 1920
    private const val MAX_AVATAR_VIDEO_MS = 10_000L
    private const val MAX_BANNER_VIDEO_MS = 15_000L
    private const val POSTER_MAX_SIDE = 1024

    val pickerMimeTypes: Array<String> = arrayOf("image/gif", "image/webp", "video/mp4")

    suspend fun read(context: Context, uri: Uri, forBanner: Boolean): AnimatedMediaResult =
        withContext<AnimatedMediaResult>(Dispatchers.IO) {
            val readLimit = (if (forBanner) MAX_BANNER_VIDEO_BYTES else MAX_AVATAR_VIDEO_BYTES) + 1
            val bytes = try {
                context.contentResolver.openInputStream(uri)?.use { readLimited(it, readLimit) }
            } catch (e: Exception) {
                null
            } ?: return@withContext AnimatedMediaResult.Failed(AnimatedMediaError.UNREADABLE)

            val type = detect(bytes) ?: return@withContext AnimatedMediaResult.Failed(AnimatedMediaError.NOT_ANIMATED)
            if (type.isVideo) readVideo(context, bytes, forBanner) else readImage(bytes, type, forBanner)
        }

    suspend fun isAnimated(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val head = try {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it, 64) }
        } catch (e: Exception) {
            null
        }
        head?.let(::detect)?.isVideo == false
    }

    private fun readImage(bytes: ByteArray, type: DetectedType, forBanner: Boolean): AnimatedMediaResult {
        val limit = if (forBanner) MAX_BANNER_IMAGE_BYTES else MAX_AVATAR_IMAGE_BYTES
        if (bytes.size > limit) return AnimatedMediaResult.Failed(AnimatedMediaError.TOO_LARGE)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return AnimatedMediaResult.Failed(AnimatedMediaError.UNREADABLE)
        }
        val maxSide = if (forBanner) MAX_BANNER_SIDE else MAX_AVATAR_SIDE
        if (max(bounds.outWidth, bounds.outHeight) > maxSide) {
            return AnimatedMediaResult.Failed(AnimatedMediaError.TOO_BIG_DIMENSIONS)
        }
        return AnimatedMediaResult.Image(bytes, type.contentType, type.extension)
    }

    private fun readVideo(context: Context, bytes: ByteArray, forBanner: Boolean): AnimatedMediaResult {
        val limit = if (forBanner) MAX_BANNER_VIDEO_BYTES else MAX_AVATAR_VIDEO_BYTES
        if (bytes.size > limit) return AnimatedMediaResult.Failed(AnimatedMediaError.TOO_LARGE)

        val stamp = System.nanoTime()
        val videoFile = File(context.cacheDir, "profile_video_$stamp.mp4")
        val posterFile = File(context.cacheDir, "profile_video_poster_$stamp.jpg")
        val retriever = MediaMetadataRetriever()
        try {
            videoFile.writeBytes(bytes)
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (durationMs <= 0L || width <= 0 || height <= 0) {
                return fail(videoFile, posterFile, AnimatedMediaError.UNREADABLE)
            }
            val maxMs = if (forBanner) MAX_BANNER_VIDEO_MS else MAX_AVATAR_VIDEO_MS
            if (durationMs > maxMs) return fail(videoFile, posterFile, AnimatedMediaError.TOO_LONG)
            val maxSide = if (forBanner) MAX_BANNER_VIDEO_SIDE else MAX_AVATAR_VIDEO_SIDE
            if (max(width, height) > maxSide) return fail(videoFile, posterFile, AnimatedMediaError.TOO_BIG_DIMENSIONS)

            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return fail(videoFile, posterFile, AnimatedMediaError.UNREADABLE)
            val scaled = scaleDown(frame)
            posterFile.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            if (scaled !== frame) scaled.recycle()
            frame.recycle()
            return AnimatedMediaResult.Video(videoFile, posterFile)
        } catch (e: Exception) {
            return fail(videoFile, posterFile, AnimatedMediaError.UNREADABLE)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun fail(videoFile: File, posterFile: File, error: AnimatedMediaError): AnimatedMediaResult {
        videoFile.delete()
        posterFile.delete()
        return AnimatedMediaResult.Failed(error)
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val side = max(bitmap.width, bitmap.height)
        if (side <= POSTER_MAX_SIDE) return bitmap
        val ratio = POSTER_MAX_SIDE.toFloat() / side
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private class DetectedType(val contentType: String, val extension: String, val isVideo: Boolean)

    private fun detect(bytes: ByteArray): DetectedType? {
        if (bytes.size < 32) return null
        val head = String(bytes, 0, 6, Charsets.ISO_8859_1)
        if (head == "GIF87a" || head == "GIF89a") return DetectedType("image/gif", "gif", false)
        val riff = String(bytes, 0, 4, Charsets.ISO_8859_1)
        val webp = String(bytes, 8, 4, Charsets.ISO_8859_1)
        val vp8x = String(bytes, 12, 4, Charsets.ISO_8859_1)
        if (riff == "RIFF" && webp == "WEBP" && vp8x == "VP8X" && (bytes[20].toInt() and 0x02) != 0) {
            return DetectedType("image/webp", "webp", false)
        }
        if (String(bytes, 4, 4, Charsets.ISO_8859_1) == "ftyp") return DetectedType("video/mp4", "mp4", true)
        return null
    }
}
