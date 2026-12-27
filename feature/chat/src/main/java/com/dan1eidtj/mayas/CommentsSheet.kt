/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.chat.R
import com.dan1eidtj.data.BackendApi
import com.dan1eidtj.data.Comment
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import com.google.firebase.auth.FirebaseAuth
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val commentReactions = listOf("👍", "❤️", "🔥", "😂", "😮", "😢")
private val commentCache = mutableMapOf<String, List<Comment>>()
private val mentionPattern = Regex("(?<![A-Za-z0-9_])@[A-Za-z0-9_]{5,32}")

private fun highlightMentions(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    mentionPattern.findAll(text).forEach { match ->
        addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(chatId: String, postId: String, focusCommentId: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var threadRoot by remember(chatId, postId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val myUid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    val cacheKey = "$myUid/$chatId/$postId"
    var comments by remember(cacheKey) { mutableStateOf(commentCache[cacheKey].orEmpty()) }
    var hasMore by remember(cacheKey) { mutableStateOf(false) }
    var canModerate by remember(cacheKey) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var draftId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var replyTo by remember { mutableStateOf<Comment?>(null) }
    var editing by remember { mutableStateOf<Comment?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val rateLimited = stringResource(R.string.comments_rate_limited)
    val disabled = stringResource(R.string.comments_disabled)
    val failed = stringResource(R.string.comments_failed)
    val restrictedText = stringResource(R.string.comments_restricted)
    val slowMode = stringResource(R.string.comments_slow_mode)

    fun describe(e: Exception) = when (e.message) {
        "RATE_LIMITED" -> rateLimited
        "COMMENT_RESTRICTED" -> restrictedText
        "SLOW_MODE" -> slowMode
        "COMMENTS_DISABLED" -> disabled
        else -> failed
    }

    suspend fun load(before: String?) {
        loading = true
        try {
            val page = BackendApi.comments(chatId, postId, before, threadRoot)
            comments = if (before == null) page.comments else (comments + page.comments).distinctBy { it.id }
            hasMore = page.hasMore
            canModerate = page.canModerate
            if (threadRoot == null) commentCache[cacheKey] = comments.take(30)
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = describe(e)
        }
        loading = false
    }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            loading = true
            try {
                block()
                load(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = describe(e)
                loading = false
            }
        }
    }

    LaunchedEffect(cacheKey, threadRoot) { load(null) }

    LaunchedEffect(cacheKey, focusCommentId) {
        if (focusCommentId == null) return@LaunchedEffect
        load(null)
        var pages = 0
        while (comments.none { it.id == focusCommentId } && hasMore && pages < 5) {
            load(comments.lastOrNull()?.createdAt)
            pages++
        }
        val index = comments.indexOfFirst { it.id == focusCommentId }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MayasTheme.Background
    ) {
        Column(modifier = Modifier.fillMaxHeight(0.9f).imePadding().padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.comments_title),
                color = MayasTheme.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            if (threadRoot != null) {
                TextButton(onClick = {
                    threadRoot = null
                    comments = emptyList()
                }) { Text(stringResource(R.string.comments_all)) }
            }
            if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MayasTheme.Accent)
            error?.let { Text(it, color = MayasTheme.ErrorRed) }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(comments, key = { it.id }) { comment ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (comment.rootId.isEmpty()) 0.dp else 24.dp)
                            .background(
                                if (comment.id == focusCommentId) MayasTheme.Accent.copy(alpha = 0.15f) else Color.Transparent
                            )
                            .clickable { menuFor = comment.id }
                    ) {
                        Text(comment.authorName, color = MayasTheme.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        comment.replyToName?.let {
                            Text(
                                "↪ $it: ${comment.replyToText.orEmpty()}",
                                color = MayasTheme.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                        Text(highlightMentions(comment.text, MayasTheme.Accent), color = MayasTheme.TextPrimary)
                        val time = runCatching {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date.from(Instant.parse(comment.createdAt)))
                        }.getOrDefault("")
                        val edited = if (comment.edited) " · " + stringResource(R.string.comments_edited) else ""
                        val chips = comment.reactions.groupingBy { it }.eachCount()
                            .entries.joinToString(" ") { "${it.key} ${it.value}" }
                        Text("$time$edited  $chips", color = MayasTheme.TextSecondary, fontSize = 11.sp)
                        DropdownMenu(expanded = menuFor == comment.id, onDismissRequest = { menuFor = null }) {
                            Row {
                                commentReactions.forEach { emoji ->
                                    Text(
                                        emoji,
                                        fontSize = 22.sp,
                                        modifier = Modifier
                                            .clickable {
                                                menuFor = null
                                                val next = if (comment.myReaction == emoji) "" else emoji
                                                act {
                                                    BackendApi.changeComment("react", chatId, postId, comment.id, emoji = next)
                                                }
                                            }
                                            .padding(6.dp)
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.comments_reply)) },
                                onClick = {
                                    menuFor = null
                                    editing = null
                                    replyTo = comment
                                }
                            )
                            if (threadRoot == null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comments_thread)) },
                                    onClick = {
                                        menuFor = null
                                        comments = emptyList()
                                        threadRoot = comment.rootId.ifEmpty { comment.id }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.comments_copy_link)) },
                                onClick = {
                                    menuFor = null
                                    val link = Uri.Builder().scheme("mayas").authority("chat")
                                        .appendQueryParameter("chatId", chatId)
                                        .appendQueryParameter("messageId", postId)
                                        .appendQueryParameter("commentId", comment.id)
                                        .build().toString()
                                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                        .setPrimaryClip(ClipData.newPlainText("MayasCommentLink", link))
                                }
                            )
                            if (comment.authorUid == myUid) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comments_edit)) },
                                    onClick = {
                                        menuFor = null
                                        replyTo = null
                                        editing = comment
                                        input = comment.text
                                    }
                                )
                            }
                            if (canModerate && comment.authorUid != myUid) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comments_restrict)) },
                                    onClick = {
                                        menuFor = null
                                        act { BackendApi.setCommentRestriction(chatId, comment.authorUid, true) }
                                    }
                                )
                            }
                            if (comment.authorUid == myUid || canModerate) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.comments_delete)) },
                                    onClick = {
                                        menuFor = null
                                        act { BackendApi.changeComment("delete", chatId, postId, comment.id) }
                                    }
                                )
                            }
                        }
                    }
                }
                if (hasMore) {
                    item {
                        TextButton(
                            enabled = !loading,
                            onClick = { scope.launch { load(comments.lastOrNull()?.createdAt) } }
                        ) { Text(stringResource(R.string.comments_load_more)) }
                    }
                }
            }
            val target = editing ?: replyTo
            if (target != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${if (editing != null) "✎" else "↪"} ${target.authorName}: ${target.text}",
                        color = MayasTheme.TextSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (editing != null) input = ""
                        editing = null
                        replyTo = null
                    }) { Text("✕") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it.take(2000)
                        draftId = UUID.randomUUID().toString()
                    },
                    placeholder = { Text(stringResource(R.string.comments_hint)) },
                    maxLines = 4,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = !loading && input.isNotBlank(),
                    onClick = {
                        val text = input.trim()
                        val edited = editing
                        val reply = replyTo
                        act {
                            if (edited != null) {
                                BackendApi.changeComment("edit", chatId, postId, edited.id, text = text)
                            } else {
                                BackendApi.changeComment("add", chatId, postId, draftId, text = text, replyToId = reply?.id)
                            }
                            input = ""
                            editing = null
                            replyTo = null
                            draftId = UUID.randomUUID().toString()
                        }
                    }
                ) { Text("➤", color = MayasTheme.Accent, fontSize = 20.sp) }
            }
        }
    }
}
