package com.example.data

import com.example.model.BhavnaLanguage
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.ui.theme.OrbColorTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BhavnaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeMemories(userId: String): Flow<List<SavedMemory>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeReminders(userId: String): Flow<List<ReminderItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/reminders"
        emitAll(
            db.collection("users").document(uid).collection("reminders")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ReminderItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeRoutines(userId: String): Flow<List<RoutineItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/routines"
        emitAll(
            db.collection("users").document(uid).collection("routines")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RoutineItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeChatSessions(userId: String): Flow<List<ChatSession>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/chats"
        emitAll(
            db.collection("users").document(uid).collection("chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeChatMessages(userId: String, chatId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/chats/$chatId/messages"
        emitAll(
            db.collection("users").document(uid).collection("chats")
                .document(chatId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logStreamError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    suspend fun ensureProfileAndDefaults(
        displayName: String?,
        email: String?,
        photoUrl: String?
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path

            val parts = displayName?.trim()?.split(Regex("\\s+"), limit = 2).orEmpty()
            val firstName = parts.getOrNull(0).orEmpty().take(80)
            val lastName = parts.getOrNull(1).orEmpty().take(80)
            val cleanEmail = email?.trim()?.takeIf { it.isNotBlank() }?.take(320)
            val cleanPhoto = photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)

            val snapshot = userDoc.get().await()
            if (!snapshot.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("firstName", firstName)
                    put("lastName", lastName)
                    if (cleanEmail != null) put("email", cleanEmail)
                    put("voiceId", VoiceOption.PUCK.id)
                    put("orbColor", OrbColorTheme.EMERALD_PULSE.id)
                    put("languageId", BhavnaLanguage.AUTO.id)
                    put("memoryText", "")
                    if (cleanPhoto != null) put("avatarUri", cleanPhoto)
                    put("screenReadingEnabled", false)
                    put("screenControlEnabled", false)
                    put("heyBhavnaEnabled", true)
                    put("bubbleOnHeyBhavnaEnabled", true)
                    put("callAssistantEnabled", false)
                    put("notificationAccessEnabled", false)
                    put("continuousListeningEnabled", false)
                    put("floatingPanelEnabled", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                userDoc.set(payload).await()

                val routinesRef = userDoc.collection("routines")
                val existingRoutines = routinesRef.limit(1).get().await()
                if (existingRoutines.isEmpty) {
                    val defaultRoutineRef = routinesRef.document("good_morning")
                    path = defaultRoutineRef.path
                    defaultRoutineRef.set(
                        mapOf(
                            "userId" to uid,
                            "title" to "Good morning",
                            "steps" to listOf("weather", "memory_dates", "web_search"),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                val missingUpdates = mutableMapOf<String, Any>()
                if (cleanEmail != null && snapshot.getString("email").isNullOrBlank()) {
                    missingUpdates["email"] = cleanEmail
                }
                if (cleanPhoto != null && snapshot.getString("avatarUri").isNullOrBlank()) {
                    missingUpdates["avatarUri"] = cleanPhoto
                }
                if (firstName.isNotBlank() && snapshot.getString("firstName").isNullOrBlank()) {
                    missingUpdates["firstName"] = firstName
                }
                if (lastName.isNotBlank() && snapshot.getString("lastName").isNullOrBlank()) {
                    missingUpdates["lastName"] = lastName
                }
                if (missingUpdates.isNotEmpty()) {
                    missingUpdates["updatedAt"] = FieldValue.serverTimestamp()
                    userDoc.update(missingUpdates).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProfile(
        firstName: String,
        lastName: String,
        voice: VoiceOption,
        memoryText: String,
        avatarUri: String?
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path

            val safeFirst = firstName.trim().take(80)
            val safeLast = lastName.trim().take(80)
            val safeMemory = memoryText.trim().take(2000)
            val safeAvatar = avatarUri?.takeIf { it.isNotBlank() }?.take(500)

            val updates = mutableMapOf<String, Any>(
                "firstName" to safeFirst,
                "lastName" to safeLast,
                "voiceId" to voice.id,
                "memoryText" to safeMemory,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeAvatar != null) {
                updates["avatarUri"] = safeAvatar
            } else {
                updates["avatarUri"] = FieldValue.delete()
            }

            userDoc.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateOrbColor(theme: OrbColorTheme): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path
            userDoc.update(
                mapOf(
                    "orbColor" to theme.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLanguage(language: BhavnaLanguage): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path
            userDoc.update(
                mapOf(
                    "languageId" to language.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVoice(voice: VoiceOption): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path
            userDoc.update(
                mapOf(
                    "voiceId" to voice.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFeatureToggle(fieldName: String, enabled: Boolean): Result<Unit> {
        val allowedFields = setOf(
            "screenReadingEnabled",
            "screenControlEnabled",
            "heyBhavnaEnabled",
            "bubbleOnHeyBhavnaEnabled",
            "callAssistantEnabled",
            "notificationAccessEnabled",
            "continuousListeningEnabled",
            "floatingPanelEnabled"
        )
        require(fieldName in allowedFields) { "Unsupported toggle field: $fieldName" }
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path
            userDoc.update(
                mapOf(
                    fieldName to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun allocateChatSessionId(): String =
        db.collection("users").document(requireUserId()).collection("chats").document().id

    suspend fun createChatSession(
        title: String,
        preview: String = "",
        chatId: String? = null
    ): Result<String> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifBlank { "New Chat" }.take(120)
            val cleanPreview = preview.trim().take(240)
            val chatsRef = db.collection("users").document(uid).collection("chats")
            val docRef = if (!chatId.isNullOrBlank()) chatsRef.document(chatId) else chatsRef.document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "lastMessagePreview" to cleanPreview,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatSessionMeta(
        chatId: String,
        title: String? = null,
        preview: String? = null
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank()) { "Chat ID cannot be blank" }
            val docRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = docRef.path
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (title != null) {
                updates["title"] = title.trim().ifBlank { "New Chat" }.take(120)
            }
            if (preview != null) {
                updates["lastMessagePreview"] = preview.trim().take(240)
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addChatMessage(
        chatId: String,
        role: String,
        text: String,
        imageUri: String? = null,
        hasImage: Boolean = false,
        deviceActionNote: String = ""
    ): Result<String> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank()) { "Chat ID cannot be blank" }
            val safeRole = if (role == "model") "model" else "user"
            val cleanText = text.trim().take(15000)
            val safeAction = deviceActionNote.trim().take(300)
            val docRef = db.collection("users").document(uid)
                .collection("chats").document(chatId)
                .collection("messages").document()
            path = docRef.path
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("chatId", chatId)
                put("role", safeRole)
                put("text", cleanText)
                put("hasImage", hasImage)
                if (!imageUri.isNullOrBlank()) {
                    put("imageUri", imageUri.take(600))
                }
                put("deviceActionNote", safeAction)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatMessage(
        chatId: String,
        messageId: String,
        text: String,
        deviceActionNote: String = ""
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank() && messageId.isNotBlank())
            val docRef = db.collection("users").document(uid)
                .collection("chats").document(chatId)
                .collection("messages").document(messageId)
            path = docRef.path
            val updates = mutableMapOf<String, Any>(
                "text" to text.trim().take(15000),
                "deviceActionNote" to deviceActionNote.trim().take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChatSession(chatId: String): Result<List<String>> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank()) { "Chat ID cannot be blank" }
            val chatDoc = db.collection("users").document(uid).collection("chats").document(chatId)
            path = chatDoc.path
            val msgDocs = chatDoc.collection("messages").get().await().documents
            val imageUris = msgDocs.mapNotNull { it.getString("imageUri") }
            if (msgDocs.isNotEmpty()) {
                val batch = db.batch()
                msgDocs.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            chatDoc.delete().await()
            Result.success(imageUris)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemory(content: String, source: String = "assistant"): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanContent = content.trim().take(500)
            require(cleanContent.isNotEmpty()) { "Memory content cannot be empty" }
            val safeSource = if (source == "user") "user" else "assistant"
            val docRef = db.collection("users").document(uid).collection("memories").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "content" to cleanContent,
                    "source" to safeSource,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemory(memoryId: String, content: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank()) { "Memory ID cannot be blank" }
            val cleanContent = content.trim().take(500)
            require(cleanContent.isNotEmpty()) { "Memory content cannot be empty" }
            val docRef = db.collection("users").document(uid)
                .collection("memories").document(memoryId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "content" to cleanContent,
                    "source" to "user",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank()) { "Memory ID cannot be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("memories").document(memoryId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllMemories(): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("memories")
            path = colRef.path
            val docs = colRef.get().await().documents
            if (docs.isNotEmpty()) {
                val batch = db.batch()
                docs.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addReminder(title: String, triggerTimeLabel: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(240)
            require(cleanTitle.isNotEmpty()) { "Reminder title cannot be empty" }
            val cleanLabel = triggerTimeLabel.trim().take(100)
            val docRef = db.collection("users").document(uid).collection("reminders").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "triggerTimeLabel" to cleanLabel,
                    "completed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReminderCompleted(reminderId: String, completed: Boolean): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank()) { "Reminder ID cannot be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("reminders").document(reminderId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(reminderId.isNotBlank()) { "Reminder ID cannot be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("reminders").document(reminderId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addRoutine(title: String, steps: List<String>): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Routine title cannot be empty" }
            val cleanSteps = steps.map { it.trim().take(60) }.filter { it.isNotEmpty() }.take(10)
            require(cleanSteps.isNotEmpty()) { "Routine must include at least one step" }
            val docRef = db.collection("users").document(uid).collection("routines").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "steps" to cleanSteps,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(routineId.isNotBlank()) { "Routine ID cannot be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("routines").document(routineId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            path = userDoc.path
            val chatDocs = userDoc.collection("chats").get().await().documents
            for (chatDoc in chatDocs) {
                val msgs = chatDoc.reference.collection("messages").get().await().documents
                if (msgs.isNotEmpty()) {
                    val batch = db.batch()
                    msgs.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
                chatDoc.reference.delete().await()
            }
            val subCollections = listOf("memories", "reminders", "routines")
            for (sub in subCollections) {
                val docs = userDoc.collection(sub).get().await().documents
                if (docs.isNotEmpty()) {
                    val batch = db.batch()
                    docs.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            userDoc.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
