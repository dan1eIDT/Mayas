/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.core_ui.ui.components

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.dan1eidtj.mayas.storage.MediaFileCache
import com.dan1eidtj.mayas.storage.ProfileVideoMedia
import com.dan1eidtj.mayas.ui.R

@OptIn(UnstableApi::class)
@Composable
fun ProfileVideoOverlay(posterKey: String?, modifier: Modifier = Modifier) {
    val videoKey = remember(posterKey) { ProfileVideoMedia.videoKeyForPoster(posterKey) } ?: return
    val context = LocalContext.current
    val source by produceState<String?>(initialValue = null, videoKey) {
        value = runCatching { MediaFileCache.resolveModel(context, videoKey) }.getOrNull()
    }
    val resolved = source ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(resolved) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(resolved)))
            repeatMode = Player.REPEAT_MODE_ALL

            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> player.play()
                Lifecycle.Event.ON_STOP -> player.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(

        modifier = modifier.clipToBounds(),
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.profile_video_player, null) as PlayerView).also { view ->
                view.player = player
            }
        },
        update = { view -> view.player = player }
    )
}
