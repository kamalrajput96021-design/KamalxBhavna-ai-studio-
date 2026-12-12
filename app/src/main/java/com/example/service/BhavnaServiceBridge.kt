package com.example.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.AssistantState
import com.example.model.BhavnaLanguage
import com.example.model.ConversationTurn
import com.example.model.VoiceOption
import com.example.ui.theme.OrbColorTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object BhavnaServiceBridge {

    const val ACTION_START = "com.example.action.START_BHAVNA_SERVICE"
    const val ACTION_STOP = "com.example.action.STOP_BHAVNA_SERVICE"
    const val ACTION_HIDE_PANEL = "com.example.action.HIDE_FLOATING_PANEL"
    const val ACTION_TOGGLE_MUTE = "com.example.action.TOGGLE_MUTE"
    const val ACTION_UPDATE_CONFIG = "com.example.action.UPDATE_CONFIG"
    const val EXTRA_CONTINUOUS = "extra_continuous"
    const val EXTRA_FLOATING_PANEL = "extra_floating_panel"

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isContinuousListening = MutableStateFlow(false)
    val isContinuousListening: StateFlow<Boolean> = _isContinuousListening.asStateFlow()

    private val _isFloatingPanelVisible = MutableStateFlow(false)
    val isFloatingPanelVisible: StateFlow<Boolean> = _isFloatingPanelVisible.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _callAssistantEnabled = MutableStateFlow(false)
    val callAssistantEnabled: StateFlow<Boolean> = _callAssistantEnabled.asStateFlow()

    private val _incomingCallAnnouncement = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val incomingCallAnnouncement: SharedFlow<String> = _incomingCallAnnouncement.asSharedFlow()

    private val _serviceAssistantState = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val serviceAssistantState: StateFlow<AssistantState> = _serviceAssistantState.asStateFlow()

    private val _servicePartialTranscript = MutableStateFlow("")
    val servicePartialTranscript: StateFlow<String> = _servicePartialTranscript.asStateFlow()

    private val _serviceAudioLevel = MutableStateFlow(0f)
    val serviceAudioLevel: StateFlow<Float> = _serviceAudioLevel.asStateFlow()

    private val _serviceLastTurn = MutableStateFlow<ConversationTurn?>(null)
    val serviceLastTurn: StateFlow<ConversationTurn?> = _serviceLastTurn.asStateFlow()

    private val _activeLanguage = MutableStateFlow(BhavnaLanguage.AUTO)
    val activeLanguage: StateFlow<BhavnaLanguage> = _activeLanguage.asStateFlow()

    private val _activeTheme = MutableStateFlow(OrbColorTheme.EMERALD_PULSE)
    val activeTheme: StateFlow<OrbColorTheme> = _activeTheme.asStateFlow()

    private val _activeVoice = MutableStateFlow(VoiceOption.PUCK)
    val activeVoice: StateFlow<VoiceOption> = _activeVoice.asStateFlow()

    fun updateServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            _isContinuousListening.value = false
            _isFloatingPanelVisible.value = false
            _serviceAssistantState.value = AssistantState.Idle
            _serviceAudioLevel.value = 0f
            _servicePartialTranscript.value = ""
        }
    }

    fun updateContinuousListening(active: Boolean) {
        _isContinuousListening.value = active
    }

    fun updateFloatingPanelVisible(visible: Boolean) {
        _isFloatingPanelVisible.value = visible
    }

    fun updateMuted(muted: Boolean) {
        _isMuted.value = muted
    }

    fun updateCallAssistantEnabled(enabled: Boolean) {
        _callAssistantEnabled.value = enabled
    }

    fun emitIncomingCallAnnouncement(caller: String) {
        if (caller.isNotBlank()) {
            _incomingCallAnnouncement.tryEmit(caller.trim())
        }
    }

    fun updateAssistantState(state: AssistantState) {
        _serviceAssistantState.value = state
    }

    fun updatePartialTranscript(text: String) {
        _servicePartialTranscript.value = text
    }

    fun updateAudioLevel(level: Float) {
        _serviceAudioLevel.value = level
    }

    fun updateLastTurn(turn: ConversationTurn?) {
        _serviceLastTurn.value = turn
    }

    fun updatePreferences(
        language: BhavnaLanguage? = null,
        theme: OrbColorTheme? = null,
        voice: VoiceOption? = null,
        muted: Boolean? = null,
        callAssistant: Boolean? = null
    ) {
        if (language != null) _activeLanguage.value = language
        if (theme != null) _activeTheme.value = theme
        if (voice != null) _activeVoice.value = voice
        if (muted != null) _isMuted.value = muted
        if (callAssistant != null) _callAssistantEnabled.value = callAssistant
    }

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun startOrUpdateService(
        context: Context,
        continuousListening: Boolean,
        floatingPanel: Boolean
    ) {
        if (!continuousListening && !floatingPanel) {
            stopService(context)
            return
        }
        if (continuousListening && !hasMicPermission(context)) {
            _isContinuousListening.value = false
            _serviceAssistantState.value = AssistantState.Error(
                "Microphone permission is required for continuous listening."
            )
            if (!floatingPanel) {
                _isFloatingPanelVisible.value = false
                return
            }
        }
        val intent = Intent(context, BhavnaAssistantService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_CONTINUOUS, continuousListening && hasMicPermission(context))
            putExtra(EXTRA_FLOATING_PANEL, floatingPanel)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun notifyConfigChanged(context: Context) {
        if (!_isServiceRunning.value) return
        val intent = Intent(context, BhavnaAssistantService::class.java).apply {
            action = ACTION_UPDATE_CONFIG
        }
        context.startService(intent)
    }

    fun toggleMute(context: Context) {
        val next = !_isMuted.value
        _isMuted.value = next
        if (_isServiceRunning.value) {
            val intent = Intent(context, BhavnaAssistantService::class.java).apply {
                action = ACTION_TOGGLE_MUTE
            }
            context.startService(intent)
        }
    }

    fun stopService(context: Context) {
        if (_isServiceRunning.value) {
            val intent = Intent(context, BhavnaAssistantService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        } else {
            updateServiceRunning(false)
        }
    }
}
