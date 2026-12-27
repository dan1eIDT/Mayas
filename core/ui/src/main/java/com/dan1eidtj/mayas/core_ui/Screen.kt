/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.mayas.core_ui

import android.net.Uri

sealed class Screen(val route: String) {
    object Auth : Screen("auth")
    object Chats : Screen("chats")
    object GlobalSearch : Screen("global_search?query={query}") {
        fun create(query: String? = null) =
            if (!query.isNullOrBlank()) "global_search?query=${Uri.encode(query)}" else "global_search"
    }
    object Credits : Screen("credits")
    object Chat : Screen("chat/{chatId}?messageId={messageId}") {
        fun create(chatId: String, messageId: String? = null) =
            if (messageId != null) "chat/$chatId?messageId=$messageId" else "chat/$chatId"
    }
    object Profile : Screen("profile/{uid}/{isGroup}") {
        fun create(uid: String, isGroup: Boolean = false) = "profile/$uid/$isGroup"
    }
    object Premium : Screen("premium")
    object Shop : Screen("shop")
    object AdminShop : Screen("admin_shop")
    object Settings : Screen("settings")
    object Notifications : Screen("notifications")
    object NotificationSettings : Screen("notification_settings")
    object SettingsChats : Screen("settings_chats")
    object SettingsInterface : Screen("settings_interface")
    object SettingsEffects : Screen("settings_effects")
    object SettingsPrivacy : Screen("settings_privacy")
    object SettingsSessions : Screen("settings_sessions")
    object SettingsSecurity : Screen("settings_security")
    object SettingsStorage : Screen("settings_storage")
    object Customization : Screen("customization")
    object Plugins : Screen("plugins")
    object Testing : Screen("testing")
    object Mesh : Screen("mesh")
    object Steam : Screen("steam")
    object Themes : Screen("themes")
    object HomeScreenLayout : Screen("home_screen_layout")
    object SidebarLayout : Screen("sidebar_layout")
    object ThemeEditor : Screen("theme_editor?themeName={themeName}") {
        fun create(themeName: String? = null) =
            if (themeName != null) "theme_editor?themeName=$themeName" else "theme_editor"
    }

    companion object {
        fun getChatId(uid1: String, uid2: String): String {
            return listOf(uid1, uid2).sorted().joinToString("_")
        }
    }
}
