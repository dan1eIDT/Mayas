/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.storage

object ProfileVideoMedia {
    private val posterPattern = Regex("^(avatars/[A-Za-z0-9_-]{1,128}/)(avatar|banner)vp_([A-Za-z0-9_-]{1,300})\\.jpg$")

    fun posterNamePrefix(forBanner: Boolean): String = if (forBanner) "bannervp" else "avatarvp"

    fun videoNamePrefix(forBanner: Boolean): String = if (forBanner) "bannerv" else "avatarv"

    fun videoKeyForPoster(posterKey: String?): String? {
        if (posterKey.isNullOrBlank()) return null
        val match = posterPattern.matchEntire(posterKey) ?: return null
        val (folder, kind, id) = match.destructured
        return "$folder${kind}v_$id.mp4"
    }
}
