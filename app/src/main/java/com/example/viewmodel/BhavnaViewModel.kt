package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.BhavnaAiService
import com.example.data.BhavnaRepository
import com.example.data.LocalPreferencesStore
import com.example.model.AssistantState
import com.example.model.BhavnaLanguage
import com.example.model.ConversationTurn
import com.example.model.DiagnosticCheck
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.service.BhavnaServiceBridge
import com.example.ui.theme.OrbColorTheme
import com.example.voice.VoiceEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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

class BhavnaViewModel(
    private val repository: BhavnaRepository,
    private val localPrefs: LocalPreferencesStore,
    private val aiService: BhavnaAiService,
    private val voiceEngine: VoiceEngine,
    private val currentUserId: String,
    private val userDisplayName: String?,
    private val userEmail: String?,
    private val userPhotoUrl: String?
) : ViewModel() {

    private val conversationHistory = mutableListOf<Content>()

    private val _assistantState = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _lastTurn = MutableStateFlow<ConversationTurn?>(null)
    val lastTurn: StateFlow<ConversationTurn?> = _lastTurn.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<DiagnosticCheck>?>(null)
    val selfTestResults: StateFlow<List<DiagnosticCheck>?> = _selfTestResults.asStateFlow()

    private val _isRunningSelfTest = MutableStateFlow(false)
    val isRunningSelfTest: StateFlow<Boolean> = _isRunningSelfTest.asStateFlow()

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
            muted = prefs.second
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
            voiceEngine.isSpeaking.collect { speakingNow ->
                if (!speakingNow && _assistantState.value is AssistantState.Speaking) {
                    _assistantState.value = AssistantState.Idle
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
            _bannerMessage.value = "Continuous speech service is actively listening."
            return
        }
        if (_assistantState.value is AssistantState.Listening) {
            voiceEngine.stopListening()
            _assistantState.value = AssistantState.Idle
            return
        }
        if (_assistantState.value is AssistantState.Speaking) {
            voiceEngine.stopSpeaking()
            _assistantState.value = AssistantState.Idle
            return
        }

        val activeLanguage = uiState.value.profile.resolvedLanguage
        _assistantState.value = AssistantState.Listening
        voiceEngine.startListening(
            language = activeLanguage,
            onResult = { spokenText ->
                sendPrompt(spokenText)
            },
            onError = { message ->
                _assistantState.value = AssistantState.Error(message)
            }
        )
    }

    fun stopListeningOrSpeaking(context: Context? = null) {
        voiceEngine.stopListening()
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
        viewModelScope.launch {
            _assistantState.value = AssistantState.Thinking
            try {
                val result = aiService.askBhavna(
                    userMessage = prompt,
                    profile = snapshot.profile,
                    memories = snapshot.memories,
                    reminders = snapshot.reminders,
                    routines = snapshot.routines,
                    history = conversationHistory.toList(),
                    onPartialUpdate = { partial ->
                        _assistantState.value = AssistantState.Streaming(partial)
                    }
                )

                conversationHistory.add(content("user") { text(prompt) })
                conversationHistory.add(content("model") { text(result.reply) })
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
                    userPrompt = prompt,
                    assistantReply = result.reply,
                    savedMemories = result.memoriesToSave,
                    addedReminders = result.remindersToAdd.map { it.first }
                )

                if (!snapshot.ttsMuted && voiceEngine.isTtsReady()) {
                    _assistantState.value = AssistantState.Speaking(result.reply)
                    voiceEngine.speak(
                        text = result.reply,
                        voiceOption = snapshot.profile.resolvedVoice,
                        muted = false,
                        language = snapshot.profile.resolvedLanguage
                    )
                } else {
                    _assistantState.value = AssistantState.Idle
                }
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
            }
        }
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

    fun setContinuousListeningEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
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
                detail = if (voiceEngine.isSpeechRecognitionAvailable()) "Available" else "Use keyboard input on this device"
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
