package com.dan1eidtj.mayas

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.dan1eidtj.mayas.core_ui.ui.components.UserAvatarView
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

private val Night = Color(0xFF111214)
private val Tile = Color(0xFF1E1F22)
private val Knob = Color(0xFF35373C)
private val Green = Color(0xFF23A55A)
private val Red = Color(0xFFF23F43)

internal val deafened = mutableStateOf(false)
internal var skipPip = false

@Composable
fun CallScreen(
    state: CallScreenState,
    onAccept: () -> Unit,
    onDeclineOrEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onMinimize: (() -> Unit)? = null
) {
    if (state !is CallScreenState.Active) return
    val context = LocalContext.current
    val canShare by Zamochnaya.canShare.collectAsState()
    val sharing by Zamochnaya.sharing.collectAsState()
    val remote by Zamochnaya.remoteVideo.collectAsState()
    var pulse by remember { mutableStateOf(Pulse()) }
    val live by Zamochnaya.theirs.collectAsState()
    var picking by remember { mutableStateOf(false) }
    val reconnecting by Zamochnaya.reconnecting.collectAsState()
    var watching by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var deaf by deafened
    val vr = isVr()
    LaunchedEffect(watching) { Zamochnaya.client?.setWatching(watching) }
    DisposableEffect(Unit) { onDispose { Zamochnaya.client?.setWatching(false) } }
    var settings by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            Zamochnaya.client?.pulse { pulse = it }
            delay(500)
            if (deaf) Zamochnaya.client?.setRemoteVolume(0f)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) onAccept()
    }
    val screenLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        skipPip = false
        val data = it.data
        if (it.resultCode == Activity.RESULT_OK && data != null) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, Podglyadyvatel::class.java).putExtra("permission", data)
            )
        }
    }

    LaunchedEffect(live) {
        if (!live) {
            watching = false
            full = false
        }
    }

    val track = remote
    if (full && watching && track != null) {
        FullStream(track) { full = false }
        return
    }

    Column(
        Modifier.fillMaxSize().background(Night).systemBarsPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            onMinimize?.let {
                IconButton(onClick = it) { Icon(Icons.Filled.KeyboardArrowDown, "Свернуть", tint = Color.White) }
            }
            Column(Modifier.weight(1f)) {
                Text(state.peerId, color = Color.White, fontSize = 18.sp)
                Text(
                    if (reconnecting) "Переподключение..." else state.statusText,
                    color = if (reconnecting) Color(0xFFF0B232) else Color.Gray,
                    fontSize = 13.sp
                )
            }
            pulse.ping?.let {
                val color = if (it < 100) Green else if (it < 250) Color(0xFFF0B232) else Red
                Icon(Icons.Filled.SignalCellularAlt, null, tint = color)
                Text(" $it мс", color = color, fontSize = 13.sp)
            }
        }

        if (live && track != null) {
            Box(
                Modifier.fillMaxWidth().weight(1.4f).clip(RoundedCornerShape(16.dp)).background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (watching) {
                    Stream(track, Modifier.fillMaxSize())
                    Row(Modifier.align(Alignment.BottomEnd)) {
                        TextButton(onClick = { watching = false }) { Text("Выйти", color = Color.White) }
                        TextButton(onClick = { full = true }) { Text("На весь экран", color = Color.White) }
                    }
                } else {
                    Button(onClick = { watching = true; full = vr }) { Text("Смотреть стрим") }
                }
            }
        }

        Person(state, pulse.them, Modifier.fillMaxWidth().weight(1f))

        Box(
            Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(16.dp)).background(Tile)
                .border(2.dp, if (pulse.me && !state.isMuted) Green else Color.Transparent, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (sharing) "Ты · в эфире" else if (deaf) "Ты · оглох" else if (state.isMuted) "Ты · в муте" else "Ты",
                color = Color.White
            )
        }

        if (!state.isEnded) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Tile).padding(12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                if (state.isIncoming) {
                    Round(Icons.Filled.CallEnd, "Отклонить", Red, onClick = onDeclineOrEnd)
                    Round(Icons.Filled.Call, "Принять", Green) {
                        val mic = Manifest.permission.RECORD_AUDIO
                        if (context.checkSelfPermission(mic) == PackageManager.PERMISSION_GRANTED) onAccept()
                        else micLauncher.launch(mic)
                    }
                } else {
                    Round(
                        if (state.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, "Микрофон",
                        if (state.isMuted) Red else Knob
                    ) {
                        if (deaf) {
                            deaf = false
                            Zamochnaya.client?.setRemoteVolume(Krutilki.volume)
                        }
                        onToggleMute()
                    }
                    Round(Icons.Filled.HeadsetOff, "Оглохнуть", if (deaf) Red else Knob) {
                        deaf = !deaf
                        Zamochnaya.client?.setRemoteVolume(if (deaf) 0f else Krutilki.volume)
                        if (deaf != state.isMuted) onToggleMute()
                    }
                    Round(Icons.Filled.VolumeUp, "Динамик", if (state.isSpeakerOn) Green else Knob, onClick = onToggleSpeaker)
                    if (canShare) {
                        Round(Icons.Filled.ScreenShare, "Демка", if (sharing) Green else Knob) {
                            if (sharing) {
                                context.stopService(Intent(context, Podglyadyvatel::class.java))
                            } else {
                                picking = true
                            }
                        }
                    }
                    Round(Icons.Filled.Tune, "Звук", Knob) { settings = true }
                    Round(Icons.Filled.CallEnd, "Завершить", Red, onClick = onDeclineOrEnd)
                }
            }
        }
    }
    if (settings) KrutilkiSheet { settings = false }
    if (picking) KinoshnikDialog(onClose = { picking = false }) {
        picking = false
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenLauncher.also { skipPip = true }.launch(manager.createScreenCaptureIntent())
    }
}

@Composable
private fun Person(state: CallScreenState.Active, talking: Boolean, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Tile), contentAlignment = Alignment.Center) {
        val ring by animateColorAsState(if (talking) Green else Color.Transparent, label = "ring")
        Box(Modifier.border(3.dp, ring, CircleShape).padding(6.dp)) {
            UserAvatarView(
                avatarUrl = state.avatarUrl,
                useCustomAvatar = state.useCustomAvatar,
                profileIcon = state.profileIcon,
                profileGlow = state.profileGlow,
                isPremium = state.isPremium,
                frameType = state.avatarFrame,
                size = 96.dp
            )
        }
        Text(state.peerId, color = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.85f else 1f, spring(dampingRatio = 0.4f), label = "press")
    val tint by animateColorAsState(color, label = "color")
    Box(
        Modifier.size(48.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .clip(CircleShape)
            .background(tint)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = Color.White)
    }
}
