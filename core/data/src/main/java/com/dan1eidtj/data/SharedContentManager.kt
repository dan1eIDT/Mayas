package com.dan1eidtj.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object SharedContentManager {
    var sharedText by mutableStateOf<String?>(null)
    var pendingInviteCode by mutableStateOf<String?>(null)
    var pendingChatId by mutableStateOf<String?>(null)
    var pendingMessageId by mutableStateOf<String?>(null)
    var pendingCommentId by mutableStateOf<String?>(null)
}