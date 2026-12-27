/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.dan1eidtj.mayas.net.LinkState
import com.dan1eidtj.mayas.net.ServerRouter
import kotlinx.coroutines.delay


@Composable
fun ConnectionBanner(modifier: Modifier = Modifier) {
    val state by ServerRouter.state.collectAsState()
    val consent by ServerRouter.emergencyConsent.collectAsState()
    val owner = LocalLifecycleOwner.current
    var previous by remember { mutableStateOf(LinkState.PRIMARY) }
    var message by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        val before = previous
        previous = state
        message = when (state) {
            LinkState.TRYING_RELAY -> R.string.link_trying_relay
            LinkState.RELAY -> R.string.link_relay
            LinkState.OFFLINE -> R.string.link_offline
            LinkState.PRIMARY -> if (before == LinkState.RELAY || before == LinkState.OFFLINE) {
                R.string.link_primary_back
            } else null
        }
        if (state != LinkState.OFFLINE) confirm = false
        if (state == LinkState.RELAY || state == LinkState.PRIMARY) {
            delay(5_000)
            message = null
        }
    }


    LaunchedEffect(state, owner) {
        if (state == LinkState.RELAY || state == LinkState.OFFLINE) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(if (state == LinkState.OFFLINE) 30_000L else 120_000L)
                    ServerRouter.probe()
                }
            }
        }
    }

    val text = message ?: return
    Surface(
        modifier = modifier.zIndex(10f).statusBarsPadding().padding(8.dp),
        color = if (state == LinkState.OFFLINE) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 4.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(if (state == LinkState.OFFLINE && consent) R.string.link_emergency_on else text), fontSize = 13.sp)
            if (state == LinkState.OFFLINE && !consent) {
                TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.link_emergency_offer)) }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.link_emergency_title)) },
            text = { Text(stringResource(R.string.link_emergency_body)) },
            confirmButton = {
                TextButton(onClick = { ServerRouter.allowEmergency(); confirm = false }) {
                    Text(stringResource(R.string.link_emergency_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.link_emergency_cancel)) }
            }
        )
    }
}
