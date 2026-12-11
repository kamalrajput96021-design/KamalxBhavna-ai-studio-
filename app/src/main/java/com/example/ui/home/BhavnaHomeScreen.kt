package com.example.ui.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.firebase.getAppCheckDebugToken
import com.example.model.AssistantState
import com.example.ui.auth.signOutUser
import com.example.ui.components.BhavnaOrb
import com.example.ui.components.BhavnaOverflowMenu
import com.example.ui.components.BhavnaWaveformPromptRow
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

@Composable
fun BhavnaHomeScreen(
    viewModel: BhavnaViewModel,
    userEmail: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val lastTurn by viewModel.lastTurn.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val selfTestResults by viewModel.selfTestResults.collectAsStateWithLifecycle()
    val isRunningSelfTest by viewModel.isRunningSelfTest.collectAsStateWithLifecycle()

    val activeTheme = uiState.profile.resolvedOrbTheme
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showTextComposer by remember { mutableStateOf(false) }
    var draftPrompt by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startVoiceCapture()
        } else {
            showTextComposer = true
            viewModel.dismissBanner()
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
                                .border(1.dp, GlassBorder, CircleShape)
                                .clickable { showProfileSheet = true }
                                .testTag("bhavna_title_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Bhavna",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                if (uiState.profile.heyBhavnaEnabled) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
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
                                    .clickable { showOverflowMenu = !showOverflowMenu }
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

                    // Centerpiece Orb + Optional Live Transcript/Reply Caption
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        BhavnaOrb(
                            theme = activeTheme,
                            assistantState = assistantState,
                            audioLevel = audioLevel,
                            orbSize = orbDimension,
                            onClick = {
                                if (hasMicPermission) {
                                    viewModel.startVoiceCapture()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        )

                        val captionContent: String? = when (val st = assistantState) {
                            is AssistantState.Listening -> partialTranscript.takeIf { it.isNotBlank() }
                            is AssistantState.Thinking -> "Thinking..."
                            is AssistantState.Streaming -> st.partialText
                            is AssistantState.Speaking -> st.text
                            is AssistantState.Error -> st.message
                            AssistantState.Idle -> lastTurn?.assistantReply
                        }

                        val syncErrorMsg = (uiState.syncState as? SyncState.Error)?.message

                        AnimatedVisibility(
                            visible = !captionContent.isNullOrBlank() || !syncErrorMsg.isNullOrBlank(),
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            val isError = assistantState is AssistantState.Error || !syncErrorMsg.isNullOrBlank()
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
                                    .heightIn(max = if (appCheckDebugToken != null) 210.dp else 150.dp)
                                    .border(
                                        1.dp,
                                        if (isError) DangerRed.copy(alpha = 0.45f) else GlassBorder,
                                        RoundedCornerShape(18.dp)
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        lastTurn?.let { turn ->
                                            if (assistantState is AssistantState.Idle) {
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
                                                text = "Register this App Check debug token in Firebase Console -> App Check -> ${context.packageName} -> Manage debug tokens:\n$appCheckDebugToken",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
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
                                                    .padding(top = 4.dp)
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
                                        if (assistantState is AssistantState.Idle && lastTurn != null) {
                                            val extras = buildList {
                                                if (lastTurn!!.savedMemories.isNotEmpty()) {
                                                    add("Saved ${lastTurn!!.savedMemories.size} memory")
                                                }
                                                if (lastTurn!!.addedReminders.isNotEmpty()) {
                                                    add("Added ${lastTurn!!.addedReminders.size} reminder")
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
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { viewModel.clearLastTurn() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear caption",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Control Dock
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AnimatedVisibility(visible = showTextComposer) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color(0xCC16201C),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BasicTextField(
                                        value = draftPrompt,
                                        onValueChange = { draftPrompt = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = TextPrimary
                                        ),
                                        cursorBrush = SolidColor(activeTheme.accent),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (draftPrompt.isNotBlank()) {
                                                    viewModel.sendPrompt(draftPrompt)
                                                    draftPrompt = ""
                                                }
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 8.dp)
                                            .testTag("prompt_text_input"),
                                        decorationBox = { innerTextField ->
                                            if (draftPrompt.isEmpty()) {
                                                Text(
                                                    text = "Ask Bhavna anything...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = TextMuted
                                                )
                                            }
                                            innerTextField()
                                        }
                                    )
                                    IconButton(
                                        onClick = {
                                            if (draftPrompt.isNotBlank()) {
                                                viewModel.sendPrompt(draftPrompt)
                                                draftPrompt = ""
                                            }
                                        },
                                        enabled = draftPrompt.isNotBlank() &&
                                            assistantState !is AssistantState.Thinking,
                                        modifier = Modifier.testTag("send_prompt_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send message",
                                            tint = if (draftPrompt.isNotBlank()) activeTheme.primaryGlow else TextMuted
                                        )
                                    }
                                }
                            }
                        }

                        val statusLabel = when (assistantState) {
                            AssistantState.Idle -> "Tap the mic to start"
                            AssistantState.Listening -> "Listening..."
                            AssistantState.Thinking -> "Bhavna is thinking..."
                            is AssistantState.Streaming -> "Replying..."
                            is AssistantState.Speaking -> "Speaking..."
                            is AssistantState.Error -> "Tap the mic to retry"
                        }

                        BhavnaWaveformPromptRow(
                            theme = activeTheme,
                            statusText = statusLabel,
                            assistantState = assistantState,
                            audioLevel = audioLevel,
                            modifier = Modifier.testTag("mic_status_label")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showTextComposer = !showTextComposer },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (showTextComposer) activeTheme.accent.copy(alpha = 0.22f)
                                        else GlassCardFill
                                    )
                                    .border(1.dp, GlassBorder, CircleShape)
                                    .testTag("keyboard_toggle_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = "Type message to Bhavna",
                                    tint = if (showTextComposer) activeTheme.primaryGlow else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            val micActive = assistantState is AssistantState.Listening ||
                                assistantState is AssistantState.Speaking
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
                                            viewModel.stopListeningOrSpeaking()
                                        } else if (hasMicPermission) {
                                            viewModel.startVoiceCapture()
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                    .testTag("mic_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                val micIcon = when (assistantState) {
                                    is AssistantState.Listening -> Icons.Rounded.Mic
                                    is AssistantState.Speaking -> Icons.Rounded.Stop
                                    else -> Icons.Rounded.MicOff
                                }
                                Icon(
                                    imageVector = micIcon,
                                    contentDescription = if (micActive) "Stop" else "Tap the mic to start",
                                    tint = if (micActive) Color(0xFF04140E) else TextSecondary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            IconButton(
                                onClick = { viewModel.toggleTtsMuted() },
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

            if (showOverflowMenu) {
                BhavnaOverflowMenu(
                    profile = uiState.profile,
                    activeTheme = activeTheme,
                    onSelectOrbColor = { themeOption ->
                        viewModel.selectOrbColor(themeOption)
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
                    onSaveProfile = { first, last, voice, key, mem, avatar ->
                        viewModel.saveProfile(first, last, voice, key, mem, avatar)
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
                        signOutUser(credentialManager = credentialManager, scope = scope)
                    },
                    onDeleteAccount = {
                        viewModel.deleteAccount {
                            showProfileSheet = false
                            signOutUser(credentialManager = credentialManager, scope = scope)
                        }
                    },
                    onRunSelfTest = { viewModel.runSelfTest(hasMicPermission) },
                    onDismissSelfTest = { viewModel.dismissSelfTest() }
                )
            }
        }
    }
}
