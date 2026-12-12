package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.BhavnaAiService
import com.example.data.BhavnaRepository
import com.example.data.LocalPreferencesStore
import com.example.device.DeviceController
import com.example.model.AssistantState
import com.example.model.BhavnaLanguage
import com.example.model.ConversationTurn
import com.example.model.DeviceActionType
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.example.voice.VoiceEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private const val TAG = "BhavnaAssistantService"
private const val CHANNEL_ID = "bhavna_assistant_foreground"
private const val NOTIFICATION_ID = 4201

class BhavnaAssistantService : Service() {

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var voiceEngine: VoiceEngine
    private lateinit var aiService: BhavnaAiService
    private lateinit var localPrefs: LocalPreferencesStore
    private lateinit var deviceController: DeviceController
    private lateinit var floatingPanelManager: FloatingPanelManager
    private var repository: BhavnaRepository? = null

    private var cachedProfile = UserProfile()
    private var cachedMemories: List<SavedMemory> = emptyList()
    private var cachedReminders: List<ReminderItem> = emptyList()
    private var cachedRoutines: List<RoutineItem> = emptyList()
    private val serviceHistory = mutableListOf<Content>()

    private var firestoreSyncJob: Job? = null
    private var restartListeningJob: Job? = null
    private var aiTurnJob: Job? = null

    private var continuousEnabled = false
    private var floatingPanelRequested = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        voiceEngine = VoiceEngine(this)
        aiService = BhavnaAiService()
        localPrefs = LocalPreferencesStore(this)
        deviceController = DeviceController(this)
        floatingPanelManager = FloatingPanelManager(
            context = this,
            onToggleMute = { handleToggleMute() },
            onStopService = { stopAssistantService() },
            onClosePanel = { handleClosePanelOnly() },
            onOpenApp = { openMainApp() },
            onPositionChanged = { x, y ->
                mainScope.launch {
                    localPrefs.setFloatingPanelPosition(x, y)
                }
            }
        )

        val dbId = getString(R.string.firestore_database_id)
        repository = runCatching {
            BhavnaRepository(db = FirebaseFirestore.getInstance(dbId))
        }.getOrNull()

        observeLocalAndCloudState()
        BhavnaServiceBridge.updateServiceRunning(true)
    }

    private fun observeLocalAndCloudState() {
        mainScope.launch {
            localPrefs.ttsMuted.collect { muted ->
                BhavnaServiceBridge.updateMuted(muted)
                if (muted) voiceEngine.stopSpeaking()
                refreshOverlayAndNotification()
            }
        }
        mainScope.launch {
            localPrefs.selectedLanguage.collect { lang ->
                val previous = BhavnaServiceBridge.activeLanguage.value
                BhavnaServiceBridge.updatePreferences(language = lang)
                if (previous != lang && continuousEnabled && aiTurnJob?.isActive != true) {
                    scheduleListeningRestart(delayMs = 250L)
                }
            }
        }
        mainScope.launch {
            voiceEngine.partialTranscript.collect { transcript ->
                BhavnaServiceBridge.updatePartialTranscript(transcript)
            }
        }
        mainScope.launch {
            voiceEngine.audioLevel.collect { level ->
                BhavnaServiceBridge.updateAudioLevel(level)
            }
        }
        mainScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                if (!speaking && BhavnaServiceBridge.serviceAssistantState.value is AssistantState.Speaking) {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Idle)
                    refreshOverlayAndNotification()
                    if (continuousEnabled && aiTurnJob?.isActive != true) {
                        scheduleListeningRestart(delayMs = 550L)
                    }
                }
            }
        }
        mainScope.launch {
            BhavnaServiceBridge.incomingCallAnnouncement.collect { caller ->
                if (cachedProfile.callAssistantEnabled &&
                    !BhavnaServiceBridge.isMuted.value &&
                    voiceEngine.isTtsReady()
                ) {
                    restartListeningJob?.cancel()
                    voiceEngine.cancelListening()
                    val msg = "Incoming call from $caller"
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Speaking(msg))
                    refreshOverlayAndNotification()
                    voiceEngine.speak(
                        text = msg,
                        voiceOption = BhavnaServiceBridge.activeVoice.value,
                        muted = false,
                        language = BhavnaServiceBridge.activeLanguage.value
                    )
                }
            }
        }
        startCloudProfileSync()
    }

    private fun startCloudProfileSync() {
        firestoreSyncJob?.cancel()
        val uid = Firebase.auth.currentUser?.uid ?: return
        val repo = repository ?: return
        firestoreSyncJob = mainScope.launch {
            launch {
                repo.observeProfile(uid)
                    .catch { Log.w(TAG, "Profile observe failed in service", it) }
                    .collect { profile ->
                        if (profile != null) {
                            cachedProfile = profile
                            BhavnaServiceBridge.updatePreferences(
                                language = profile.resolvedLanguage,
                                theme = profile.resolvedOrbTheme,
                                voice = profile.resolvedVoice,
                                callAssistant = profile.callAssistantEnabled
                            )
                            refreshOverlayAndNotification()
                        }
                    }
            }
            launch {
                repo.observeMemories(uid)
                    .catch { Log.w(TAG, "Memories observe failed in service", it) }
                    .collect { cachedMemories = it }
            }
            launch {
                repo.observeReminders(uid)
                    .catch { Log.w(TAG, "Reminders observe failed in service", it) }
                    .collect { cachedReminders = it }
            }
            launch {
                repo.observeRoutines(uid)
                    .catch { Log.w(TAG, "Routines observe failed in service", it) }
                    .collect { cachedRoutines = it }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            BhavnaServiceBridge.ACTION_STOP -> {
                stopAssistantService()
                return START_NOT_STICKY
            }
            BhavnaServiceBridge.ACTION_HIDE_PANEL -> {
                handleClosePanelOnly()
                return START_STICKY
            }
            BhavnaServiceBridge.ACTION_TOGGLE_MUTE -> {
                handleToggleMute()
                return START_STICKY
            }
            BhavnaServiceBridge.ACTION_UPDATE_CONFIG -> {
                refreshOverlayAndNotification()
                return START_STICKY
            }
            else -> {
                val hasMicPermission = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                continuousEnabled = intent?.getBooleanExtra(
                    BhavnaServiceBridge.EXTRA_CONTINUOUS,
                    continuousEnabled
                ) ?: false
                floatingPanelRequested = intent?.getBooleanExtra(
                    BhavnaServiceBridge.EXTRA_FLOATING_PANEL,
                    floatingPanelRequested
                ) ?: false

                if (!hasMicPermission && continuousEnabled) {
                    continuousEnabled = false
                    BhavnaServiceBridge.updateAssistantState(
                        AssistantState.Error("Microphone permission required for continuous listening.")
                    )
                }

                startForegroundWithType(hasMicPermission && continuousEnabled)

                if (!continuousEnabled && !floatingPanelRequested) {
                    stopAssistantService()
                    return START_NOT_STICKY
                }

                BhavnaServiceBridge.updateContinuousListening(continuousEnabled)

                if (floatingPanelRequested && BhavnaServiceBridge.canDrawOverlays(this)) {
                    mainScope.launch {
                        val savedPos = localPrefs.getFloatingPanelPositionNow()
                        val shown = floatingPanelManager.show(
                            theme = BhavnaServiceBridge.activeTheme.value,
                            assistantState = BhavnaServiceBridge.serviceAssistantState.value,
                            muted = BhavnaServiceBridge.isMuted.value,
                            continuousListening = continuousEnabled,
                            savedPosition = savedPos
                        )
                        BhavnaServiceBridge.updateFloatingPanelVisible(shown)
                    }
                } else {
                    floatingPanelManager.hide()
                    BhavnaServiceBridge.updateFloatingPanelVisible(false)
                }

                if (continuousEnabled && hasMicPermission) {
                    startCloudProfileSync()
                    scheduleListeningRestart(delayMs = 150L)
                } else {
                    restartListeningJob?.cancel()
                    voiceEngine.cancelListening()
                    if (!continuousEnabled) {
                        BhavnaServiceBridge.updateAssistantState(AssistantState.Idle)
                    }
                }
                refreshOverlayAndNotification()
                return START_STICKY
            }
        }
    }

    private fun startForegroundWithType(needsMicFgs: Boolean) {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsType = if (needsMicFgs && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun scheduleListeningRestart(delayMs: Long) {
        restartListeningJob?.cancel()
        if (!continuousEnabled) return
        restartListeningJob = mainScope.launch {
            delay(delayMs)
            beginRecognitionPass()
        }
    }

    private fun beginRecognitionPass() {
        if (!continuousEnabled) return
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) {
            continuousEnabled = false
            BhavnaServiceBridge.updateContinuousListening(false)
            BhavnaServiceBridge.updateAssistantState(
                AssistantState.Error("Microphone permission is needed for continuous listening.")
            )
            refreshOverlayAndNotification()
            return
        }
        if (aiTurnJob?.isActive == true || voiceEngine.isSpeaking.value) {
            return
        }

        val activeLang: BhavnaLanguage = BhavnaServiceBridge.activeLanguage.value
        BhavnaServiceBridge.updateAssistantState(AssistantState.Listening)
        refreshOverlayAndNotification()

        voiceEngine.startListening(
            language = activeLang,
            onResult = { spokenText ->
                processSpokenPrompt(spokenText)
            },
            onError = { message ->
                if (!continuousEnabled) {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Idle)
                    refreshOverlayAndNotification()
                } else if (message.contains("permission", ignoreCase = true)) {
                    continuousEnabled = false
                    BhavnaServiceBridge.updateContinuousListening(false)
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Error(message))
                    refreshOverlayAndNotification()
                }
            },
            onErrorCode = { code ->
                if (!continuousEnabled) return@startListening
                when (code) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        continuousEnabled = false
                        BhavnaServiceBridge.updateContinuousListening(false)
                        BhavnaServiceBridge.updateAssistantState(
                            AssistantState.Error("Microphone permission is required.")
                        )
                        refreshOverlayAndNotification()
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT -> {
                        scheduleListeningRestart(delayMs = 1100L)
                    }
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        scheduleListeningRestart(delayMs = 700L)
                    }
                    else -> {
                        scheduleListeningRestart(delayMs = 1800L)
                    }
                }
            }
        )
    }

    private fun processSpokenPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) {
            scheduleListeningRestart(delayMs = 500L)
            return
        }

        aiTurnJob?.cancel()
        aiTurnJob = mainScope.launch {
            BhavnaServiceBridge.updateAssistantState(AssistantState.Thinking)
            refreshOverlayAndNotification()
            try {
                val activeProfile = cachedProfile.copy(
                    languageId = BhavnaServiceBridge.activeLanguage.value.id,
                    voiceId = BhavnaServiceBridge.activeVoice.value.id
                )
                val result = aiService.askBhavna(
                    userMessage = clean,
                    profile = activeProfile,
                    memories = cachedMemories,
                    reminders = cachedReminders,
                    routines = cachedRoutines,
                    history = serviceHistory.toList(),
                    chatMode = false,
                    onPartialUpdate = { partial ->
                        BhavnaServiceBridge.updateAssistantState(AssistantState.Streaming(partial))
                        refreshOverlayAndNotification()
                    }
                )

                var actionNote = ""
                var spokenReply = result.reply
                if (result.deviceAction.type != DeviceActionType.NONE) {
                    val actionResult = deviceController.execute(result.deviceAction, activeProfile)
                    actionNote = actionResult.statusMessage
                    if (!actionResult.executed && actionResult.statusMessage.isNotBlank()) {
                        spokenReply = actionResult.statusMessage
                    } else if (actionResult.executed &&
                        (result.deviceAction.type == DeviceActionType.READ_SCREEN ||
                            result.deviceAction.type == DeviceActionType.READ_NOTIFICATIONS)
                    ) {
                        spokenReply = actionResult.statusMessage
                    }
                }

                serviceHistory.add(content("user") { text(clean) })
                serviceHistory.add(content("model") { text(spokenReply) })
                if (serviceHistory.size > 20) {
                    repeat(2) { serviceHistory.removeAt(0) }
                }

                if (Firebase.auth.currentUser != null) {
                    repository?.let { repo ->
                        result.memoriesToSave.forEach { repo.addMemory(it, source = "assistant") }
                        result.remindersToAdd.forEach { (title, label) -> repo.addReminder(title, label) }
                        result.routineToAdd?.let { (title, steps) -> repo.addRoutine(title, steps) }
                    }
                }

                BhavnaServiceBridge.updateLastTurn(
                    ConversationTurn(
                        userPrompt = clean,
                        assistantReply = spokenReply,
                        savedMemories = result.memoriesToSave,
                        addedReminders = result.remindersToAdd.map { it.first },
                        deviceActionNote = actionNote
                    )
                )

                val muted = BhavnaServiceBridge.isMuted.value
                if (!muted && voiceEngine.isTtsReady()) {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Speaking(spokenReply))
                    refreshOverlayAndNotification()
                    voiceEngine.speak(
                        text = spokenReply,
                        voiceOption = BhavnaServiceBridge.activeVoice.value,
                        muted = false,
                        language = BhavnaServiceBridge.activeLanguage.value
                    )
                } else {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Idle)
                    refreshOverlayAndNotification()
                    if (continuousEnabled) {
                        scheduleListeningRestart(delayMs = 700L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Service AI turn failed", e)
                BhavnaServiceBridge.updateAssistantState(
                    AssistantState.Error(e.localizedMessage ?: "Bhavna could not reply.")
                )
                refreshOverlayAndNotification()
                if (continuousEnabled) {
                    scheduleListeningRestart(delayMs = 2500L)
                }
            }
        }
    }

    private fun handleToggleMute() {
        val next = !BhavnaServiceBridge.isMuted.value
        BhavnaServiceBridge.updateMuted(next)
        if (next) {
            voiceEngine.stopSpeaking()
        }
        mainScope.launch {
            localPrefs.setTtsMuted(next)
        }
        refreshOverlayAndNotification()
    }

    private fun handleClosePanelOnly() {
        floatingPanelRequested = false
        floatingPanelManager.hide()
        BhavnaServiceBridge.updateFloatingPanelVisible(false)
        mainScope.launch {
            localPrefs.setFloatingPanelEnabled(false)
            Firebase.auth.currentUser?.uid?.let {
                repository?.updateFeatureToggle("floatingPanelEnabled", false)
            }
            if (!continuousEnabled) {
                stopAssistantService()
            } else {
                refreshOverlayAndNotification()
            }
        }
    }

    private fun openMainApp() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(launchIntent)
    }

    private fun stopAssistantService() {
        continuousEnabled = false
        floatingPanelRequested = false
        restartListeningJob?.cancel()
        aiTurnJob?.cancel()
        voiceEngine.cancelListening()
        voiceEngine.stopSpeaking()
        floatingPanelManager.hide()

        mainScope.launch {
            localPrefs.setContinuousListeningEnabled(false)
            localPrefs.setFloatingPanelEnabled(false)
            Firebase.auth.currentUser?.uid?.let {
                repository?.updateFeatureToggle("continuousListeningEnabled", false)
                repository?.updateFeatureToggle("floatingPanelEnabled", false)
            }
            BhavnaServiceBridge.updateServiceRunning(false)
            ServiceCompat.stopForeground(this@BhavnaAssistantService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun refreshOverlayAndNotification() {
        floatingPanelManager.update(
            theme = BhavnaServiceBridge.activeTheme.value,
            assistantState = BhavnaServiceBridge.serviceAssistantState.value,
            muted = BhavnaServiceBridge.isMuted.value,
            continuousListening = continuousEnabled
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, BhavnaAssistantService::class.java).apply {
                action = BhavnaServiceBridge.ACTION_TOGGLE_MUTE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, BhavnaAssistantService::class.java).apply {
                action = BhavnaServiceBridge.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muted = BhavnaServiceBridge.isMuted.value
        val langName = BhavnaServiceBridge.activeLanguage.value.displayName
        val statusText = when {
            continuousEnabled && muted -> "Continuous listening ($langName) • Muted"
            continuousEnabled -> "Continuous speech listening active ($langName)"
            floatingPanelRequested -> "Floating assistant active ($langName)"
            else -> "Bhavna assistant ready"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Bhavna Assistant")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, if (muted) "Unmute" else "Mute", muteIntent)
            .addAction(0, "Stop", stopIntent)
            .addAction(0, "Open App", openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bhavna Continuous Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active foreground status, mute, and stop controls for Bhavna."
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        restartListeningJob?.cancel()
        aiTurnJob?.cancel()
        firestoreSyncJob?.cancel()
        floatingPanelManager.hide()
        voiceEngine.release()
        BhavnaServiceBridge.updateServiceRunning(false)
        mainScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
