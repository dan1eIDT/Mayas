package com.dan1eidtj.mayas

import android.app.PictureInPictureParams
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun CallHost(
    callManager: CallManager,
    currentUserId: String,
    content: @Composable () -> Unit
) {
    val viewModel: CallViewModel = viewModel(factory = CallViewModelFactory(callManager, currentUserId))
    val state by viewModel.uiState.collectAsState()

    val call by callManager.callState.collectAsState()
    var minimized by remember { mutableStateOf(false) }
    var pip by remember { mutableStateOf(false) }
    val connected = call == CallState.CONNECTED
    val activity = LocalContext.current as? ComponentActivity

    DisposableEffect(activity) {
        val leave = Runnable {
            if (Build.VERSION.SDK_INT >= 26 && !skipPip && callManager.callState.value == CallState.CONNECTED) {
                runCatching { activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().build()) }
            }
        }
        val mode = Consumer<PictureInPictureModeChangedInfo> { pip = it.isInPictureInPictureMode }
        activity?.addOnUserLeaveHintListener(leave)
        activity?.addOnPictureInPictureModeChangedListener(mode)
        onDispose {
            activity?.removeOnUserLeaveHintListener(leave)
            activity?.removeOnPictureInPictureModeChangedListener(mode)
        }
    }

    LaunchedEffect(state is CallScreenState.Active) {
        if (state !is CallScreenState.Active) {
            minimized = false
            deafened.value = false
        }
    }

    val banner = minimized && state is CallScreenState.Active
    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(banner) {
            val info = state as? CallScreenState.Active
            Text(
                "Идёт звонок · ${info?.peerId.orEmpty()} · ${info?.statusText.orEmpty()}",
                color = Color.White,
                modifier = Modifier.fillMaxWidth().background(Color(0xFF23A55A))
                    .clickable { minimized = false }.statusBarsPadding().padding(10.dp)
            )
        }
        Box(Modifier.weight(1f).then(if (banner) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
            content()
        }
    }
    BackHandler(state is CallScreenState.Active && connected && !minimized) { minimized = true }









    val activeState = state as? CallScreenState.Active
    var lastActiveState by remember { mutableStateOf<CallScreenState.Active?>(null) }
    if (activeState != null) lastActiveState = activeState

    AnimatedVisibility(
        visible = activeState != null && !minimized && !pip,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(300))
    ) {
        lastActiveState?.let { screenState ->
            CallScreen(
                state = screenState,
                onAccept = viewModel::onAcceptClicked,
                onDeclineOrEnd = viewModel::onDeclineOrEndClicked,
                onToggleMute = viewModel::onMuteToggleClicked,
                onToggleSpeaker = viewModel::onSpeakerToggleClicked,
                onMinimize = if (connected) ({ minimized = true }) else null
            )
        }
    }

    if (pip && activeState != null) {
        Box(Modifier.fillMaxSize().background(Color(0xFF23A55A)), contentAlignment = Alignment.Center) {
            Text("${activeState.peerId}\n${activeState.statusText}", color = Color.White)
        }
    }
}
