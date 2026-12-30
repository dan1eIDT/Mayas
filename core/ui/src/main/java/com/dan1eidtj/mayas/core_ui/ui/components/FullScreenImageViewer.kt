/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.core_ui.ui.components

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.rememberCoroutineScope
import com.dan1eidtj.mayas.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun FullScreenImageViewer(
    imageUrl: String,
    onDismiss: () -> Unit,
    onDownload: ((String) -> Unit)? = null,
    onShare: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val download: ((String) -> Unit)? = onDownload ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        { source ->
            if (!saving) {
                saving = true
                scope.launch {
                    val saved = saveImageToGallery(context, source)
                    Toast.makeText(
                        context,
                        if (saved) R.string.image_saved else R.string.image_save_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                    saving = false
                }
            }
        }
    } else {
        null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {

        var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
        var panOffset by remember(imageUrl) { mutableStateOf(Offset.Zero) }
        var dragY by remember(imageUrl) { mutableFloatStateOf(0f) }
        var isDragging by remember(imageUrl) { mutableStateOf(false) }
        var reloadKey by remember(imageUrl) { mutableIntStateOf(0) }
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        var imageIntrinsicSize by remember(imageUrl) { mutableStateOf(Size.Unspecified) }

        fun maxPanForScale(targetScale: Float): Offset {
            val width = containerSize.width.toFloat()
            val height = containerSize.height.toFloat()
            if (width <= 0f || height <= 0f) return Offset.Zero
            if (!imageIntrinsicSize.isSpecified || imageIntrinsicSize.width <= 0f || imageIntrinsicSize.height <= 0f) {
                return Offset(width * (targetScale - 1f) / 2f, height * (targetScale - 1f) / 2f)
            }
            val fitScale = min(width / imageIntrinsicSize.width, height / imageIntrinsicSize.height)
            val renderedWidth = imageIntrinsicSize.width * fitScale * targetScale
            val renderedHeight = imageIntrinsicSize.height * fitScale * targetScale
            return Offset(
                max(0f, (renderedWidth - width) / 2f),
                max(0f, (renderedHeight - height) / 2f)
            )
        }

        fun clampPan(candidate: Offset, targetScale: Float): Offset {
            val limit = maxPanForScale(targetScale)
            return Offset(
                candidate.x.coerceIn(-limit.x, limit.x),
                candidate.y.coerceIn(-limit.y, limit.y)
            )
        }

        val dismissThresholdPx = with(density) { 100.dp.toPx() }
        val dragProgress = (kotlin.math.abs(dragY) / dismissThresholdPx).coerceIn(0f, 1f)

        val animatedDragY by animateFloatAsState(targetValue = dragY, label = "dragY")
        val backgroundAlpha by animateFloatAsState(
            targetValue = 1f - dragProgress * 0.7f,
            label = "bgAlpha"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backgroundAlpha))
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { tapPos ->
                                if (scale > 1f) {
                                    scale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    val newScale = 2.5f
                                    scale = newScale

                                    val centerX = containerSize.width / 2f
                                    val centerY = containerSize.height / 2f
                                    val rawOffset = Offset(
                                        (centerX - tapPos.x) * (newScale - 1f),
                                        (centerY - tapPos.y) * (newScale - 1f)
                                    )
                                    panOffset = clampPan(rawOffset, newScale)
                                }
                            },
                            onTap = { if (scale <= 1f) onDismiss() }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val previousScale = scale
                            val newScale = (previousScale * zoom).coerceIn(1f, 5f)
                            if (newScale <= 1f) {
                                scale = 1f
                                panOffset = Offset.Zero
                            } else {
                                val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                val focalPoint = centroid - center
                                val scaleFactor = newScale / previousScale
                                val scaledOffset = (panOffset - focalPoint) * scaleFactor + focalPoint + pan
                                scale = newScale
                                panOffset = clampPan(scaledOffset, newScale)
                            }
                        }
                    }
                    .pointerInput(scale) {
                        if (scale <= 1f) {
                            detectVerticalDragGestures(
                                onDragStart = { isDragging = true },
                                onDragEnd = {
                                    isDragging = false
                                    if (kotlin.math.abs(dragY) > dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        dragY = 0f
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragY = 0f
                                },
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    dragY += amount
                                }
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                var isLoading by remember(imageUrl, reloadKey) { mutableStateOf(true) }
                var isError by remember(imageUrl, reloadKey) { mutableStateOf(false) }

                val painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(context)
                        .data(imageUrl)
                        .crossfade(true)
                        .setParameter("reload", reloadKey)
                        .build(),
                    onState = { state ->
                        isLoading = state is AsyncImagePainter.State.Loading
                        isError = state is AsyncImagePainter.State.Error
                        if (state is AsyncImagePainter.State.Success) {
                            imageIntrinsicSize = state.painter.intrinsicSize
                        }
                    }
                )

                Image(
                    painter = painter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val settle = 1f - dragProgress * 0.15f
                            scaleX = scale * settle
                            scaleY = scale * settle
                            translationX = panOffset.x
                            translationY = panOffset.y + if (isDragging) dragY else animatedDragY
                        }
                )

                if (isLoading) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.8f))
                }
                if (isError) {
                    Box(contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Не удалось загрузить изображение",
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            IconButton(onClick = { reloadKey++ }) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Повторить",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(4.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = Color.White)
            }

            if (onShare != null || download != null) {
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(4.dp)
                ) {
                    if (onShare != null) {
                        IconButton(onClick = { onShare(imageUrl) }) {
                            Icon(Icons.Default.Share, contentDescription = "Поделиться", tint = Color.White)
                        }
                    }
                    if (download != null) {
                        IconButton(onClick = { download(imageUrl) }) {
                            Icon(Icons.Default.Download, contentDescription = "Скачать", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private suspend fun saveImageToGallery(context: Context, source: String): Boolean =
    withContext(Dispatchers.IO) {
        val extension = source.substringBefore('?').substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Mayas_${System.currentTimeMillis()}.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, if (extension == "jpg") "image/jpeg" else "image/$extension")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Mayas")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val target = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return@withContext false
        runCatching {
            val input = when {
                source.startsWith("http") -> URL(source).openStream()
                source.startsWith("content:") || source.startsWith("file:") -> resolver.openInputStream(Uri.parse(source))
                else -> File(source).inputStream()
            } ?: error("input")
            input.use { from ->
                (resolver.openOutputStream(target) ?: error("output")).use { from.copyTo(it) }
            }
            resolver.update(target, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        }.getOrElse {
            resolver.delete(target, null, null)
            false
        }
    }