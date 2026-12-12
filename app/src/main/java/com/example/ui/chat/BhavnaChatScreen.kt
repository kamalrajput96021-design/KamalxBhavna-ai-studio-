package com.example.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.ImageUtils
import com.example.model.BhavnaLanguage
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.ui.components.MarkdownText
import com.example.ui.theme.DangerRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.OrbColorTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BhavnaChatScreen(
    activeTheme: OrbColorTheme,
    selectedLanguage: BhavnaLanguage,
    sessions: List<ChatSession>,
    activeChatId: String,
    messages: List<ChatMessage>,
    pendingImageUri: String?,
    isAttachingImage: Boolean,
    isGeneratingReply: Boolean,
    streamingReply: String,
    isChatMicListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    autoFocusKeyboard: Boolean,
    onCloseChat: () -> Unit,
    onNewChat: () -> Unit,
    onSelectChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onAttachImageUri: (Uri) -> Unit,
    onClearPendingImage: () -> Unit,
    onSendMessage: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onSpeakText: (String) -> Unit,
    onToggleChatMic: () -> Unit,
    onCopiedNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showHistorySheet by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    BackHandler {
        onCloseChat()
    }

    LaunchedEffect(autoFocusKeyboard) {
        if (autoFocusKeyboard) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(isChatMicListening, partialTranscript) {
        if (isChatMicListening && partialTranscript.isNotBlank()) {
            inputText = partialTranscript
        }
    }

    LaunchedEffect(messages.size, isGeneratingReply, streamingReply.length) {
        val total = messages.size + if (isGeneratingReply) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachImageUri(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCameraUri
        pendingCameraUri = null
        if (success && captured != null) {
            onAttachImageUri(captured)
        }
    }

    val activeTitle = remember(sessions, activeChatId) {
        sessions.firstOrNull { it.id == activeChatId }?.title?.takeIf { it.isNotBlank() }
            ?: "Bhavna Chat"
    }

    val lastModelMessageId = remember(messages) {
        messages.lastOrNull { it.role == "model" }?.id
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        activeTheme.ambientBgTop,
                        activeTheme.ambientBgMid,
                        activeTheme.ambientBgBottom
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.Center)
        ) {
            // Top Gemini-style Chat App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onCloseChat,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GlassCardFill)
                        .border(1.dp, GlassBorder, CircleShape)
                        .testTag("chat_back_to_orb_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to voice orb",
                        tint = TextPrimary
                    )
                }

                IconButton(
                    onClick = { showHistorySheet = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GlassCardFill)
                        .border(1.dp, GlassBorder, CircleShape)
                        .testTag("chat_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "Chat history",
                        tint = TextPrimary
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${selectedLanguage.nativeLabel} • Multimodal AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = activeTheme.primaryGlow,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(activeTheme.accent.copy(alpha = 0.18f))
                        .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.45f), CircleShape)
                        .testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New chat",
                        tint = activeTheme.primaryGlow
                    )
                }
            }

            HorizontalDivider(color = GlassBorder, thickness = 0.7.dp)

            // Message List or Empty Welcome Screen
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (messages.isEmpty() && !isGeneratingReply) {
                    ChatEmptyWelcome(
                        activeTheme = activeTheme,
                        onSelectStarter = { starter ->
                            inputText = ""
                            onSendMessage(starter)
                        },
                        onPickPhoto = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("chat_message_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(
                            items = messages,
                            key = { _, msg -> msg.id }
                        ) { _, msg ->
                            if (msg.role == "user") {
                                UserChatBubble(message = msg, activeTheme = activeTheme)
                            } else {
                                AssistantChatBubble(
                                    message = msg,
                                    activeTheme = activeTheme,
                                    isSpeaking = isSpeaking,
                                    isLastAssistantMessage = msg.id == lastModelMessageId && !isGeneratingReply,
                                    onCopy = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Bhavna Reply", msg.text))
                                        onCopiedNotice("Response copied")
                                    },
                                    onSpeak = { onSpeakText(msg.text) },
                                    onRegenerate = onRegenerateLast
                                )
                            }
                        }

                        if (isGeneratingReply) {
                            item(key = "streaming_assistant_reply") {
                                StreamingAssistantCard(
                                    partialText = streamingReply,
                                    activeTheme = activeTheme
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Composer Dock (Image Attachment Preview + Camera/Gallery/Input/Mic/Send)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xD90D1411))
                    .border(0.7.dp, GlassBorder)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (pendingImageUri != null || isAttachingImage) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        if (isAttachingImage) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = activeTheme.primaryGlow,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Preparing image...",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else if (pendingImageUri != null) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            ) {
                                AsyncImage(
                                    model = pendingImageUri,
                                    contentDescription = "Attached photo preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xCC000000))
                                        .clickable { onClearPendingImage() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove attached image",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Image attached • Ask Bhavna anything about it",
                                style = MaterialTheme.typography.bodySmall,
                                color = activeTheme.primaryGlow,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GlassCardFill)
                            .border(1.dp, GlassBorder, CircleShape)
                            .testTag("chat_gallery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "Attach photo from gallery",
                            tint = TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val uri = ImageUtils.createCameraPhotoUri(context)
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GlassCardFill)
                            .border(1.dp, GlassBorder, CircleShape)
                            .testTag("chat_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CameraAlt,
                            contentDescription = "Take photo with camera",
                            tint = TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF17211D),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                maxLines = 5,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextPrimary
                                ),
                                cursorBrush = SolidColor(activeTheme.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if ((inputText.isNotBlank() || pendingImageUri != null) && !isGeneratingReply) {
                                            val toSend = inputText
                                            inputText = ""
                                            onSendMessage(toSend)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                                    .testTag("chat_message_input"),
                                decorationBox = { innerTextField ->
                                    if (inputText.isEmpty()) {
                                        Text(
                                            text = if (isChatMicListening) "Listening..." else "Message Bhavna...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isChatMicListening) activeTheme.primaryGlow else TextMuted
                                        )
                                    }
                                    innerTextField()
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleChatMic,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isChatMicListening) activeTheme.accent
                                else GlassCardFill
                            )
                            .border(
                                1.dp,
                                if (isChatMicListening) activeTheme.primaryGlow else GlassBorder,
                                CircleShape
                            )
                            .testTag("chat_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isChatMicListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isChatMicListening) "Stop voice input" else "Voice input",
                            tint = if (isChatMicListening) Color(0xFF04140E) else TextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    val canSend = (inputText.isNotBlank() || pendingImageUri != null) && !isGeneratingReply
                    IconButton(
                        onClick = {
                            if (canSend) {
                                val toSend = inputText
                                inputText = ""
                                onSendMessage(toSend)
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) activeTheme.accent else Color(0xFF1A2420)
                            )
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = if (canSend) Color(0xFF04140E) else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF131B18),
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Conversations",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    TextButton(
                        onClick = {
                            showHistorySheet = false
                            onNewChat()
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = activeTheme.primaryGlow)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Chat", color = activeTheme.primaryGlow)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (sessions.isEmpty()) {
                    Text(
                        text = "Your chat history will appear here once you send a message.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(sessions, key = { _, s -> s.id }) { _, session ->
                            val isSelected = session.id == activeChatId
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) activeTheme.accent.copy(alpha = 0.16f) else Color(0xFF1B2420),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isSelected) activeTheme.primaryGlow.copy(alpha = 0.6f) else GlassBorder,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        showHistorySheet = false
                                        onSelectChat(session.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = session.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (session.lastMessagePreview.isNotBlank()) {
                                            Text(
                                                text = session.lastMessagePreview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteChat(session.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete chat",
                                            tint = DangerRed.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun ChatEmptyWelcome(
    activeTheme: OrbColorTheme,
    onSelectStarter: (String) -> Unit,
    onPickPhoto: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(activeTheme.accent.copy(alpha = 0.16f))
                .border(1.5.dp, activeTheme.primaryGlow.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = activeTheme.primaryGlow,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Ask Bhavna Anything",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Chat in Hindi, English, or Hinglish • Upload photos & screenshots • Write code • Control your phone",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))

        val starters = listOf(
            "Explain a Kotlin coroutine example with code",
            "Hindi aur English mein daily productivity tips do",
            "Open YouTube on my phone",
            "Who developed you?"
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            starters.forEach { prompt ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0x88151F1B),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                        .clickable { onSelectStarter(prompt) }
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = activeTheme.accent.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onPickPhoto)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = null,
                        tint = activeTheme.primaryGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Upload a photo or screenshot for Bhavna to explain",
                        style = MaterialTheme.typography.bodyMedium,
                        color = activeTheme.primaryGlow
                    )
                }
            }
        }
    }
}

@Composable
private fun UserChatBubble(
    message: ChatMessage,
    activeTheme: OrbColorTheme
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = activeTheme.accent.copy(alpha = 0.18f),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.42f), RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!message.imageUri.isNullOrBlank()) {
                    AsyncImage(
                        model = message.imageUri,
                        contentDescription = "User uploaded photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else if (message.hasImage) {
                    Text(
                        text = "[Photo attached]",
                        style = MaterialTheme.typography.labelSmall,
                        color = activeTheme.primaryGlow
                    )
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantChatBubble(
    message: ChatMessage,
    activeTheme: OrbColorTheme,
    isSpeaking: Boolean,
    isLastAssistantMessage: Boolean,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onRegenerate: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = Color(0xB3141D19),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .border(1.dp, GlassBorder, RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = activeTheme.primaryGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Bhavna",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = activeTheme.primaryGlow
                    )
                }

                MarkdownText(
                    markdown = message.text,
                    accentColor = activeTheme.primaryGlow
                )

                if (message.deviceActionNote.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = activeTheme.accent.copy(alpha = 0.12f),
                        modifier = Modifier.border(0.8.dp, activeTheme.primaryGlow.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    ) {
                        Text(
                            text = message.deviceActionNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = activeTheme.primaryGlow,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = onSpeak,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Read response aloud",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isLastAssistantMessage) {
                        IconButton(
                            onClick = onRegenerate,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Regenerate response",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantCard(
    partialText: String,
    activeTheme: OrbColorTheme
) {
    val pulseTransition = rememberInfiniteTransition(label = "chat_thinking_pulse")
    val alpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    Surface(
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
        color = Color(0xB3141D19),
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .border(1.dp, activeTheme.primaryGlow.copy(alpha = 0.45f), RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.alpha(alpha)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = activeTheme.primaryGlow,
                    strokeWidth = 2.dp
                )
                Text(
                    text = if (partialText.isBlank()) "Bhavna is thinking..." else "Bhavna is writing...",
                    style = MaterialTheme.typography.labelMedium,
                    color = activeTheme.primaryGlow
                )
            }
            if (partialText.isNotBlank()) {
                MarkdownText(
                    markdown = partialText,
                    accentColor = activeTheme.primaryGlow
                )
            }
        }
    }
}
