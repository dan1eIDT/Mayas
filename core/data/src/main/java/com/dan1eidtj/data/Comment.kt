/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.data

data class Comment(
    val id: String,
    val rootId: String,
    val authorUid: String,
    val authorName: String,
    val text: String,
    val replyToName: String?,
    val replyToText: String?,
    val createdAt: String,
    val edited: Boolean,
    val myReaction: String,
    val reactions: List<String>
)

data class CommentPage(val comments: List<Comment>, val hasMore: Boolean, val canModerate: Boolean)
