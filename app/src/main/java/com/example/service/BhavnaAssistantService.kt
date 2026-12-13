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
                BhavnaServiceBridge.updatePreferences(language = lang)
                refreshOverlayAndNotification()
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
                if (!speaking) {
                    voiceEngine.setProcessingBusy(false)
                    if (BhavnaServiceBridge.serviceAssistantState.value is AssistantState.Speaking) {
                        BhavnaServiceBridge.updateAssistantState(
                            if (continuousEnabled) AssistantState.Listening else AssistantState.Idle
                        )
                        refreshOverlayAndNotification()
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
                    voiceEngine.setProcessingBusy(true)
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
                    startContinuousAudioLoopIfNeeded()
                } else {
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

    private fun startContinuousAudioLoopIfNeeded() {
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
        if (voiceEngine.isListening.value) {
            return
        }

        BhavnaServiceBridge.updateAssistantState(AssistantState.Listening)
        refreshOverlayAndNotification()

        voiceEngine.startContinuousAudioCapture(
            singleShot = false,
            onSpeechStarted = {
                if (continuousEnabled && aiTurnJob?.isActive != true && !voiceEngine.isSpeaking.value) {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Listening)
                    refreshOverlayAndNotification()
                }
            },
            onSpeechCaptured = { wavBytes ->
                if (continuousEnabled) {
                    processSpokenAudio(wavBytes)
                }
            },
            onError = { message ->
                continuousEnabled = false
                voiceEngine.setProcessingBusy(false)
                BhavnaServiceBridge.updateContinuousListening(false)
                BhavnaServiceBridge.updateAssistantState(AssistantState.Error(message))
                refreshOverlayAndNotification()
            }
        )
    }

    private fun processSpokenAudio(wavBytes: ByteArray) {
        if (aiTurnJob?.isActive == true) return
        voiceEngine.setProcessingBusy(true)
        aiTurnJob = mainScope.launch {
            BhavnaServiceBridge.updateAssistantState(AssistantState.Thinking)
            refreshOverlayAndNotification()
            try {
                val activeProfile = cachedProfile.copy(
                    languageId = BhavnaServiceBridge.activeLanguage.value.id,
                    voiceId = BhavnaServiceBridge.activeVoice.value.id
                )
                val result = aiService.askBhavnaWithAudio(
                    audioWavBytes = wavBytes,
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

                if (result.isUnclearAudio) {
                    BhavnaServiceBridge.updateAssistantState(
                        if (continuousEnabled) AssistantState.Listening else AssistantState.Idle
                    )
                    refreshOverlayAndNotification()
                    return@launch
                }

                val transcript = result.userTranscript.ifBlank { "[Voice]" }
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
                    } else if (actionResult.executed && spokenReply.isBlank()) {
                        spokenReply = actionResult.statusMessage
                    }
                }

                serviceHistory.add(content("user") { text(transcript) })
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
                        userPrompt = transcript,
                        assistantReply = spokenReply,
                        savedMemories = result.memoriesToSave,
                        addedReminders = result.remindersToAdd.map { it.first },
                        deviceActionNote = actionNote
                    )
                )

                val muted = BhavnaServiceBridge.isMuted.value
                if (!muted && voiceEngine.isTtsReady() && spokenReply.isNotBlank()) {
                    BhavnaServiceBridge.updateAssistantState(AssistantState.Speaking(spokenReply))
                    refreshOverlayAndNotification()
                    voiceEngine.speak(
                        text = spokenReply,
                        voiceOption = BhavnaServiceBridge.activeVoice.value,
                        muted = false,
                        language = BhavnaServiceBridge.activeLanguage.value
                    )
                } else {
                    BhavnaServiceBridge.updateAssistantState(
                        if (continuousEnabled) AssistantState.Listening else AssistantState.Idle
                    )
                    refreshOverlayAndNotification()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Service AI audio turn failed", e)
                BhavnaServiceBridge.updateAssistantState(
                    AssistantState.Error(e.localizedMessage ?: "Bhavna could not reply.")
                )
                refreshOverlayAndNotification()
            } finally {
                if (!voiceEngine.isSpeaking.value) {
                    voiceEngine.setProcessingBusy(false)
                    val cur = BhavnaServiceBridge.serviceAssistantState.value
                    if (cur is AssistantState.Thinking || cur is AssistantState.Streaming) {
                        BhavnaServiceBridge.updateAssistantState(
                            if (continuousEnabled) AssistantState.Listening else AssistantState.Idle
                        )
                        refreshOverlayAndNotification()
                    }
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
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct startActivity blocked; falling back to PendingIntent", e)
            runCatching {
                PendingIntent.getActivity(
                    this,
                    199,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                ).send()
            }
        }
    }

    private fun stopAssistantService() {
        continuousEnabled = false
        floatingPanelRequested = false
        aiTurnJob?.cancel()
        voiceEngine.setProcessingBusy(false)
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
            continuousEnabled -> "Live hands-free listening active ($langName)"
            floatingPanelRequested -> "Floating assistant active ($langName)"
            else -> "Kamal X Bhavna ready"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Kamal X Bhavna")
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
                "Kamal X Bhavna Continuous Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active foreground status, mute, and stop controls for Kamal X Bhavna."
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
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
