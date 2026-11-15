/* Copyright (C) 2026 ProjectIDT */
@file:OptIn(ExperimentalMaterial3Api::class)

package com.dan1eidtj.mayas.feature.chats.ChatListScreen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.dan1eidtj.chats.R
import com.dan1eidtj.data.ContactsRepository
import com.dan1eidtj.data.MatchedContact
import com.dan1eidtj.data.SavedMayasContact
import com.dan1eidtj.data.UnregisteredContact
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import kotlinx.coroutines.launch

@Composable
fun ContactsSyncScreen(
    myUid: String,
    onBack: () -> Unit,
    onStartChat: (uid: String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedContacts by remember(myUid) { mutableStateOf(emptyList<SavedMayasContact>()) }
    var unregisteredContacts by remember { mutableStateOf(emptyList<UnregisteredContact>()) }
    var isLoading by remember { mutableStateOf(true) }
    var isSyncing by remember { mutableStateOf(false) }
    var hasContactsPermission by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var searchText by remember { mutableStateOf("") }

    var showAddDialog by remember { mutableStateOf(false) }
    var addQuery by remember { mutableStateOf("") }
    var addCustomName by remember { mutableStateOf("") }
    var foundContact by remember { mutableStateOf<MatchedContact?>(null) }
    var addError by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    var editingContact by remember { mutableStateOf<SavedMayasContact?>(null) }
    var editedFirstName by remember { mutableStateOf("") }
    var editedLastName by remember { mutableStateOf("") }
    var editedNote by remember { mutableStateOf("") }
    var isPhotoBusy by remember { mutableStateOf(false) }
    var photoAction by remember { mutableStateOf<String?>(null) }
    var contactToRemove by remember { mutableStateOf<SavedMayasContact?>(null) }

    val contactPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val selectedContact = editingContact
        val selectedAction = photoAction
        photoAction = null
        if (uri != null && selectedContact != null && selectedAction != null) {
            coroutineScope.launch {
                isPhotoBusy = true
                try {
                    when (selectedAction) {
                        "personal" -> ContactsRepository.uploadPersonalContactPhoto(
                            myUid = myUid,
                            contactUid = selectedContact.uid,
                            imageUri = uri
                        )
                        "suggest" -> ContactsRepository.suggestContactPhoto(
                            myUid = myUid,
                            contactUid = selectedContact.uid,
                            imageUri = uri
                        )
                    }
                    savedContacts = ContactsRepository.loadSavedContacts(myUid)
                    editingContact = savedContacts.firstOrNull { it.uid == selectedContact.uid }
                } catch (e: Exception) {
                    syncError = e.localizedMessage ?: context.getString(R.string.contacts_photo_failed)
                } finally {
                    isPhotoBusy = false
                }
            }
        }
    }

    fun closeAddDialog() {
        showAddDialog = false
        addQuery = ""
        addCustomName = ""
        foundContact = null
        addError = null
    }

    fun syncContacts() {
        if (!hasContactsPermission) return
        isSyncing = true
        syncError = null
        coroutineScope.launch {
            try {
                val result = ContactsRepository.syncDeviceContacts(context, myUid)
                savedContacts = result.saved
                unregisteredContacts = result.notOnMayas
            } catch (e: Exception) {
                syncError = e.localizedMessage ?: context.getString(R.string.error_read_contacts_failed)
            } finally {
                isSyncing = false
                isLoading = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) syncContacts()
    }

    fun requestSync() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        hasContactsPermission = granted
        if (granted) syncContacts() else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
    }

    LaunchedEffect(myUid) {
        isLoading = true
        try {
            savedContacts = ContactsRepository.loadSavedContacts(myUid)
        } catch (e: Exception) {
            syncError = e.localizedMessage ?: context.getString(R.string.contacts_load_failed)
        } finally {
            isLoading = false
        }

        hasContactsPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (hasContactsPermission) syncContacts()
    }

    val visibleContacts = remember(savedContacts, searchText) {
        val query = searchText.trim().lowercase()
        if (query.isBlank()) savedContacts
        else savedContacts.filter {
            it.displayName.lowercase().contains(query) ||
                it.username.lowercase().contains(query) ||
                it.name.lowercase().contains(query)
        }
    }

    Scaffold(
        containerColor = MayasTheme.Background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.contacts_title),
                        color = MayasTheme.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = stringResource(com.dan1eidtj.mayas.ui.R.string.back),
                            tint = MayasTheme.TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(
                            Icons.Default.PersonAdd,
                            contentDescription = stringResource(R.string.contacts_add_action),
                            tint = MayasTheme.TextPrimary
                        )
                    }
                    IconButton(onClick = { requestSync() }, enabled = !isSyncing) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MayasTheme.Accent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Default.Sync,
                                contentDescription = stringResource(R.string.contacts_sync_action),
                                tint = MayasTheme.TextPrimary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MayasTheme.Background,
                    titleContentColor = MayasTheme.TextPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MayasTheme.Background)
        ) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                label = { Text(stringResource(R.string.contacts_search_hint))
                }
            )

            if (!hasContactsPermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MayasTheme.Surface,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Contacts,
                            contentDescription = null,
                            tint = MayasTheme.Accent,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.contacts_sync_permission_title),
                                color = MayasTheme.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                stringResource(R.string.contacts_sync_permission_desc),
                                color = MayasTheme.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { requestSync() }) {
                            Text(stringResource(R.string.allow_access), color = MayasTheme.Accent)
                        }
                    }
                }
            }

            if (syncError != null) {
                Text(
                    text = syncError.orEmpty(),
                    color = MayasTheme.ErrorRed,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
            ) {
                item(key = "saved_header") {
                    SectionHeader(stringResource(R.string.contacts_saved_section, savedContacts.size))
                }

                if (isLoading && savedContacts.isEmpty()) {
                    item(key = "saved_loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MayasTheme.Accent)
                        }
                    }
                } else if (visibleContacts.isEmpty()) {
                    item(key = "saved_empty") {
                        EmptyContactsState(
                            title = if (searchText.isBlank()) stringResource(R.string.contacts_empty_title)
                            else stringResource(R.string.contacts_search_empty),
                            description = stringResource(R.string.contacts_empty_desc),
                            onAdd = { showAddDialog = true }
                        )
                    }
                } else {
                    items(visibleContacts, key = { it.uid }) { contact ->
                        SavedContactRow(
                            contact = contact,
                            onOpen = { onStartChat(contact.uid) },
                            onEdit = {
                                editingContact = contact
                                editedFirstName = contact.customFirstName.ifBlank {
                                    contact.customName.ifBlank { contact.deviceName.ifBlank { contact.name } }
                                }
                                editedLastName = contact.customLastName
                                editedNote = contact.note
                            },
                            onRemove = { contactToRemove = contact }
                        )
                    }
                }

                if (isSyncing) {
                    item(key = "sync_status") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MayasTheme.Accent,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.searching_friends),
                                color = MayasTheme.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (unregisteredContacts.isNotEmpty()) {
                    item(key = "not_registered_header") {
                        SectionHeader(stringResource(R.string.not_on_mayas_count, unregisteredContacts.size))
                    }
                    items(unregisteredContacts, key = { it.rawPhone }) { contact ->
                        UnregisteredContactRow(
                            contact = contact,
                            onInvite = {
                                val shareText = context.getString(R.string.invite_share_text)
                                val inviteLabel = context.getString(R.string.invite_action)
                                try {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, inviteLabel))
                                } catch (_: Exception) {
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSearching && !isSaving) closeAddDialog()
            },
            title = { Text(stringResource(R.string.contacts_add_title), color = MayasTheme.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = addQuery,
                        onValueChange = {
                            addQuery = it
                            foundContact = null
                            addCustomName = ""
                            addError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.contacts_add_search_label)) },
                        placeholder = { Text(stringResource(R.string.username_or_phone_placeholder)) }
                    )
                    foundContact?.let { contact ->
                        Surface(
                            color = MayasTheme.Surface,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(contact.name, color = MayasTheme.TextPrimary, fontWeight = FontWeight.SemiBold)
                                if (contact.username.isNotBlank()) {
                                    Text("@${contact.username}", color = MayasTheme.TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = addCustomName,
                            onValueChange = { addCustomName = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.contacts_custom_name_label)) },
                            placeholder = { Text(contact.name) }
                        )
                    }
                    if (addError != null) {
                        Text(addError.orEmpty(), color = MayasTheme.ErrorRed, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                if (foundContact == null) {
                    TextButton(
                        onClick = {
                            isSearching = true
                            addError = null
                            coroutineScope.launch {
                                try {
                                    val found = ContactsRepository.findMayasUser(addQuery)
                                    if (found == null || found.uid == myUid) {
                                        addError = context.getString(R.string.contacts_user_not_found)
                                    } else {
                                        foundContact = found
                                        addCustomName = found.name
                                    }
                                } catch (e: Exception) {
                                    addError = e.localizedMessage ?: context.getString(R.string.something_went_wrong)
                                } finally {
                                    isSearching = false
                                }
                            }
                        },
                        enabled = addQuery.isNotBlank() && !isSearching
                    ) {
                        if (isSearching) CircularProgressIndicator(Modifier.size(16.dp), color = MayasTheme.Accent)
                        else Text(stringResource(R.string.contacts_find_action), color = MayasTheme.Accent)
                    }
                } else {
                    TextButton(
                        onClick = {
                            val contact = foundContact ?: return@TextButton
                            isSaving = true
                            coroutineScope.launch {
                                try {
                                    ContactsRepository.saveContact(myUid, contact, addCustomName)
                                    savedContacts = ContactsRepository.loadSavedContacts(myUid)
                                    closeAddDialog()
                                } catch (e: Exception) {
                                    addError = e.localizedMessage ?: context.getString(R.string.contacts_save_failed)
                                } finally {
                                    isSaving = false
                                }
                            }
                        },
                        enabled = !isSaving && addCustomName.isNotBlank()
                    ) {
                        if (isSaving) CircularProgressIndicator(Modifier.size(16.dp), color = MayasTheme.Accent)
                        else Text(stringResource(R.string.contacts_add_action), color = MayasTheme.Accent)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { closeAddDialog() }) {
                    Text(stringResource(R.string.cancel), color = MayasTheme.TextSecondary)
                }
            },
            containerColor = MayasTheme.Surface
        )
    }

    editingContact?.let { contact ->
        ContactEditDialog(
            contact = contact,
            firstName = editedFirstName,
            onFirstNameChange = { editedFirstName = it },
            lastName = editedLastName,
            onLastNameChange = { editedLastName = it },
            note = editedNote,
            onNoteChange = { editedNote = it },
            isSaving = isSaving,
            isPhotoBusy = isPhotoBusy,
            onPickPersonalPhoto = {
                photoAction = "personal"
                contactPhotoPicker.launch("image/*")
            },
            onSuggestPhoto = {
                photoAction = "suggest"
                contactPhotoPicker.launch("image/*")
            },
            onRemovePersonalPhoto = {
                coroutineScope.launch {
                    isPhotoBusy = true
                    try {
                        ContactsRepository.removePersonalContactPhoto(myUid, contact.uid)
                        savedContacts = ContactsRepository.loadSavedContacts(myUid)
                        editingContact = savedContacts.firstOrNull { it.uid == contact.uid }
                    } catch (e: Exception) {
                        syncError = e.localizedMessage ?: context.getString(R.string.contacts_photo_failed)
                    } finally {
                        isPhotoBusy = false
                    }
                }
            },
            onDelete = {
                contactToRemove = contact
                editingContact = null
            },
            onDismiss = { if (!isSaving && !isPhotoBusy) editingContact = null },
            onSave = {
                if (!isSaving && !isPhotoBusy) {
                    isSaving = true
                    coroutineScope.launch {
                        try {
                            ContactsRepository.updateContactDetails(
                                myUid = myUid,
                                contactUid = contact.uid,
                                firstName = editedFirstName,
                                lastName = editedLastName,
                                note = editedNote
                            )
                            savedContacts = ContactsRepository.loadSavedContacts(myUid)
                            editingContact = null
                        } catch (e: Exception) {
                            syncError = e.localizedMessage ?: context.getString(R.string.contacts_save_failed)
                        } finally {
                            isSaving = false
                        }
                    }
                }
            }
        )
    }

    contactToRemove?.let { contact ->
        AlertDialog(
            onDismissRequest = { contactToRemove = null },
            title = { Text(stringResource(R.string.contacts_remove_title), color = MayasTheme.TextPrimary) },
            text = {
                Text(
                    stringResource(R.string.contacts_remove_message, contact.displayName),
                    color = MayasTheme.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            try {
                                ContactsRepository.removeContact(myUid, contact.uid)
                                savedContacts = ContactsRepository.loadSavedContacts(myUid)
                            } catch (e: Exception) {
                                syncError = e.localizedMessage ?: context.getString(R.string.contacts_remove_failed)
                            } finally {
                                contactToRemove = null
                            }
                        }
                    }
                ) { Text(stringResource(R.string.contacts_delete_action), color = MayasTheme.ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { contactToRemove = null }) {
                    Text(stringResource(R.string.cancel), color = MayasTheme.TextSecondary)
                }
            },
            containerColor = MayasTheme.Surface
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        color = MayasTheme.TextSecondary,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun EmptyContactsState(
    title: String,
    description: String,
    onAdd: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.PersonSearch,
            contentDescription = null,
            tint = MayasTheme.TextSecondary,
            modifier = Modifier.size(42.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(title, color = MayasTheme.TextPrimary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(description, color = MayasTheme.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Button(onClick = onAdd) { Text(stringResource(R.string.contacts_add_action)) }
    }
}

@Composable
private fun SavedContactRow(
    contact: SavedMayasContact,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MayasTheme.SurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (contact.displayAvatarUrl.startsWith("http")) {
                AsyncImage(
                    model = contact.displayAvatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    contact.displayName.firstOrNull()?.uppercase() ?: "?",
                    color = MayasTheme.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                contact.displayName,
                color = MayasTheme.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Text(
                if (contact.username.isNotBlank()) "@${contact.username}" else contact.name,
                color = MayasTheme.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.contacts_edit_action), tint = MayasTheme.TextSecondary)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.contacts_remove_action), tint = MayasTheme.TextSecondary)
        }
    }
}

@Composable
private fun ContactEditDialog(
    contact: SavedMayasContact,
    firstName: String,
    onFirstNameChange: (String) -> Unit,
    lastName: String,
    onLastNameChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    isSaving: Boolean,
    isPhotoBusy: Boolean,
    onPickPersonalPhoto: () -> Unit,
    onSuggestPhoto: () -> Unit,
    onRemovePersonalPhoto: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 460.dp)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(20.dp),
            color = MayasTheme.Surface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.contacts_edit_title),
                    color = MayasTheme.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp)
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(MayasTheme.SurfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (contact.displayAvatarUrl.startsWith("http")) {
                                AsyncImage(
                                    model = contact.displayAvatarUrl,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    contact.displayName.firstOrNull()?.uppercase() ?: "?",
                                    color = MayasTheme.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.displayName,
                                color = MayasTheme.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                maxLines = 2
                            )
                            if (contact.username.isNotBlank()) {
                                Text(
                                    text = "@${contact.username}",
                                    color = MayasTheme.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                            if (contact.phone.isNotBlank()) {
                                Text(
                                    text = contact.phone,
                                    color = MayasTheme.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (contact.personalAvatarUrl.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.contacts_personal_photo_active),
                                    color = MayasTheme.Accent,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = firstName,
                        onValueChange = onFirstNameChange,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        singleLine = true,
                        label = { Text(stringResource(R.string.contacts_first_name)) },
                        placeholder = { Text(contact.name) }
                    )
                    OutlinedTextField(
                        value = lastName,
                        onValueChange = onLastNameChange,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        singleLine = true,
                        label = { Text(stringResource(R.string.contacts_last_name)) }
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = onNoteChange,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        minLines = 2,
                        maxLines = 5,
                        label = { Text(stringResource(R.string.contacts_note)) },
                        placeholder = { Text(stringResource(R.string.contacts_note_hint)) }
                    )
                    Text(
                        text = stringResource(R.string.contacts_note_private),
                        color = MayasTheme.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 14.dp)
                    )

                    ContactEditAction(
                        icon = Icons.Default.PhotoCamera,
                        title = stringResource(R.string.contacts_suggest_photo, contact.displayName),
                        subtitle = stringResource(R.string.contacts_suggest_photo_desc),
                        enabled = !isPhotoBusy,
                        onClick = onSuggestPhoto
                    )
                    ContactEditAction(
                        icon = Icons.Default.AddAPhoto,
                        title = stringResource(R.string.contacts_set_personal_photo, contact.displayName),
                        subtitle = stringResource(R.string.contacts_set_personal_photo_desc),
                        enabled = !isPhotoBusy,
                        onClick = onPickPersonalPhoto
                    )
                    if (contact.personalAvatarUrl.isNotBlank()) {
                        TextButton(
                            onClick = onRemovePersonalPhoto,
                            enabled = !isPhotoBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.contacts_remove_personal_photo), color = MayasTheme.TextSecondary)
                        }
                    }
                    if (isPhotoBusy) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = MayasTheme.Accent, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.contacts_photo_uploading), color = MayasTheme.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = stringResource(R.string.contacts_personal_photo_info),
                        color = MayasTheme.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                    )
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving && !isPhotoBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.contacts_delete_action), color = MayasTheme.ErrorRed)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, enabled = !isSaving && !isPhotoBusy) {
                        Text(stringResource(R.string.cancel), color = MayasTheme.TextSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onSave, enabled = !isSaving && !isPhotoBusy) {
                        if (isSaving) {
                            CircularProgressIndicator(Modifier.size(17.dp), color = MayasTheme.TextPrimary, strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.contacts_done))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactEditAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MayasTheme.Accent, modifier = Modifier.size(25.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MayasTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = MayasTheme.TextSecondary, fontSize = 11.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MayasTheme.TextSecondary.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun UnregisteredContactRow(contact: UnregisteredContact, onInvite: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MayasTheme.SurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                contact.deviceName.firstOrNull()?.uppercase() ?: "?",
                color = MayasTheme.TextSecondary,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                contact.deviceName.ifBlank { contact.rawPhone },
                color = MayasTheme.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            )
            Text(stringResource(R.string.not_on_mayas_label), color = MayasTheme.TextSecondary, fontSize = 12.sp)
        }
        TextButton(onClick = onInvite) {
            Text(stringResource(R.string.invite_action), color = MayasTheme.Accent)
        }
    }
}
