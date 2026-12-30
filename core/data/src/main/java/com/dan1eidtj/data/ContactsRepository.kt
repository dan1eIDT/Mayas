package com.dan1eidtj.data

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID


data class DeviceContact(
    val name: String,
    val rawPhone: String
)


data class MatchedContact(
    val uid: String,
    val deviceName: String,
    val name: String,
    val username: String,
    val avatarUrl: String,
    val phone: String
)


data class SavedMayasContact(
    val uid: String,
    val deviceName: String = "",
    val customName: String = "",
    val customFirstName: String = "",
    val customLastName: String = "",
    val note: String = "",
    val personalAvatarUrl: String = "",
    val name: String = "",
    val username: String = "",
    val avatarUrl: String = "",
    val phone: String = ""
) {
    val customDisplayName: String
        get() = listOf(customFirstName.trim(), customLastName.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { customName.trim() }

    val displayName: String
        get() = customDisplayName.ifBlank {
            deviceName.ifBlank { name.ifBlank { username.ifBlank { "Без имени" } } }
        }

    val displayAvatarUrl: String
        get() = personalAvatarUrl.ifBlank { avatarUrl }
}


data class UnregisteredContact(
    val deviceName: String,
    val rawPhone: String
)


data class ContactsSyncResult(
    val onMayas: List<MatchedContact>,
    val notOnMayas: List<UnregisteredContact>,
    val saved: List<SavedMayasContact> = emptyList()
)

object ContactsRepository {
    @Volatile
    private var cached: Pair<Long, Map<String, SavedMayasContact>>? = null

    suspend fun contactName(uid: String, fallback: String): String = runCatching {
        val me = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser!!.uid
        val now = System.currentTimeMillis()
        val saved = cached?.takeIf { now - it.first < 15_000 }?.second
            ?: decodeSavedContacts(savedContactsDocument(me).get().await().get("contacts"))
                .associateBy { it.uid }
                .also { cached = now to it }
        saved[uid]?.let { it.customDisplayName.ifBlank { it.deviceName } }.orEmpty().ifBlank { fallback }
    }.getOrDefault(fallback)


    private val db: FirebaseFirestore
        get() = FirebaseFirestore.getInstance()

    private fun savedContactsDocument(myUid: String) =
        db.collection("users").document(myUid)
            .collection("private").document("savedContacts")

    fun readDeviceContacts(context: Context): List<DeviceContact> {
        val result = mutableListOf<DeviceContact>()
        val resolver = context.contentResolver
        val cursor = resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
        )

        cursor?.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (it.moveToNext()) {
                val name = if (nameIdx >= 0) it.getString(nameIdx).orEmpty() else ""
                val number = if (numberIdx >= 0) it.getString(numberIdx).orEmpty() else ""
                if (number.isNotBlank()) result.add(DeviceContact(name = name, rawPhone = number))
            }
        }
        return result
    }

    suspend fun loadSavedContacts(myUid: String): List<SavedMayasContact> {
        if (myUid.isBlank()) return emptyList()
        val snapshot = savedContactsDocument(myUid).get().await()
        val saved = decodeSavedContacts(snapshot.get("contacts")).associateBy { it.uid }
        if (saved.isEmpty()) return emptyList()

        val refreshed = saved.toMutableMap()
        saved.keys.toList().chunked(10).forEach { batch ->
            val users = coroutineScope {
                batch.map { uid ->
                    async { db.collection("users").document(uid).get().await() }
                }.awaitAll()
            }
            users.forEach { user ->
                val old = refreshed[user.id] ?: return@forEach
                refreshed[user.id] = old.copy(
                    name = user.getString("name") ?: user.getString("username") ?: old.name,
                    username = user.getString("username") ?: old.username,
                    avatarUrl = user.getString("avatarUrl") ?: old.avatarUrl
                )
            }
        }
        return refreshed.values.sortedBy { it.displayName.lowercase() }
    }

    suspend fun findMayasUser(query: String): MatchedContact? {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return null

        val normalizedPhone = PhoneUtils.normalize(cleanQuery)
        val uid = if (normalizedPhone != null) {
            db.collection("phoneIndex").document(normalizedPhone).get().await().getString("uid")
        } else {
            val username = cleanQuery.lowercase().removePrefix("@").trim()
            if (username.isBlank()) return null
            db.collection("users")
                .whereEqualTo("username", username)
                .limit(1)
                .get()
                .await()
                .documents
                .firstOrNull()
                ?.id
        } ?: return null

        return loadMatchedUser(uid, phone = normalizedPhone.orEmpty())
    }

    suspend fun saveContact(
        myUid: String,
        contact: MatchedContact,
        customName: String = ""
    ) {
        require(myUid.isNotBlank()) { "Не удалось определить аккаунт" }
        require(contact.uid.isNotBlank() && contact.uid != myUid) { "Нельзя добавить этот аккаунт" }

        updateSavedContacts(myUid) { contacts ->
            val previous = contacts[contact.uid]
            val requestedCustomName = customName.trim()
            contacts[contact.uid] = (previous ?: SavedMayasContact(uid = contact.uid)).copy(
                deviceName = contact.deviceName.ifBlank { previous?.deviceName.orEmpty() },
                customName = requestedCustomName.ifBlank { previous?.customName.orEmpty() },
                customFirstName = if (requestedCustomName.isNotBlank()) "" else previous?.customFirstName.orEmpty(),
                customLastName = if (requestedCustomName.isNotBlank()) "" else previous?.customLastName.orEmpty(),
                name = contact.name,
                username = contact.username,
                avatarUrl = contact.avatarUrl,
                phone = contact.phone.ifBlank { previous?.phone.orEmpty() }
            )
        }
    }

    suspend fun updateContactName(myUid: String, contactUid: String, customName: String) {
        require(myUid.isNotBlank() && contactUid.isNotBlank())
        updateSavedContacts(myUid) { contacts ->
            val old = contacts[contactUid] ?: return@updateSavedContacts
            contacts[contactUid] = old.copy(
                customName = customName.trim(),
                customFirstName = "",
                customLastName = ""
            )
        }
    }

    suspend fun updateContactDetails(
        myUid: String,
        contactUid: String,
        firstName: String,
        lastName: String,
        note: String
    ) {
        require(myUid.isNotBlank() && contactUid.isNotBlank())
        updateSavedContacts(myUid) { contacts ->
            val old = contacts[contactUid] ?: return@updateSavedContacts
            contacts[contactUid] = old.copy(
                customName = "",
                customFirstName = firstName.trim(),
                customLastName = lastName.trim(),
                note = note.trim()
            )
        }
    }

    suspend fun uploadPersonalContactPhoto(myUid: String, contactUid: String, imageUri: Uri): String {
        require(myUid.isNotBlank() && contactUid.isNotBlank())
        val reference = FirebaseStorage.getInstance().reference
            .child("contact_photos/$myUid/$contactUid.jpg")
        reference.putFile(imageUri).await()
        val downloadUrl = reference.downloadUrl.await().toString()
        updateSavedContacts(myUid) { contacts ->
            val old = contacts[contactUid] ?: throw IllegalStateException("Контакт больше не сохранён")
            contacts[contactUid] = old.copy(personalAvatarUrl = downloadUrl)
        }
        return downloadUrl
    }

    suspend fun removePersonalContactPhoto(myUid: String, contactUid: String) {
        require(myUid.isNotBlank() && contactUid.isNotBlank())
        val oldPhoto = decodeSavedContacts(savedContactsDocument(myUid).get().await().get("contacts"))
            .firstOrNull { it.uid == contactUid }?.personalAvatarUrl.orEmpty()
        updateSavedContacts(myUid) { contacts ->
            val old = contacts[contactUid] ?: return@updateSavedContacts
            contacts[contactUid] = old.copy(personalAvatarUrl = "")
        }
        if (oldPhoto.isNotBlank()) {
            try {
                FirebaseStorage.getInstance().getReferenceFromUrl(oldPhoto).delete().await()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun suggestContactPhoto(myUid: String, contactUid: String, imageUri: Uri) {
        require(myUid.isNotBlank() && contactUid.isNotBlank() && myUid != contactUid)
        val suggestionId = UUID.randomUUID().toString()
        val reference = FirebaseStorage.getInstance().reference
            .child("contact_photo_suggestions/$myUid/$contactUid/$suggestionId.jpg")
        reference.putFile(imageUri).await()
        val photoUrl = reference.downloadUrl.await().toString()
        val sender = db.collection("users").document(myUid).get().await()
        val senderName = sender.getString("name")
            ?: sender.getString("username")
            ?: "Пользователь Mayas"
        db.collection("users").document(contactUid)
            .collection("notifications").document(suggestionId)
            .set(
                mapOf(
                    "type" to "contact_photo_suggestion",
                    "title" to "Предложение фотографии",
                    "body" to "$senderName предлагает фотографию для твоего профиля",
                    "fromUid" to myUid,
                    "fromName" to senderName,
                    "photoUrl" to photoUrl,
                    "status" to "pending",
                    "isRead" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun removeContact(myUid: String, contactUid: String) {
        require(myUid.isNotBlank() && contactUid.isNotBlank())
        val oldContact = decodeSavedContacts(savedContactsDocument(myUid).get().await().get("contacts"))
            .firstOrNull { it.uid == contactUid }
        updateSavedContacts(myUid) { contacts -> contacts.remove(contactUid) }
        oldContact?.personalAvatarUrl?.takeIf { it.isNotBlank() }?.let { photoUrl ->
            try {
                FirebaseStorage.getInstance().getReferenceFromUrl(photoUrl).delete().await()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun findRegisteredUsers(normalizedPhones: List<String>): List<MatchedContact> {
        if (normalizedPhones.isEmpty()) return emptyList()
        val distinctPhones = normalizedPhones.distinct()

        val phoneToUid = linkedMapOf<String, String>()
        distinctPhones.chunked(10).forEach { batch ->
            val matches = coroutineScope {
                batch.map { phone ->
                    async {
                        val document = db.collection("phoneIndex")
                            .document(phone)
                            .get()
                            .await()
                        document.getString("uid")?.let { uid -> phone to uid }
                    }
                }.awaitAll()
            }
            matches.filterNotNull().forEach { (phone, uid) ->
                phoneToUid[phone] = uid
            }
        }

        if (phoneToUid.isEmpty()) return emptyList()

        val uidToPhone = phoneToUid.entries.associate { it.value to it.key }
        val result = mutableListOf<MatchedContact>()

        uidToPhone.keys.toList().chunked(10).forEach { batch ->
            val users = coroutineScope {
                batch.map { uid ->
                    async { db.collection("users").document(uid).get().await() }
                }.awaitAll()
            }

            users.forEach { doc ->
                if (!doc.exists()) return@forEach
                val phone = uidToPhone[doc.id] ?: return@forEach
                result.add(
                    MatchedContact(
                        uid = doc.id,
                        deviceName = "",
                        name = doc.getString("name") ?: doc.getString("username") ?: "Без имени",
                        username = doc.getString("username").orEmpty(),
                        avatarUrl = doc.getString("avatarUrl").orEmpty(),
                        phone = phone
                    )
                )
            }
        }
        return result
    }

    suspend fun syncDeviceContacts(context: Context, myUid: String): ContactsSyncResult {
        return withContext(Dispatchers.IO) {
            val deviceContacts = readDeviceContacts(context)
            val phoneToDeviceName = linkedMapOf<String, String>()

            deviceContacts.forEach { contact ->
                val normalized = PhoneUtils.normalize(contact.rawPhone) ?: return@forEach
                if (!phoneToDeviceName.containsKey(normalized)) {
                    phoneToDeviceName[normalized] = contact.name
                }
            }

            val matched = findRegisteredUsers(phoneToDeviceName.keys.toList())
                .filter { it.uid != myUid }
                .map { it.copy(deviceName = phoneToDeviceName[it.phone].orEmpty().ifBlank { it.name }) }

            val merged = updateSavedContacts(myUid) { contacts ->
                matched.forEach { match ->
                    val old = contacts[match.uid]
                    contacts[match.uid] = (old ?: SavedMayasContact(uid = match.uid)).copy(
                        deviceName = match.deviceName,
                        name = match.name,
                        username = match.username,
                        avatarUrl = match.avatarUrl,
                        phone = match.phone
                    )
                }
            }

            val matchedPhones = matched.map { it.phone }.toSet()
            val unregistered = phoneToDeviceName
                .filterKeys { it !in matchedPhones }
                .map { (phone, name) -> UnregisteredContact(deviceName = name, rawPhone = phone) }

            ContactsSyncResult(
                onMayas = matched,
                notOnMayas = unregistered,
                saved = merged.sortedBy { it.displayName.lowercase() }
            )
        }
    }

    private suspend fun loadMatchedUser(uid: String, phone: String): MatchedContact? {
        val doc = db.collection("users").document(uid).get().await()
        if (!doc.exists()) return null
        return MatchedContact(
            uid = doc.id,
            deviceName = "",
            name = doc.getString("name") ?: doc.getString("username") ?: "Без имени",
            username = doc.getString("username").orEmpty(),
            avatarUrl = doc.getString("avatarUrl").orEmpty(),
            phone = phone
        )
    }

    private suspend fun updateSavedContacts(
        myUid: String,
        update: (MutableMap<String, SavedMayasContact>) -> Unit
    ): List<SavedMayasContact> {
        val document = savedContactsDocument(myUid)
        return db.runTransaction { transaction ->
            val current = decodeSavedContacts(transaction.get(document).get("contacts"))
                .associateBy { it.uid }
                .toMutableMap()
            update(current)
            val encoded = current.mapValues { (_, contact) -> contact.toFirestoreMap() }
            transaction.set(document, mapOf("contacts" to encoded))
            current.values.toList()
        }.await()
    }

    private fun decodeSavedContacts(value: Any?): List<SavedMayasContact> {
        val contacts = value as? Map<*, *> ?: return emptyList()
        return contacts.mapNotNull { (key, rawValue) ->
            val uid = key as? String ?: return@mapNotNull null
            val data = rawValue as? Map<*, *> ?: return@mapNotNull null
            SavedMayasContact(
                uid = uid,
                deviceName = data["deviceName"] as? String ?: "",
                customName = data["customName"] as? String ?: "",
                customFirstName = data["customFirstName"] as? String ?: "",
                customLastName = data["customLastName"] as? String ?: "",
                note = data["note"] as? String ?: "",
                personalAvatarUrl = data["personalAvatarUrl"] as? String ?: "",
                name = data["name"] as? String ?: "",
                username = data["username"] as? String ?: "",
                avatarUrl = data["avatarUrl"] as? String ?: "",
                phone = data["phone"] as? String ?: ""
            )
        }
    }

    private fun SavedMayasContact.toFirestoreMap(): Map<String, Any> = mapOf(
        "deviceName" to deviceName,
        "customName" to customName,
        "customFirstName" to customFirstName,
        "customLastName" to customLastName,
        "note" to note,
        "personalAvatarUrl" to personalAvatarUrl,
        "name" to name,
        "username" to username,
        "avatarUrl" to avatarUrl,
        "phone" to phone
    )
}
