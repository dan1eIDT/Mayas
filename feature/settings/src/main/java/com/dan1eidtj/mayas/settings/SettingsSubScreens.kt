/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dan1eidtj.mayas.feature.auth.AuthVM
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme

/**
 * Каркас отдельного экрана настроек: заголовок, «назад» и прокручиваемое содержимое в той же карточке,
 * что раньше раскрывалась прямо внутри длинного списка настроек.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = MayasTheme.Background,
        topBar = {
            TopAppBar(
                title = { Text(title, color = MayasTheme.TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MayasTheme.TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MayasTheme.Background)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            SettingsGroup {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(modifier = Modifier.fillMaxWidth(), content = content)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun ChatSettingsScreen(vm: AuthVM, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_chats_title), onBack) {
        ChatSettingsSubSection(vm)
    }
}

@Composable
fun InterfaceSettingsScreen(
    onBack: () -> Unit,
    onNavigateToHomeScreenLayout: () -> Unit,
    onNavigateToSidebarLayout: () -> Unit
) {
    SettingsPage(stringResource(R.string.settings_interface_title), onBack) {
        InterfaceSettingsSubSection(
            onNavigateToHomeScreenLayout = onNavigateToHomeScreenLayout,
            onNavigateToSidebarLayout = onNavigateToSidebarLayout
        )
    }
}

@Composable
fun PrivacySettingsScreen(vm: AuthVM, onBack: () -> Unit, onNavigateToPremium: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_privacy_title), onBack) {
        PrivacySubSection(vm, onNavigateToPremium)
    }
}

@Composable
fun SessionsSettingsScreen(vm: AuthVM, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_sessions_title), onBack) {
        ActiveSessionsSubSection(vm)
    }
}

@Composable
fun SecuritySettingsScreen(vm: AuthVM, onBack: () -> Unit, onNavigateToAuth: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_security_title), onBack) {
        SecuritySubSection(vm, onNavigateToAuth)
    }
}

@Composable
fun StorageSettingsScreen(onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_storage_title), onBack) {
        StorageSubSection()
    }
}
