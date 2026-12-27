/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.data.AccessPermissions
import com.dan1eidtj.data.AccessRepository
import com.dan1eidtj.data.AccessRoles
import com.dan1eidtj.data.AccountAccess
import com.dan1eidtj.data.BackendApi
import com.dan1eidtj.data.DiagnosticsLog
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accessState by AccessRepository.state.collectAsState()
    val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    val access = accessState.takeIf { it.uid == uid }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var running by remember { mutableStateOf(false) }
    var serverResult by remember { mutableStateOf("—") }
    var databaseResult by remember { mutableStateOf("—") }
    var syncResult by remember { mutableStateOf("—") }
    var errors by remember { mutableStateOf(DiagnosticsLog.snapshot()) }
    val failed = stringResource(R.string.testing_failed)
    val synced = stringResource(R.string.testing_synced)

    suspend fun check(block: suspend () -> String): String =
        try {
            withTimeout(10_000) { block() }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            failed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "$failed: ${e.message?.take(120).orEmpty()}"
        }

    LaunchedEffect(uid) { AccessRepository.refresh() }

    Scaffold(
        containerColor = MayasTheme.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.testing_title), color = MayasTheme.TextPrimary, fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MayasTheme.TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MayasTheme.Background)
            )
        }
    ) { padding ->
        if (access?.has(AccessPermissions.TESTING) != true) {
            Text(
                stringResource(R.string.testing_no_access),
                color = MayasTheme.TextSecondary,
                modifier = Modifier.padding(padding).padding(16.dp)
            )
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoLine(stringResource(R.string.testing_version), version)
            InfoLine("UID", uid)
            InfoLine(stringResource(R.string.testing_role), access.role)
            InfoLine(
                stringResource(R.string.testing_test_account),
                stringResource(if (access.isTestAccount) R.string.testing_yes else R.string.testing_no)
            )
            HorizontalDivider()
            InfoLine(stringResource(R.string.testing_route), BackendApi.serverHost)
            InfoLine(stringResource(R.string.testing_server), serverResult)
            InfoLine(stringResource(R.string.testing_database), databaseResult)
            InfoLine(stringResource(R.string.testing_sync), syncResult)
            Button(
                enabled = !running,
                onClick = {
                    scope.launch {
                        running = true
                        serverResult = check { "${BackendApi.pingServer()} ms" }
                        databaseResult = check {
                            val startedAt = System.nanoTime()
                            FirebaseFirestore.getInstance().collection("users").document(uid).get(Source.SERVER).await()
                            "${(System.nanoTime() - startedAt) / 1_000_000} ms"
                        }
                        syncResult = check {
                            FirebaseFirestore.getInstance().waitForPendingWrites().await()
                            synced
                        }
                        errors = DiagnosticsLog.snapshot()
                        running = false
                    }
                }
            ) { Text(stringResource(R.string.testing_run)) }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.testing_errors),
                    color = MayasTheme.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    DiagnosticsLog.clear()
                    errors = emptyList()
                }) { Text(stringResource(R.string.testing_clear)) }
            }
            if (errors.isEmpty()) {
                Text(stringResource(R.string.testing_no_errors), color = MayasTheme.TextSecondary)
            }
            errors.forEach { entry ->
                Text(
                    "${DateFormat.getTimeInstance().format(Date(entry.time))} ${entry.source}: ${entry.message}",
                    color = MayasTheme.TextSecondary,
                    fontSize = 12.sp
                )
            }
            if (access.has(AccessPermissions.VIEW)) {
                HorizontalDivider()
                AccessManagement(access)
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = MayasTheme.TextSecondary, fontSize = 12.sp)
        Text(value, color = MayasTheme.TextPrimary)
    }
}

@Composable
private fun AccessManagement(actor: AccountAccess) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<AccountAccess?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun request(block: suspend () -> AccountAccess) {
        scope.launch {
            busy = true
            error = null
            try {
                val result = block()
                target = result
                if (result.uid == actor.uid) AccessRepository.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            }
            busy = false
        }
    }

    Text(stringResource(R.string.testing_access_title), color = MayasTheme.TextPrimary, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = input,
        onValueChange = {
            input = it.trim()
            target = null
        },
        label = { Text("UID") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Button(enabled = !busy && input.isNotEmpty(), onClick = { request { BackendApi.userAccess(input) } }) {
        Text(stringResource(R.string.testing_find))
    }
    error?.let { Text(it, color = MayasTheme.ErrorRed) }
    val found = target ?: return
    InfoLine(stringResource(R.string.testing_role), found.role)
    if (actor.has(AccessPermissions.ROLES) && found.uid != actor.uid) {
        AccessRoles.all.forEach { role ->
            FilterChip(
                selected = found.role == role,
                enabled = !busy,
                onClick = { request { BackendApi.setUserAccess(found.uid, role = role) } },
                label = { Text(role) }
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.testing_test_account),
            color = MayasTheme.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = found.isTestAccount,
            enabled = !busy && actor.has(AccessPermissions.TESTERS),
            onCheckedChange = { value -> request { BackendApi.setUserAccess(found.uid, isTestAccount = value) } }
        )
    }
}
