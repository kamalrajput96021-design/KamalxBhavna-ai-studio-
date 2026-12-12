package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AssistantTurnResult
import com.example.ai.BhavnaAiService
import com.example.ai.ImageUtils
import com.example.data.BhavnaRepository
import com.example.data.LocalPreferencesStore
import com.example.device.DeviceController
import com.example.device.RequiredSystemPermission
import com.example.model.AssistantState
import com.example.model.BhavnaLanguage
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.ConversationTurn
import com.example.model.DeviceActionType
import com.example.model.DiagnosticCheck
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.service.BhavnaServiceBridge
import com.example.ui.components.PermissionRequestTarget
import com.example.ui.theme.OrbColorTheme
import com.example.voice.VoiceEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val TAG = "BhavnaViewModel"

sealed interface SyncState {
    data object Loading : SyncState
    data object Ready : SyncState
    data class Error(val message: String) : SyncState
}

data class BhavnaUiState(
    val profile: UserProfile = UserProfile(),
    val memories: List<SavedMemory> = emptyList(),
    val reminders: List<ReminderItem> = emptyList(),
    val routines: List<RoutineItem> = emptyList(),
    val optionalApiKey: String = "",
    val ttsMuted: Boolean = false,
    val syncState: SyncState = SyncState.Loading
)

@OptIn(ExperimentalCoroutinesApi::class)
class BhavnaViewModel(
    private val repository: BhavnaRepository,
    private val localPrefs: LocalPreferencesStore,
    private val aiService: BhavnaAiService,
    private val voiceEngine: VoiceEngine,
    private val deviceController: DeviceController,
    private val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?,
    private val userPhotoUrl: String?
) : ViewModel() {

    private val conversationHistory = mutableListOf<Content>()
    private var orbTurnJob: Job? = null
    private var chatGenerationJob: Job? = null

    private val _assistantState = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _continuousOrbActive = MutableStateFlow(false)
    val continuousOrbActive: StateFlow<Boolean> = _continuousOrbActive.asStateFlow()

    private val _lastTurn = MutableStateFlow<ConversationTurn?>(null)
    val lastTurn: StateFlow<ConversationTurn?> = _lastTurn.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _pendingPermissionPrompt = MutableStateFlow<PermissionRequestTarget?>(null)
    val pendingPermissionPrompt: StateFlow<PermissionRequestTarget?> = _pendingPermissionPrompt.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<DiagnosticCheck>?>(null)
    val selfTestResults: StateFlow<List<DiagnosticCheck>?> = _selfTestResults.asStateFlow()

    private val _isRunningSelfTest = MutableStateFlow(false)
    val isRunningSelfTest: StateFlow<Boolean> = _isRunningSelfTest.asStateFlow()

    // ChatGPT / Gemini Chat State
    private val _isChatOpen = MutableStateFlow(false)
    val isChatOpen: StateFlow<Boolean> = _isChatOpen.asStateFlow()

    private val _activeChatId = MutableStateFlow("")
    val activeChatId: StateFlow<String> = _activeChatId.asStateFlow()

    private val _pendingChatImageUri = MutableStateFlow<String?>(null)
    val pendingChatImageUri: StateFlow<String?> = _pendingChatImageUri.asStateFlow()

    private val _isAttachingImage = MutableStateFlow(false)
    val isAttachingImage: StateFlow<Boolean> = _isAttachingImage.asStateFlow()

    private val _isGeneratingChatReply = MutableStateFlow(false)
    val isGeneratingChatReply: StateFlow<Boolean> = _isGeneratingChatReply.asStateFlow()

    private val _streamingChatReply = MutableStateFlow("")
    val streamingChatReply: StateFlow<String> = _streamingChatReply.asStateFlow()

    private val _isChatMicListening = MutableStateFlow(false)
    val isChatMicListening: StateFlow<Boolean> = _isChatMicListening.asStateFlow()

    val audioLevel: StateFlow<Float> = voiceEngine.audioLevel
    val partialTranscript: StateFlow<String> = voiceEngine.partialTranscript
    val isSpeaking: StateFlow<Boolean> = voiceEngine.isSpeaking
    val serviceRunning: StateFlow<Boolean> = BhavnaServiceBridge.isServiceRunning
    val continuousListeningActive: StateFlow<Boolean> = BhavnaServiceBridge.isContinuousListening
    val floatingPanelVisible: StateFlow<Boolean> = BhavnaServiceBridge.isFloatingPanelVisible
    val serviceAssistantState: StateFlow<AssistantState> = BhavnaServiceBridge.serviceAssistantState
    val servicePartialTranscript: StateFlow<String> = BhavnaServiceBridge.servicePartialTranscript
    val serviceAudioLevel: StateFlow<Float> = BhavnaServiceBridge.serviceAudioLevel
    val serviceLastTurn: StateFlow<ConversationTurn?> = BhavnaServiceBridge.serviceLastTurn

    private val _syncError = MutableStateFlow<String?>(null)

    val chatSessions: StateFlow<List<ChatSession>> = repository.observeChatSessions(currentUserId)
        .catch { error ->
            Log.w(TAG, "Error observing chat sessions", error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val chatMessages: StateFlow<List<ChatMessage>> = _activeChatId
        .flatMapLatest { chatId ->
            if (chatId.isBlank()) flowOf(emptyList())
            else repository.observeChatMessages(currentUserId, chatId)
                .catch { error ->
                    Log.w(TAG, "Error observing chat messages", error)
                    emit(emptyList())
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val uiState: StateFlow<BhavnaUiState> = combine(
        repository.observeProfile(currentUserId)
            .catch { error -> handleStreamError("profile", error); emit(null) },
        repository.observeMemories(currentUserId)
            .catch { error -> handleStreamError("memories", error); emit(emptyList()) },
        repository.observeReminders(currentUserId)
            .catch { error -> handleStreamError("reminders", error); emit(emptyList()) },
        repository.observeRoutines(currentUserId)
            .catch { error -> handleStreamError("routines", error); emit(emptyList()) },
        combine(localPrefs.optionalApiKey, localPrefs.ttsMuted) { apiKey, muted -> apiKey to muted }
    ) { profile, memories, reminders, routines, prefs ->
        val err = _syncError.value
        val syncState = when {
            err != null -> SyncState.Error(err)
            profile == null -> SyncState.Loading
            else -> SyncState.Ready
        }
        val resolvedProfile = profile ?: UserProfile(userId = currentUserId)
        BhavnaServiceBridge.updatePreferences(
            language = resolvedProfile.resolvedLanguage,
            theme = resolvedProfile.resolvedOrbTheme,
            voice = resolvedProfile.resolvedVoice,
            muted = prefs.second,
            callAssistant = resolvedProfile.callAssistantEnabled
        )
        BhavnaUiState(
            profile = resolvedProfile,
            memories = memories,
            reminders = reminders,
            routines = routines,
            optionalApiKey = prefs.first,
            ttsMuted = prefs.second,
            syncState = syncState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = BhavnaUiState()
    )

    init {
        viewModelScope.launch {
            val result = repository.ensureProfileAndDefaults(
                displayName = userDisplayName,
                email = userEmail,
                photoUrl = userPhotoUrl
            )
            result.onFailure { e ->
                _syncError.value = e.localizedMessage ?: "Failed to initialize profile."
            }
        }
        viewModelScope.launch {
            val savedChatId = localPrefs.getActiveChatIdNow()
            if (savedChatId.isNotBlank()) {
                _activeChatId.value = savedChatId
            }
        }
        viewModelScope.launch {
            voiceEngine.isSpeaking.collect { speakingNow ->
                if (!speakingNow) {
                    voiceEngine.setProcessingBusy(false)
                    if (_assistantState.value is AssistantState.Speaking) {
                        _assistantState.value = if (_continuousOrbActive.value && !_isChatOpen.value) {
                            AssistantState.Listening
                        } else {
                            AssistantState.Idle
                        }
                    }
                }
            }
        }
    }

    private fun handleStreamError(source: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing $source", rootError)
        _syncError.value = rootError.localizedMessage ?: "Failed to sync $source."
    }

    fun startVoiceCapture() {
        if (BhavnaServiceBridge.isContinuousListening.value) {
            _bannerMessage.value = "Live background listening is active. Tap Stop to pause."
            return
        }
        if (_assistantState.value is AssistantState.Speaking) {
            // Natural voice interruption (barge-in): stop speaking and immediately listen
            voiceEngine.stopSpeaking()
            voiceEngine.setProcessingBusy(false)
            _continuousOrbActive.value = true
            if (voiceEngine.isListening.value) {
                _assistantState.value = AssistantState.Listening
            } else {
                beginOrbListeningTurn()
            }
            return
        }
        if (_continuousOrbActive.value || voiceEngine.isListening.value) {
            stopListeningOrSpeaking()
            return
        }

        _continuousOrbActive.value = true
        beginOrbListeningTurn()
    }

    private fun beginOrbListeningTurn() {
        if (_isChatOpen.value || BhavnaServiceBridge.isContinuousListening.value) return
        _assistantState.value = AssistantState.Listening
        voiceEngine.startContinuousAudioCapture(
            singleShot = false,
            onSpeechStarted = {
                if (_continuousOrbActive.value && orbTurnJob?.isActive != true && !voiceEngine.isSpeaking.value) {
                    _assistantState.value = AssistantState.Listening
                }
            },
            onSpeechCaptured = { wavBytes ->
                if (_continuousOrbActive.value && !_isChatOpen.value) {
                    processOrbAudioTurn(wavBytes)
                }
            },
            onError = { message ->
                _continuousOrbActive.value = false
                voiceEngine.setProcessingBusy(false)
                _assistantState.value = AssistantState.Error(message)
            }
        )
    }

    private fun processOrbAudioTurn(audioWavBytes: ByteArray) {
        if (orbTurnJob?.isActive == true) return
        val snapshot = uiState.value
        voiceEngine.setProcessingBusy(true)
        orbTurnJob = viewModelScope.launch {
            _assistantState.value = AssistantState.Thinking
            try {
                val result = aiService.askBhavnaWithAudio(
                    audioWavBytes = audioWavBytes,
                    profile = snapshot.profile,
                    memories = snapshot.memories,
                    reminders = snapshot.reminders,
                    routines = snapshot.routines,
                    history = conversationHistory.toList(),
                    chatMode = false,
                    onPartialUpdate = { partial ->
                        _assistantState.value = AssistantState.Streaming(partial)
                    }
                )
                if (result.isUnclearAudio) {
                    // Ignore ambient noise/silence completely without error sound or filler speech
                    _assistantState.value = if (_continuousOrbActive.value) {
                        AssistantState.Listening
                    } else {
                        AssistantState.Idle
                    }
                    return@launch
                }
                val promptLabel = result.userTranscript.ifBlank { "[Voice]" }
                applyAssistantResultForOrb(promptLabel, result, snapshot)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Bhavna AI audio turn timed out", e)
                _assistantState.value = AssistantState.Error(
                    "Bhavna took too long to reply. Please speak again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Bhavna AI audio turn failed", e)
                _assistantState.value = AssistantState.Error(
                    e.localizedMessage ?: "Bhavna could not process your voice."
                )
            } finally {
                if (!voiceEngine.isSpeaking.value) {
                    voiceEngine.setProcessingBusy(false)
                    if (_assistantState.value is AssistantState.Thinking ||
                        _assistantState.value is AssistantState.Streaming
                    ) {
                        _assistantState.value = if (_continuousOrbActive.value && !_isChatOpen.value) {
                            AssistantState.Listening
                        } else {
                            AssistantState.Idle
                        }
                    }
                }
            }
        }
    }

    fun stopListeningOrSpeaking(context: Context? = null) {
        _continuousOrbActive.value = false
        _isChatMicListening.value = false
        orbTurnJob?.cancel()
        voiceEngine.setProcessingBusy(false)
        voiceEngine.cancelListening()
        voiceEngine.stopSpeaking()
        _assistantState.value = AssistantState.Idle
        if (context != null && BhavnaServiceBridge.isServiceRunning.value) {
            stopForegroundAssistant(context)
        }
    }

    fun sendPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        val snapshot = uiState.value
        orbTurnJob?.cancel()
        voiceEngine.setProcessingBusy(true)
        orbTurnJob = viewModelScope.launch {
            _assistantState.value = AssistantState.Thinking
            try {
                val result = aiService.askBhavna(
                    userMessage = prompt,
                    profile = snapshot.profile,
                    memories = snapshot.memories,
                    reminders = snapshot.reminders,
                    routines = snapshot.routines,
                    history = conversationHistory.toList(),
                    chatMode = false,
                    onPartialUpdate = { partial ->
                        _assistantState.value = AssistantState.Streaming(partial)
                    }
                )
                applyAssistantResultForOrb(prompt, result, snapshot)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Bhavna AI timed out", e)
                _assistantState.value = AssistantState.Error(
                    "Bhavna took too long to reply. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Bhavna AI failed", e)
                _assistantState.value = AssistantState.Error(
                    e.localizedMessage ?: "Bhavna could not complete your request."
                )
            } finally {
                if (!voiceEngine.isSpeaking.value) {
                    voiceEngine.setProcessingBusy(false)
                    if (_assistantState.value is AssistantState.Thinking ||
                        _assistantState.value is AssistantState.Streaming
                    ) {
                        _assistantState.value = if (_continuousOrbActive.value && !_isChatOpen.value) {
                            AssistantState.Listening
                        } else {
                            AssistantState.Idle
                        }
                    }
                }
            }
        }
    }

    private suspend fun applyAssistantResultForOrb(
        userPromptText: String,
        result: AssistantTurnResult,
        snapshot: BhavnaUiState
    ) {
        var actionNote = ""
        var finalReply = result.reply
        if (result.deviceAction.type != DeviceActionType.NONE) {
            val actionResult = deviceController.execute(result.deviceAction, snapshot.profile)
            actionNote = actionResult.statusMessage
            when (actionResult.requiredPermission) {
                RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL -> {
                    _pendingPermissionPrompt.value = PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL
                }
                RequiredSystemPermission.NOTIFICATION_ACCESS -> {
                    _pendingPermissionPrompt.value = PermissionRequestTarget.NOTIFICATION_ACCESS
                }
                RequiredSystemPermission.NONE -> Unit
            }
            if (!actionResult.executed && actionResult.statusMessage.isNotBlank()) {
                finalReply = actionResult.statusMessage
            } else if (actionResult.executed &&
                (result.deviceAction.type == DeviceActionType.READ_SCREEN ||
                    result.deviceAction.type == DeviceActionType.READ_NOTIFICATIONS)
            ) {
                finalReply = actionResult.statusMessage
            } else if (actionResult.executed && finalReply.isBlank()) {
                finalReply = actionResult.statusMessage
            }
        }

        conversationHistory.add(content("user") { text(userPromptText) })
        conversationHistory.add(content("model") { text(finalReply) })
        if (conversationHistory.size > 20) {
            repeat(2) { conversationHistory.removeAt(0) }
        }

        result.memoriesToSave.forEach { fact ->
            repository.addMemory(fact, source = "assistant")
        }
        result.remindersToAdd.forEach { (title, timeLabel) ->
            repository.addReminder(title, timeLabel)
        }
        result.routineToAdd?.let { (title, steps) ->
            repository.addRoutine(title, steps)
        }

        _lastTurn.value = ConversationTurn(
            userPrompt = userPromptText,
            assistantReply = finalReply,
            savedMemories = result.memoriesToSave,
            addedReminders = result.remindersToAdd.map { it.first },
            deviceActionNote = actionNote
        )

        if (!snapshot.ttsMuted && voiceEngine.isTtsReady() && finalReply.isNotBlank()) {
            _assistantState.value = AssistantState.Speaking(finalReply)
            voiceEngine.speak(
                text = finalReply,
                voiceOption = snapshot.profile.resolvedVoice,
                muted = false,
                language = snapshot.profile.resolvedLanguage
            )
        } else {
            _assistantState.value = if (_continuousOrbActive.value && !_isChatOpen.value) {
                AssistantState.Listening
            } else {
                AssistantState.Idle
            }
        }
    }

    // --- Full ChatGPT / Gemini Multimodal Chat Actions ---

    fun openChat() {
        _continuousOrbActive.value = false
        orbTurnJob?.cancel()
        voiceEngine.setProcessingBusy(false)
        voiceEngine.cancelListening()
        voiceEngine.stopSpeaking()
        _assistantState.value = AssistantState.Idle
        _isChatOpen.value = true
    }

    fun closeChat() {
        _isChatMicListening.value = false
        voiceEngine.cancelListening()
        _isChatOpen.value = false
    }

    fun startNewChat() {
        chatGenerationJob?.cancel()
        _isGeneratingChatReply.value = false
        _streamingChatReply.value = ""
        _pendingChatImageUri.value = null
        _activeChatId.value = ""
        viewModelScope.launch {
            localPrefs.setActiveChatId("")
        }
    }

    fun selectChatSession(chatId: String) {
        chatGenerationJob?.cancel()
        _isGeneratingChatReply.value = false
        _streamingChatReply.value = ""
        _pendingChatImageUri.value = null
        _activeChatId.value = chatId
        viewModelScope.launch {
            localPrefs.setActiveChatId(chatId)
        }
    }

    fun deleteChatSession(context: Context, chatId: String) {
        viewModelScope.launch {
            repository.deleteChatSession(chatId)
                .onSuccess { deletedImageUris ->
                    deletedImageUris.forEach { uri -> ImageUtils.deleteOwnedImage(context, uri) }
                    if (_activeChatId.value == chatId) {
                        _activeChatId.value = ""
                        localPrefs.setActiveChatId("")
                    }
                    _bannerMessage.value = "Chat deleted"
                }
                .onFailure { e ->
                    _bannerMessage.value = e.localizedMessage ?: "Failed to delete chat."
                }
        }
    }

    fun attachChatImage(context: Context, uri: android.net.Uri) {
        viewModelScope.launch {
            _isAttachingImage.value = true
            val persisted = ImageUtils.persistImageToAppStorage(context, uri)
            _isAttachingImage.value = false
            if (persisted != null) {
                _pendingChatImageUri.value?.let { old -> ImageUtils.deleteOwnedImage(context, old) }
                _pendingChatImageUri.value = persisted
            } else {
                _bannerMessage.value = "Could not load selected image."
            }
        }
    }

    fun clearPendingChatImage(context: Context? = null) {
        val current = _pendingChatImageUri.value
        _pendingChatImageUri.value = null
        if (context != null && current != null) {
            ImageUtils.deleteOwnedImage(context, current)
        }
    }

    fun startChatVoiceInput(context: Context) {
        if (_isChatMicListening.value) {
            _isChatMicListening.value = false
            voiceEngine.stopListening()
            return
        }
        _isChatMicListening.value = true
        voiceEngine.startContinuousAudioCapture(
            singleShot = true,
            onSpeechCaptured = { wavBytes ->
                _isChatMicListening.value = false
                sendChatAudioMessage(context, wavBytes)
            },
            onError = { message ->
                _isChatMicListening.value = false
                _bannerMessage.value = message
            }
        )
    }

    private fun sendChatAudioMessage(context: Context, audioWavBytes: ByteArray) {
        if (_isGeneratingChatReply.value) return
        chatGenerationJob?.cancel()
        chatGenerationJob = viewModelScope.launch {
            _isGeneratingChatReply.value = true
            _streamingChatReply.value = ""
            var ensuredChatId = _activeChatId.value
            try {
                val existingHistory = if (ensuredChatId.isNotBlank()) {
                    chatMessages.value.takeLast(16).map { msg ->
                        content(if (msg.role == "model") "model" else "user") {
                            text(msg.text.ifBlank { "[Image attachment]" })
                        }
                    }
                } else emptyList()

                val snapshot = uiState.value
                val result = aiService.askBhavnaWithAudio(
                    audioWavBytes = audioWavBytes,
                    profile = snapshot.profile,
                    memories = snapshot.memories,
                    reminders = snapshot.reminders,
                    routines = snapshot.routines,
                    history = existingHistory,
                    chatMode = true,
                    onPartialUpdate = { partial ->
                        _streamingChatReply.value = partial
                    }
                )

                if (result.isUnclearAudio) {
                    return@launch
                }

                val transcript = result.userTranscript.ifBlank { "[Voice message]" }
                if (ensuredChatId.isBlank()) {
                    val created = repository.createChatSession(transcript.take(48), transcript)
                    ensuredChatId = created.getOrThrow()
                    _activeChatId.value = ensuredChatId
                    localPrefs.setActiveChatId(ensuredChatId)
                }

                repository.addChatMessage(
                    chatId = ensuredChatId,
                    role = "user",
                    text = transcript
                ).getOrThrow()

                var actionNote = ""
                var finalReply = result.reply
                if (result.deviceAction.type != DeviceActionType.NONE) {
                    val actionResult = deviceController.execute(result.deviceAction, snapshot.profile)
                    actionNote = actionResult.statusMessage
                    when (actionResult.requiredPermission) {
                        RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL -> {
                            _pendingPermissionPrompt.value = PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL
                        }
                        RequiredSystemPermission.NOTIFICATION_ACCESS -> {
                            _pendingPermissionPrompt.value = PermissionRequestTarget.NOTIFICATION_ACCESS
                        }
                        RequiredSystemPermission.NONE -> Unit
                    }
                    if (!actionResult.executed && actionResult.statusMessage.isNotBlank()) {
                        finalReply = "$finalReply\n\n> ${actionResult.statusMessage}"
                    } else if (actionResult.executed &&
                        (result.deviceAction.type == DeviceActionType.READ_SCREEN ||
                            result.deviceAction.type == DeviceActionType.READ_NOTIFICATIONS)
                    ) {
                        finalReply = actionResult.statusMessage
                    }
                }

                repository.addChatMessage(
                    chatId = ensuredChatId,
                    role = "model",
                    text = finalReply,
                    deviceActionNote = actionNote
                )
                repository.updateChatSessionMeta(
                    chatId = ensuredChatId,
                    preview = finalReply.take(160)
                )

                result.memoriesToSave.forEach { fact -> repository.addMemory(fact, source = "assistant") }
                result.remindersToAdd.forEach { (title, timeLabel) -> repository.addReminder(title, timeLabel) }
                result.routineToAdd?.let { (title, steps) -> repository.addRoutine(title, steps) }

                if (!snapshot.ttsMuted && voiceEngine.isTtsReady() && finalReply.isNotBlank()) {
                    voiceEngine.speak(
                        text = finalReply,
                        voiceOption = snapshot.profile.resolvedVoice,
                        muted = false,
                        language = snapshot.profile.resolvedLanguage
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat audio message failed", e)
                _bannerMessage.value = e.localizedMessage ?: "Bhavna could not process voice."
            } finally {
                _isGeneratingChatReply.value = false
                _streamingChatReply.value = ""
            }
        }
    }

    fun sendChatMessage(
        context: Context,
        rawText: String,
        speakReply: Boolean = false
    ) {
        val cleanText = rawText.trim()
        val imageUri = _pendingChatImageUri.value
        if (cleanText.isEmpty() && imageUri == null) return
        if (_isGeneratingChatReply.value) return

        val effectivePrompt = cleanText.ifBlank { "Please analyze and explain this image." }
        _pendingChatImageUri.value = null
        chatGenerationJob?.cancel()
        chatGenerationJob = viewModelScope.launch {
            _isGeneratingChatReply.value = true
            _streamingChatReply.value = ""
            var ensuredChatId = _activeChatId.value
            try {
                if (ensuredChatId.isBlank()) {
                    val title = cleanText.take(48).ifBlank { "Image analysis" }
                    val created = repository.createChatSession(title, effectivePrompt)
                    ensuredChatId = created.getOrThrow()
                    _activeChatId.value = ensuredChatId
                    localPrefs.setActiveChatId(ensuredChatId)
                }

                val existingHistory = chatMessages.value.takeLast(16).map { msg ->
                    content(if (msg.role == "model") "model" else "user") {
                        text(msg.text.ifBlank { "[Image attachment]" })
                    }
                }

                repository.addChatMessage(
                    chatId = ensuredChatId,
                    role = "user",
                    text = effectivePrompt,
                    imageUri = imageUri,
                    hasImage = imageUri != null
                ).getOrThrow()

                val snapshot = uiState.value
                val bitmap = ImageUtils.decodeBitmapSafely(context, imageUri, maxDimension = 1280)
                val result = try {
                    aiService.askBhavna(
                        userMessage = effectivePrompt,
                        profile = snapshot.profile,
                        memories = snapshot.memories,
                        reminders = snapshot.reminders,
                        routines = snapshot.routines,
                        history = existingHistory,
                        chatMode = true,
                        imageBitmap = bitmap,
                        onPartialUpdate = { partial ->
                            _streamingChatReply.value = partial
                        }
                    )
                } finally {
                    bitmap?.recycle()
                }

                var actionNote = ""
                var finalReply = result.reply
                if (result.deviceAction.type != DeviceActionType.NONE) {
                    val actionResult = deviceController.execute(result.deviceAction, snapshot.profile)
                    actionNote = actionResult.statusMessage
                    when (actionResult.requiredPermission) {
                        RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL -> {
                            _pendingPermissionPrompt.value = PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL
                        }
                        RequiredSystemPermission.NOTIFICATION_ACCESS -> {
                            _pendingPermissionPrompt.value = PermissionRequestTarget.NOTIFICATION_ACCESS
                        }
                        RequiredSystemPermission.NONE -> Unit
                    }
                    if (!actionResult.executed && actionResult.statusMessage.isNotBlank()) {
                        finalReply = "$finalReply\n\n> ${actionResult.statusMessage}"
                    } else if (actionResult.executed &&
                        (result.deviceAction.type == DeviceActionType.READ_SCREEN ||
                            result.deviceAction.type == DeviceActionType.READ_NOTIFICATIONS)
                    ) {
                        finalReply = actionResult.statusMessage
                    }
                }

                repository.addChatMessage(
                    chatId = ensuredChatId,
                    role = "model",
                    text = finalReply,
                    deviceActionNote = actionNote
                )
                repository.updateChatSessionMeta(
                    chatId = ensuredChatId,
                    preview = finalReply.take(160)
                )

                result.memoriesToSave.forEach { fact -> repository.addMemory(fact, source = "assistant") }
                result.remindersToAdd.forEach { (title, timeLabel) -> repository.addReminder(title, timeLabel) }
                result.routineToAdd?.let { (title, steps) -> repository.addRoutine(title, steps) }

                if (speakReply && !snapshot.ttsMuted && voiceEngine.isTtsReady()) {
                    voiceEngine.speak(
                        text = finalReply,
                        voiceOption = snapshot.profile.resolvedVoice,
                        muted = false,
                        language = snapshot.profile.resolvedLanguage
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat message generation failed", e)
                val errorText = e.localizedMessage ?: "Bhavna could not generate a response."
                _bannerMessage.value = errorText
                if (ensuredChatId.isNotBlank()) {
                    repository.addChatMessage(
                        chatId = ensuredChatId,
                        role = "model",
                        text = "Error: $errorText"
                    )
                }
            } finally {
                _isGeneratingChatReply.value = false
                _streamingChatReply.value = ""
            }
        }
    }

    fun regenerateLastChatReply(context: Context) {
        if (_isGeneratingChatReply.value) return
        val messages = chatMessages.value
        val lastUserIdx = messages.indexOfLast { it.role == "user" }
        if (lastUserIdx == -1) return
        val lastUserMsg = messages[lastUserIdx]
        val existingModelMsg = messages.drop(lastUserIdx + 1).lastOrNull { it.role == "model" }
        val priorHistory = messages.take(lastUserIdx).takeLast(14).map { msg ->
            content(if (msg.role == "model") "model" else "user") {
                text(msg.text.ifBlank { "[Image attachment]" })
            }
        }
        val chatId = _activeChatId.value
        if (chatId.isBlank()) return

        chatGenerationJob?.cancel()
        chatGenerationJob = viewModelScope.launch {
            _isGeneratingChatReply.value = true
            _streamingChatReply.value = ""
            try {
                val snapshot = uiState.value
                val bitmap = ImageUtils.decodeBitmapSafely(context, lastUserMsg.imageUri, maxDimension = 1280)
                val result = try {
                    aiService.askBhavna(
                        userMessage = lastUserMsg.text,
                        profile = snapshot.profile,
                        memories = snapshot.memories,
                        reminders = snapshot.reminders,
                        routines = snapshot.routines,
                        history = priorHistory,
                        chatMode = true,
                        imageBitmap = bitmap,
                        onPartialUpdate = { partial ->
                            _streamingChatReply.value = partial
                        }
                    )
                } finally {
                    bitmap?.recycle()
                }

                var actionNote = ""
                var finalReply = result.reply
                if (result.deviceAction.type != DeviceActionType.NONE) {
                    val actionResult = deviceController.execute(result.deviceAction, snapshot.profile)
                    actionNote = actionResult.statusMessage
                }

                if (existingModelMsg != null) {
                    repository.updateChatMessage(
                        chatId = chatId,
                        messageId = existingModelMsg.id,
                        text = finalReply,
                        deviceActionNote = actionNote
                    )
                } else {
                    repository.addChatMessage(
                        chatId = chatId,
                        role = "model",
                        text = finalReply,
                        deviceActionNote = actionNote
                    )
                }
                repository.updateChatSessionMeta(chatId = chatId, preview = finalReply.take(160))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Regenerate failed", e)
                _bannerMessage.value = e.localizedMessage ?: "Failed to regenerate response."
            } finally {
                _isGeneratingChatReply.value = false
                _streamingChatReply.value = ""
            }
        }
    }

    fun speakMessageText(text: String) {
        val snapshot = uiState.value
        if (voiceEngine.isSpeaking.value) {
            voiceEngine.stopSpeaking()
        } else {
            voiceEngine.speak(
                text = text,
                voiceOption = snapshot.profile.resolvedVoice,
                muted = false,
                language = snapshot.profile.resolvedLanguage
            )
        }
    }

    fun stopSpeakingOnly() {
        voiceEngine.stopSpeaking()
    }

    fun runRoutine(routine: RoutineItem) {
        val stepsText = routine.steps.joinToString(" -> ")
        val prompt = "Run my '${routine.title}' routine now. Execute these steps in order: $stepsText. Give me a helpful, concise briefing."
        sendPrompt(prompt)
    }

    fun clearLastTurn() {
        _lastTurn.value = null
        BhavnaServiceBridge.updateLastTurn(null)
        if (_assistantState.value is AssistantState.Error) {
            _assistantState.value = AssistantState.Idle
        }
        if (BhavnaServiceBridge.serviceAssistantState.value is AssistantState.Error) {
            BhavnaServiceBridge.updateAssistantState(AssistantState.Idle)
        }
    }

    fun dismissPermissionPrompt() {
        _pendingPermissionPrompt.value = null
    }

    fun selectOrbColor(theme: OrbColorTheme) {
        BhavnaServiceBridge.updatePreferences(theme = theme)
        viewModelScope.launch {
            repository.updateOrbColor(theme).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not save theme color."
            }
        }
    }

    fun selectLanguage(language: BhavnaLanguage, context: Context? = null) {
        BhavnaServiceBridge.updatePreferences(language = language)
        viewModelScope.launch {
            localPrefs.setSelectedLanguage(language)
            repository.updateLanguage(language).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not save language."
            }
            if (context != null) {
                BhavnaServiceBridge.notifyConfigChanged(context)
            }
        }
    }

    fun selectVoice(voice: VoiceOption, context: Context? = null) {
        BhavnaServiceBridge.updatePreferences(voice = voice)
        viewModelScope.launch {
            repository.updateVoice(voice).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not save voice."
            }
            if (context != null) {
                BhavnaServiceBridge.notifyConfigChanged(context)
            }
        }
    }

    fun setContinuousListeningEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                _continuousOrbActive.value = false
                orbTurnJob?.cancel()
                voiceEngine.setProcessingBusy(false)
                voiceEngine.cancelListening()
                _assistantState.value = AssistantState.Idle
            }
            localPrefs.setContinuousListeningEnabled(enabled)
            repository.updateFeatureToggle("continuousListeningEnabled", enabled).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not update continuous voice setting."
            }
            val floatingEnabled = uiState.value.profile.floatingPanelEnabled &&
                BhavnaServiceBridge.canDrawOverlays(context)
            BhavnaServiceBridge.startOrUpdateService(
                context = context,
                continuousListening = enabled,
                floatingPanel = floatingEnabled
            )
        }
    }

    fun setFloatingPanelEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setFloatingPanelEnabled(enabled)
            repository.updateFeatureToggle("floatingPanelEnabled", enabled).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not update floating panel setting."
            }
            val continuous = uiState.value.profile.continuousListeningEnabled
            BhavnaServiceBridge.startOrUpdateService(
                context = context,
                continuousListening = continuous,
                floatingPanel = enabled
            )
        }
    }

    fun stopForegroundAssistant(context: Context) {
        viewModelScope.launch {
            localPrefs.setContinuousListeningEnabled(false)
            localPrefs.setFloatingPanelEnabled(false)
            repository.updateFeatureToggle("continuousListeningEnabled", false)
            repository.updateFeatureToggle("floatingPanelEnabled", false)
            BhavnaServiceBridge.stopService(context)
        }
    }

    fun toggleFeature(fieldName: String, enabled: Boolean) {
        if (fieldName == "callAssistantEnabled") {
            BhavnaServiceBridge.updateCallAssistantEnabled(enabled)
        }
        viewModelScope.launch {
            repository.updateFeatureToggle(fieldName, enabled).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not update setting."
            }
        }
    }

    fun toggleTtsMuted(context: Context? = null) {
        val next = !uiState.value.ttsMuted
        if (next) voiceEngine.stopSpeaking()
        if (context != null && BhavnaServiceBridge.isServiceRunning.value) {
            BhavnaServiceBridge.toggleMute(context)
        } else {
            BhavnaServiceBridge.updateMuted(next)
        }
        viewModelScope.launch {
            localPrefs.setTtsMuted(next)
        }
    }

    fun saveProfile(
        firstName: String,
        lastName: String,
        voice: VoiceOption,
        language: BhavnaLanguage,
        apiKey: String,
        memoryText: String,
        avatarUri: String?
    ) {
        viewModelScope.launch {
            localPrefs.setOptionalApiKey(apiKey)
            localPrefs.setSelectedLanguage(language)
            BhavnaServiceBridge.updatePreferences(language = language, voice = voice)
            repository.updateLanguage(language)
            repository.saveProfile(
                firstName = firstName,
                lastName = lastName,
                voice = voice,
                memoryText = memoryText,
                avatarUri = avatarUri
            ).onSuccess {
                _bannerMessage.value = "Profile & memory saved"
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save profile."
            }
        }
    }

    fun addMemory(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.addMemory(content, source = "user").onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to add memory."
            }
        }
    }

    fun updateMemory(memoryId: String, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.updateMemory(memoryId, content).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to update memory."
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(memoryId).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to delete memory."
            }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories().onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to clear memories."
            }
        }
    }

    fun addReminder(title: String, triggerTimeLabel: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addReminder(title, triggerTimeLabel).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to add reminder."
            }
        }
    }

    fun toggleReminderCompleted(reminderId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleReminderCompleted(reminderId, completed).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to update reminder."
            }
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            repository.deleteReminder(reminderId).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to delete reminder."
            }
        }
    }

    fun addRoutine(title: String, steps: List<String>) {
        if (title.isBlank() || steps.isEmpty()) return
        viewModelScope.launch {
            repository.addRoutine(title, steps).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to add routine."
            }
        }
    }

    fun deleteRoutine(routineId: String) {
        viewModelScope.launch {
            repository.deleteRoutine(routineId).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to delete routine."
            }
        }
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun dismissSelfTest() {
        _selfTestResults.value = null
    }

    fun runSelfTest(hasMicPermission: Boolean) {
        viewModelScope.launch {
            _isRunningSelfTest.value = true
            val checks = mutableListOf<DiagnosticCheck>()

            val user = Firebase.auth.currentUser
            checks += DiagnosticCheck(
                name = "Google Sign-In & Auth",
                passed = user != null,
                detail = user?.email ?: "Not signed in"
            )

            checks += DiagnosticCheck(
                name = "Cloud Memory Sync",
                passed = _syncError.value == null && uiState.value.syncState is SyncState.Ready,
                detail = _syncError.value ?: "Connected to Firestore"
            )

            checks += DiagnosticCheck(
                name = "Microphone Permission",
                passed = hasMicPermission,
                detail = if (hasMicPermission) "Granted" else "Not granted (tap mic to allow)"
            )

            checks += DiagnosticCheck(
                name = "Speech Recognition",
                passed = voiceEngine.isSpeechRecognitionAvailable(),
                detail = if (voiceEngine.isSpeechRecognitionAvailable()) "Available" else "Use Keyboard chat on this device"
            )

            checks += DiagnosticCheck(
                name = "Voice Output (TTS)",
                passed = voiceEngine.isTtsReady(),
                detail = if (voiceEngine.isTtsReady()) "Ready (${uiState.value.profile.resolvedVoice.label})" else "Initializing or unavailable"
            )

            val aiCheck = try {
                val ping = aiService.runSelfTestPing()
                DiagnosticCheck("Bhavna Gemini AI", true, ping)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagnosticCheck("Bhavna Gemini AI", false, e.localizedMessage ?: "AI call failed")
            }
            checks += aiCheck

            _selfTestResults.value = checks
            _isRunningSelfTest.value = false
        }
    }

    fun deleteAccount(onComplete: () -> Unit) {
        viewModelScope.launch {
            val dataResult = repository.deleteAllUserData()
            if (dataResult.isFailure) {
                _bannerMessage.value = dataResult.exceptionOrNull()?.localizedMessage
                    ?: "Failed to remove cloud data."
                return@launch
            }
            try {
                Firebase.auth.currentUser?.delete()?.await()
                onComplete()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                _bannerMessage.value = "Please sign out and sign back in to confirm account deletion."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete Firebase user", e)
                _bannerMessage.value = e.localizedMessage ?: "Could not delete account."
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
    }
}
