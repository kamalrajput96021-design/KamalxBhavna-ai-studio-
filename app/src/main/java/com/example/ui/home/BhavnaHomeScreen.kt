package com.example.ui.home

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.firebase.getAppCheckDebugToken
import com.example.model.AssistantState
import com.example.service.BhavnaAccessibilityService
import com.example.service.BhavnaNotificationListenerService
import com.example.service.BhavnaServiceBridge
import com.example.ui.auth.signOutUser
import com.example.ui.chat.BhavnaChatScreen
import com.example.ui.components.BhavnaOrb
import com.example.ui.components.BhavnaOverflowMenu
import com.example.ui.components.BhavnaWaveformPromptRow
import com.example.ui.components.PermissionConsentDialog
import com.example.ui.components.PermissionRequestTarget
import com.example.ui.components.PermissionSnapshot
import com.example.ui.components.ProfileMemorySheet
import com.example.ui.theme.DangerRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.BhavnaViewModel
import com.example.viewmodel.SyncState
import kotlinx.coroutines.launch

private enum class PendingPermissionAction {
    NONE,
    START_ORB_VOICE,
    START_CHAT_VOICE,
    ENABLE_CONTINUOUS_SERVICE,
    ENABLE_FLOATING_PANEL,
    ENABLE_ACCESSIBILITY_FEATURE,
    ENABLE_NOTIFICATION_FEATURE
}

private fun readPermissionSnapshot(context: Context): PermissionSnapshot {
    val micGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    val overlayGranted = BhavnaServiceBridge.canDrawOverlays(context)
    val accessibilityGranted = BhavnaAccessibilityService.isAccessibilityEnabled(context)
    val notificationAccessGranted = BhavnaNotificationListenerService.isNotificationAccessEnabled(context)
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryIgnored = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
        (powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
    return PermissionSnapshot(
        micGranted = micGranted,
        notificationsGranted = notificationsGranted,
        overlayGranted = overlayGranted,
        accessibilityGranted = accessibilityGranted,
        notificationAccessGranted = notificationAccessGranted,
        batteryOptimizationIgnored = batteryIgnored
    )
}

@SuppressLint("BatteryLife")
@Composable
fun BhavnaHomeScreen(
    viewModel: BhavnaViewModel,
    userEmail: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val continuousOrbActive by viewModel.continuousOrbActive.collectAsStateWithLifecycle()
    val lastTurn by viewModel.lastTurn.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val pendingVmPermission by viewModel.pendingPermissionPrompt.collectAsStateWithLifecycle()
    val selfTestResults by viewModel.selfTestResults.collectAsStateWithLifecycle()
    val isRunningSelfTest by viewModel.isRunningSelfTest.collectAsStateWithLifecycle()

    val isChatOpen by viewModel.isChatOpen.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatDraftText by viewModel.chatDraftText.collectAsStateWithLifecycle()
    val pendingChatImageUri by viewModel.pendingChatImageUri.collectAsStateWithLifecycle()
    val autoFocusChatKeyboard by viewModel.autoFocusChatKeyboard.collectAsStateWithLifecycle()
    val isAttachingImage by viewModel.isAttachingImage.collectAsStateWithLifecycle()
    val isGeneratingChatReply by viewModel.isGeneratingChatReply.collectAsStateWithLifecycle()
    val streamingChatReply by viewModel.streamingChatReply.collectAsStateWithLifecycle()
    val isChatMicListening by viewModel.isChatMicListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()

    val continuousListeningActive by viewModel.continuousListeningActive.collectAsStateWithLifecycle()
    val floatingPanelVisible by viewModel.floatingPanelVisible.collectAsStateWithLifecycle()
    val serviceAssistantState by viewModel.serviceAssistantState.collectAsStateWithLifecycle()
    val servicePartialTranscript by viewModel.servicePartialTranscript.collectAsStateWithLifecycle()
    val serviceAudioLevel by viewModel.serviceAudioLevel.collectAsStateWithLifecycle()
    val serviceLastTurn by viewModel.serviceLastTurn.collectAsStateWithLifecycle()

    val useServiceState = continuousListeningActive && assistantState is AssistantState.Idle
    val effectiveAssistantState = if (useServiceState) serviceAssistantState else assistantState
    val effectivePartialTranscript = if (useServiceState) servicePartialTranscript else partialTranscript
    val effectiveAudioLevel = if (useServiceState) serviceAudioLevel else audioLevel
    val effectiveLastTurn = lastTurn ?: serviceLastTurn

    val activeTheme = uiState.profile.resolvedOrbTheme
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }

    var permissionSnapshot by remember { mutableStateOf(readPermissionSnapshot(context)) }
    var consentTarget by remember { mutableStateOf<PermissionRequestTarget?>(null) }
    var pendingAction by remember { mutableStateOf(PendingPermissionAction.NONE) }
    var pendingFeatureField by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pendingVmPermission) {
        if (pendingVmPermission != null) {
            permissionSnapshot = readPermissionSnapshot(context)
            consentTarget = pendingVmPermission
            viewModel.dismissPermissionPrompt()
        }
    }

    fun completePendingActionIfReady(updated: PermissionSnapshot) {
        when (pendingAction) {
            PendingPermissionAction.START_ORB_VOICE -> {
                if (updated.micGranted) {
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    viewModel.startVoiceCapture()
                }
            }
            PendingPermissionAction.START_CHAT_VOICE -> {
                if (updated.micGranted) {
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    viewModel.startChatVoiceInput(context)
                }
            }
            PendingPermissionAction.ENABLE_CONTINUOUS_SERVICE -> {
                if (updated.allRequiredForServiceGranted) {
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    viewModel.setContinuousListeningEnabled(context, true)
                }
            }
            PendingPermissionAction.ENABLE_FLOATING_PANEL -> {
                if (updated.overlayGranted) {
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    viewModel.setFloatingPanelEnabled(context, true)
                }
            }
            PendingPermissionAction.ENABLE_ACCESSIBILITY_FEATURE -> {
                if (updated.accessibilityGranted) {
                    val field = pendingFeatureField
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    pendingFeatureField = null
                    if (field != null) {
                        viewModel.toggleFeature(field, true)
                    }
                }
            }
            PendingPermissionAction.ENABLE_NOTIFICATION_FEATURE -> {
                if (updated.notificationAccessGranted) {
                    val field = pendingFeatureField
                    consentTarget = null
                    pendingAction = PendingPermissionAction.NONE
                    pendingFeatureField = null
                    if (field != null) {
                        viewModel.toggleFeature(field, true)
                    }
                }
            }
            PendingPermissionAction.NONE -> Unit
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val refreshed = readPermissionSnapshot(context)
                permissionSnapshot = refreshed
                if (refreshed.accessibilityGranted && !uiState.profile.screenControlEnabled) {
                    viewModel.toggleFeature("screenControlEnabled", true)
                    viewModel.toggleFeature("screenReadingEnabled", true)
                }
                if (refreshed.notificationAccessGranted && !uiState.profile.notificationAccessEnabled) {
                    viewModel.toggleFeature("notificationAccessEnabled", true)
                }
                completePendingActionIfReady(refreshed)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val updated = readPermissionSnapshot(context)
        permissionSnapshot = updated
        if (granted) {
            completePendingActionIfReady(updated)
        } else {
            if (pendingAction == PendingPermissionAction.START_ORB_VOICE) {
                consentTarget = null
                pendingAction = PendingPermissionAction.NONE
                viewModel.openChat(autoFocusKeyboard = true)
            } else {
                pendingAction = PendingPermissionAction.NONE
            }
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission was not granted. You can type in chat or allow later.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val updated = readPermissionSnapshot(context)
        permissionSnapshot = updated
        if (granted) {
            completePendingActionIfReady(updated)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Notification permission is needed to control the foreground service.")
            }
        }
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val updated = readPermissionSnapshot(context)
        permissionSnapshot = updated
        completePendingActionIfReady(updated)
    }

    fun requestSingleVoiceOrConsent() {
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.micGranted) {
            viewModel.startVoiceCapture()
        } else {
            pendingAction = PendingPermissionAction.START_ORB_VOICE
            consentTarget = PermissionRequestTarget.MICROPHONE
        }
    }

    fun requestChatVoiceOrConsent() {
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.micGranted) {
            viewModel.startChatVoiceInput(context)
        } else {
            pendingAction = PendingPermissionAction.START_CHAT_VOICE
            consentTarget = PermissionRequestTarget.MICROPHONE
        }
    }

    fun handleContinuousServiceToggle(enabled: Boolean) {
        if (!enabled) {
            viewModel.setContinuousListeningEnabled(context, false)
            return
        }
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.allRequiredForServiceGranted) {
            viewModel.setContinuousListeningEnabled(context, true)
        } else {
            pendingAction = PendingPermissionAction.ENABLE_CONTINUOUS_SERVICE
            consentTarget = if (!snapshot.micGranted) {
                PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS
            } else {
                PermissionRequestTarget.NOTIFICATIONS
            }
        }
    }

    fun handleFloatingPanelToggle(enabled: Boolean) {
        if (!enabled) {
            viewModel.setFloatingPanelEnabled(context, false)
            return
        }
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.overlayGranted) {
            viewModel.setFloatingPanelEnabled(context, true)
        } else {
            pendingAction = PendingPermissionAction.ENABLE_FLOATING_PANEL
            consentTarget = PermissionRequestTarget.FLOATING_OVERLAY
        }
    }

    fun handleAccessibilityFeatureToggle(fieldName: String, enabled: Boolean) {
        if (!enabled) {
            viewModel.toggleFeature(fieldName, false)
            return
        }
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.accessibilityGranted) {
            viewModel.toggleFeature(fieldName, true)
        } else {
            pendingFeatureField = fieldName
            pendingAction = PendingPermissionAction.ENABLE_ACCESSIBILITY_FEATURE
            consentTarget = PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL
        }
    }

    fun handleNotificationFeatureToggle(fieldName: String, enabled: Boolean) {
        if (!enabled) {
            viewModel.toggleFeature(fieldName, false)
            return
        }
        val snapshot = readPermissionSnapshot(context)
        permissionSnapshot = snapshot
        if (snapshot.notificationAccessGranted) {
            viewModel.toggleFeature(fieldName, true)
        } else {
            pendingFeatureField = fieldName
            pendingAction = PendingPermissionAction.ENABLE_NOTIFICATION_FEATURE
            consentTarget = PermissionRequestTarget.NOTIFICATION_ACCESS
        }
    }

    val bgTop by animateColorAsState(activeTheme.ambientBgTop, tween(550), label = "bg_top")
    val bgMid by animateColorAsState(activeTheme.ambientBgMid, tween(550), label = "bg_mid")
    val bgBottom by animateColorAsState(activeTheme.ambientBgBottom, tween(550), label = "bg_bottom")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(bgMid, bgTop, bgBottom)
                    )
                )
                .padding(innerPadding)
        ) {
            if (isChatOpen) {
                BhavnaChatScreen(
                    activeTheme = activeTheme,
                    selectedLanguage = uiState.profile.resolvedLanguage,
                    sessions = chatSessions,
                    activeChatId = activeChatId,
                    messages = chatMessages,
                    draftText = chatDraftText,
                    pendingImageUri = pendingChatImageUri,
                    isAttachingImage = isAttachingImage,
                    isGeneratingReply = isGeneratingChatReply,
                    streamingReply = streamingChatReply,
                    isChatMicListening = isChatMicListening,
                    isSpeaking = isSpeaking,
                    partialTranscript = partialTranscript,
                    autoFocusKeyboard = autoFocusChatKeyboard,
                    onAutoFocusConsumed = { viewModel.consumeAutoFocusKeyboard() },
                    onDraftTextChange = { viewModel.updateChatDraft(it) },
                    onCloseChat = { viewModel.closeChat() },
                    onNewChat = { viewModel.startNewChat() },
                    onSelectChat = { viewModel.selectChatSession(it) },
                    onDeleteChat = { viewModel.deleteChatSession(context, it) },
                    onGalleryPicked = { viewModel.handleGalleryImagePicked(context, it) },
                    onPrepareCameraUri = { viewModel.prepareCameraCapture(context) },
                    onCameraCaptureResult = { viewModel.handleCameraCaptureResult(context, it) },
                    onClearPendingImage = { viewModel.clearPendingChatImage(context) },
                    onSendMessage = { viewModel.sendChatMessage(context, it) },
                    onRegenerateLast = { viewModel.regenerateLastChatReply(context) },
                    onSpeakText = { viewModel.speakMessageText(it) },
                    onToggleChatMic = { requestChatVoiceOrConsent() },
                    onCopiedNotice = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    val orbDimension = if (maxHeight < 640.dp) 186.dp else 228.dp

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Top Bar: Avatar | "Bhavna" Pill | 3-Dot Overflow
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(GlassCardFill)
                                        .border(1.2.dp, GlassBorder, CircleShape)
                                        .clickable { showProfileSheet = true }
                                        .testTag("profile_avatar_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val avatar = uiState.profile.avatarUri
                                    if (!avatar.isNullOrBlank()) {
                                        AsyncImage(
                                            model = avatar,
                                            contentDescription = "Open Profile and Memory",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = "Open Profile and Memory",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = GlassCardFill,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .border(1.dp, GlassBorder, CircleShape)
                                        .clickable { showProfileSheet = true }
                                        .testTag("bhavna_title_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Kamal X Bhavna",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary
                                        )
                                        if (uiState.profile.heyBhavnaEnabled ||
                                            continuousListeningActive ||
                                            continuousOrbActive
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(activeTheme.primaryGlow)
                                            )
                                        }
                                    }
                                }

                                Box(contentAlignment = Alignment.TopEnd) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(GlassCardFill)
                                            .border(1.2.dp, GlassBorder, CircleShape)
                                            .clickable {
                                                permissionSnapshot = readPermissionSnapshot(context)
                                                showOverflowMenu = !showOverflowMenu
                                            }
                                            .testTag("menu_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Assistant settings menu",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .offset(x = (-3).dp, y = 3.dp)
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(activeTheme.accent)
                                            .border(1.5.dp, bgTop, CircleShape)
                                    )
                                }
                            }

                            // Compact Language + Quick Chat + Active Background Service Strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x66121B17),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .border(1.dp, GlassBorder, CircleShape)
                                        .clip(CircleShape)
                                        .clickable {
                                            permissionSnapshot = readPermissionSnapshot(context)
                                            showOverflowMenu = true
                                        }
                                        .testTag("active_language_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Language,
                                            contentDescription = "Selected language",
                                            tint = activeTheme.primaryGlow,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = uiState.profile.resolvedLanguage.nativeLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x66121B17),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .border(1.dp, GlassBorder, CircleShape)
                                        .clip(CircleShape)
                                        .clickable {
                                            viewModel.openChat(autoFocusKeyboard = false)
                                        }
                                        .testTag("open_chat_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ChatBubbleOutline,
                                            contentDescription = "Open full chat",
                                            tint = activeTheme.primaryGlow,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Chat",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                    }
                                }

                                val anyLiveOrOverlayActive = continuousListeningActive ||
                                    continuousOrbActive ||
                                    effectiveAssistantState is AssistantState.Listening ||
                                    effectiveAssistantState is AssistantState.Speaking ||
                                    floatingPanelVisible
                                Spacer(modifier = Modifier.width(8.dp))
                                if (anyLiveOrOverlayActive) {
                                    Surface(
                                        shape = CircleShape,
                                        color = DangerRed.copy(alpha = 0.16f),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .border(1.dp, DangerRed.copy(alpha = 0.55f), CircleShape)
                                            .clip(CircleShape)
                                            .clickable { viewModel.stopListeningOrSpeaking(context) }
                                            .testTag("stop_foreground_service_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "Stop",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Color(0xFFFFD4D4)
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "Stop Bhavna voice and floating panel",
                                                tint = Color(0xFFFFD4D4),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = CircleShape,
                                        color = activeTheme.accent.copy(alpha = 0.16f),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.5f), CircleShape)
                                            .clip(CircleShape)
                                            .clickable { requestSingleVoiceOrConsent() }
                                            .testTag("start_live_voice_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mic,
                                                contentDescription = "Start live voice",
                                                tint = activeTheme.primaryGlow,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "Open Live",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = activeTheme.primaryGlow
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Centerpiece Orb + Live Transcript / Reply / Pinned App Check Button
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            BhavnaOrb(
                                theme = activeTheme,
                                assistantState = effectiveAssistantState,
                                audioLevel = effectiveAudioLevel,
                                orbSize = orbDimension,
                                onClick = {
                                    if (continuousListeningActive) {
                                        viewModel.stopForegroundAssistant(context)
                                    } else {
                                        requestSingleVoiceOrConsent()
                                    }
                                }
                            )

                            val captionContent: String? = when (val st = effectiveAssistantState) {
                                is AssistantState.Listening -> effectivePartialTranscript.takeIf { it.isNotBlank() }
                                is AssistantState.Thinking -> "Thinking..."
                                is AssistantState.Streaming -> st.partialText
                                is AssistantState.Speaking -> st.text
                                is AssistantState.Error -> st.message
                                AssistantState.Idle -> effectiveLastTurn?.assistantReply
                            }

                            val syncErrorMsg = (uiState.syncState as? SyncState.Error)?.message

                            AnimatedVisibility(
                                visible = !captionContent.isNullOrBlank() || !syncErrorMsg.isNullOrBlank(),
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                val isError = effectiveAssistantState is AssistantState.Error || !syncErrorMsg.isNullOrBlank()
                                val displayMessage = syncErrorMsg ?: captionContent.orEmpty()
                                val appCheckDebugToken = remember(isError, displayMessage) {
                                    if (isError && displayMessage.contains("App Check", ignoreCase = true)) {
                                        getAppCheckDebugToken(context)
                                    } else {
                                        null
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (isError) DangerRed.copy(alpha = 0.14f)
                                    else Color(0x88121B17),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .heightIn(max = if (appCheckDebugToken != null) 260.dp else 160.dp)
                                        .border(
                                            1.dp,
                                            if (isError) DangerRed.copy(alpha = 0.45f) else GlassBorder,
                                            RoundedCornerShape(18.dp)
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                                .fillMaxWidth(),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .verticalScroll(rememberScrollState()),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                effectiveLastTurn?.let { turn ->
                                                    if (effectiveAssistantState is AssistantState.Idle && !isError) {
                                                        Text(
                                                            text = "You: ${turn.userPrompt}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = TextMuted
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = displayMessage,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (isError) DangerRed else TextPrimary
                                                )
                                                if (appCheckDebugToken != null) {
                                                    Text(
                                                        text = "Register in Firebase Console -> App Check -> ${context.packageName}:\n$appCheckDebugToken",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = TextSecondary
                                                    )
                                                }
                                                if (effectiveAssistantState is AssistantState.Idle &&
                                                    !isError &&
                                                    effectiveLastTurn != null
                                                ) {
                                                    val extras = buildList {
                                                        if (effectiveLastTurn.deviceActionNote.isNotBlank()) {
                                                            add(effectiveLastTurn.deviceActionNote)
                                                        }
                                                        if (effectiveLastTurn.savedMemories.isNotEmpty()) {
                                                            add("Saved ${effectiveLastTurn.savedMemories.size} memory")
                                                        }
                                                        if (effectiveLastTurn.addedReminders.isNotEmpty()) {
                                                            add("Added ${effectiveLastTurn.addedReminders.size} reminder")
                                                        }
                                                    }
                                                    if (extras.isNotEmpty()) {
                                                        Text(
                                                            text = extras.joinToString(" • "),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = activeTheme.primaryGlow
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                            IconButton(
                                                onClick = { viewModel.clearLastTurn() },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Clear caption",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        if (appCheckDebugToken != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(
                                                        ClipData.newPlainText("App Check Debug Token", appCheckDebugToken)
                                                    )
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("App Check debug token copied")
                                                    }
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("copy_appcheck_debug_token_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Copy debug token")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom Voice Control Dock
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val statusLabel = when {
                                continuousListeningActive && effectiveAssistantState is AssistantState.Idle ->
                                    "Continuous background listening (${uiState.profile.resolvedLanguage.nativeLabel})"
                                effectiveAssistantState is AssistantState.Listening ->
                                    if (continuousOrbActive || continuousListeningActive) {
                                        "Listening • speak anytime..."
                                    } else {
                                        "Listening..."
                                    }
                                effectiveAssistantState is AssistantState.Thinking ->
                                    "Bhavna is thinking..."
                                effectiveAssistantState is AssistantState.Streaming ->
                                    "Replying..."
                                effectiveAssistantState is AssistantState.Speaking ->
                                    "Speaking (tap orb to interrupt)"
                                continuousOrbActive ->
                                    "Ready for follow-up..."
                                effectiveAssistantState is AssistantState.Error ->
                                    "Tap the mic to retry"
                                else -> "Tap the mic to talk or keyboard to chat"
                            }

                            BhavnaWaveformPromptRow(
                                theme = activeTheme,
                                statusText = statusLabel,
                                assistantState = effectiveAssistantState,
                                audioLevel = effectiveAudioLevel,
                                modifier = Modifier.testTag("mic_status_label")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        viewModel.openChat(autoFocusKeyboard = true)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(GlassCardFill)
                                        .border(1.dp, GlassBorder, CircleShape)
                                        .testTag("keyboard_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Keyboard,
                                        contentDescription = "Open full Gemini-style chat",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                val micActive = continuousOrbActive ||
                                    effectiveAssistantState is AssistantState.Listening ||
                                    effectiveAssistantState is AssistantState.Speaking ||
                                    continuousListeningActive
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (micActive) activeTheme.accent
                                            else Color(0xFF1D2622)
                                        )
                                        .border(
                                            width = if (micActive) 2.dp else 1.2.dp,
                                            color = if (micActive) activeTheme.primaryGlow else GlassBorder,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            if (micActive) {
                                                viewModel.stopListeningOrSpeaking(context)
                                            } else {
                                                requestSingleVoiceOrConsent()
                                            }
                                        }
                                        .testTag("mic_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val micIcon = if (micActive) Icons.Rounded.Stop else Icons.Rounded.Mic
                                    Icon(
                                        imageVector = micIcon,
                                        contentDescription = if (micActive) "Stop voice conversation" else "Start continuous voice conversation",
                                        tint = if (micActive) Color(0xFF04140E) else activeTheme.primaryGlow,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.toggleTtsMuted(context) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(GlassCardFill)
                                        .border(1.dp, GlassBorder, CircleShape)
                                        .testTag("tts_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.ttsMuted) Icons.AutoMirrored.Rounded.VolumeOff
                                        else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (uiState.ttsMuted) "Unmute Bhavna voice" else "Mute Bhavna voice",
                                        tint = if (uiState.ttsMuted) TextMuted else activeTheme.primaryGlow,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showOverflowMenu) {
                BhavnaOverflowMenu(
                    profile = uiState.profile,
                    activeTheme = activeTheme,
                    continuousListeningActive = continuousListeningActive,
                    floatingPanelVisible = floatingPanelVisible,
                    accessibilityGranted = permissionSnapshot.accessibilityGranted,
                    notificationAccessGranted = permissionSnapshot.notificationAccessGranted,
                    batteryUnrestricted = permissionSnapshot.batteryOptimizationIgnored,
                    onSelectOrbColor = { themeOption ->
                        viewModel.selectOrbColor(themeOption)
                    },
                    onSelectLanguage = { languageOption ->
                        viewModel.selectLanguage(languageOption, context)
                    },
                    onSelectVoice = { voiceOption ->
                        viewModel.selectVoice(voiceOption, context)
                    },
                    onToggleContinuousService = { enabled ->
                        handleContinuousServiceToggle(enabled)
                    },
                    onToggleFloatingPanel = { enabled ->
                        handleFloatingPanelToggle(enabled)
                    },
                    onOpenPermissions = {
                        permissionSnapshot = readPermissionSnapshot(context)
                        pendingAction = PendingPermissionAction.NONE
                        consentTarget = PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS
                    },
                    onOpenBatterySettings = {
                        permissionSnapshot = readPermissionSnapshot(context)
                        pendingAction = PendingPermissionAction.NONE
                        consentTarget = PermissionRequestTarget.BATTERY_OPTIMIZATION
                    },
                    onToggleAccessibilityFeature = { fieldName, enabled ->
                        handleAccessibilityFeatureToggle(fieldName, enabled)
                    },
                    onToggleNotificationFeature = { fieldName, enabled ->
                        handleNotificationFeatureToggle(fieldName, enabled)
                    },
                    onToggleFeature = { fieldName, enabled ->
                        viewModel.toggleFeature(fieldName, enabled)
                    },
                    onDismiss = { showOverflowMenu = false }
                )
            }

            if (showProfileSheet) {
                ProfileMemorySheet(
                    profile = uiState.profile,
                    memories = uiState.memories,
                    reminders = uiState.reminders,
                    routines = uiState.routines,
                    optionalApiKey = uiState.optionalApiKey,
                    userEmail = userEmail,
                    activeTheme = activeTheme,
                    selfTestResults = selfTestResults,
                    isRunningSelfTest = isRunningSelfTest,
                    onDismiss = { showProfileSheet = false },
                    onSaveProfile = { first, last, voice, language, key, mem, avatar ->
                        viewModel.saveProfile(first, last, voice, language, key, mem, avatar)
                    },
                    onSelectVoiceImmediate = { voiceOption ->
                        viewModel.selectVoice(voiceOption, context)
                    },
                    onAddMemory = { viewModel.addMemory(it) },
                    onUpdateMemory = { id, content -> viewModel.updateMemory(id, content) },
                    onDeleteMemory = { viewModel.deleteMemory(it) },
                    onClearAllMemories = { viewModel.clearAllMemories() },
                    onAddReminder = { title, timeLabel -> viewModel.addReminder(title, timeLabel) },
                    onToggleReminder = { id, done -> viewModel.toggleReminderCompleted(id, done) },
                    onDeleteReminder = { viewModel.deleteReminder(it) },
                    onAddRoutine = { title, steps -> viewModel.addRoutine(title, steps) },
                    onDeleteRoutine = { viewModel.deleteRoutine(it) },
                    onRunRoutine = { viewModel.runRoutine(it) },
                    onSignOut = {
                        showProfileSheet = false
                        viewModel.stopForegroundAssistant(context)
                        signOutUser(credentialManager = credentialManager, scope = scope)
                    },
                    onDeleteAccount = {
                        viewModel.deleteAccount {
                            showProfileSheet = false
                            viewModel.stopForegroundAssistant(context)
                            signOutUser(credentialManager = credentialManager, scope = scope)
                        }
                    },
                    onRunSelfTest = { viewModel.runSelfTest(permissionSnapshot.micGranted) },
                    onDismissSelfTest = { viewModel.dismissSelfTest() }
                )
            }

            consentTarget?.let { target ->
                PermissionConsentDialog(
                    target = target,
                    snapshot = permissionSnapshot,
                    activeTheme = activeTheme,
                    onRequestMicrophone = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestOverlaySettings = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        settingsLauncher.launch(intent)
                    },
                    onRequestAccessibilitySettings = {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        settingsLauncher.launch(intent)
                    },
                    onRequestNotificationAccessSettings = {
                        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                        } else {
                            "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
                        }
                        settingsLauncher.launch(Intent(action))
                    },
                    onRequestBatteryOptimization = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        settingsLauncher.launch(intent)
                    },
                    onDismiss = {
                        consentTarget = null
                        pendingAction = PendingPermissionAction.NONE
                        pendingFeatureField = null
                    }
                )
            }
        }
    }
}
