/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.feature

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dan1eidtj.chat.R
import com.dan1eidtj.data.BackendApi
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun DiscussionPicker(chatId: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(chatId) {
        try {
            val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            groups = FirebaseFirestore.getInstance().collection("chats")
                .whereArrayContains("participants", uid)
                .get()
                .await()
                .documents
                .filter { it.getString("type") == "GROUP" && it.getString("ownerId") == uid }
                .map { it.id to (it.getString("groupName") ?: it.getString("title") ?: it.id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }

    fun choose(groupId: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                BackendApi.setDiscussionGroup(chatId, groupId)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discussion_title)) },
        text = {
            Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                if (failed) Text(stringResource(R.string.comments_failed))
                val list = groups
                if (list == null && !failed) CircularProgressIndicator()
                if (list != null && list.isEmpty()) Text(stringResource(R.string.discussion_empty))
                list?.forEach { (id, name) ->
                    Text(name, modifier = Modifier.fillMaxWidth().clickable { choose(id) }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { choose("") }) { Text(stringResource(R.string.discussion_unlink)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.discussion_close)) } }
    )
}
