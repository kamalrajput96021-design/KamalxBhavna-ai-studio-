package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.BhavnaLanguage
import com.example.model.DiagnosticCheck
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.ui.theme.DangerRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.OrbColorTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileMemorySheet(
    profile: UserProfile,
    memories: List<SavedMemory>,
    reminders: List<ReminderItem>,
    routines: List<RoutineItem>,
    optionalApiKey: String,
    userEmail: String,
    activeTheme: OrbColorTheme,
    selfTestResults: List<DiagnosticCheck>?,
    isRunningSelfTest: Boolean,
    onDismiss: () -> Unit,
    onSaveProfile: (
        firstName: String,
        lastName: String,
        voice: VoiceOption,
        language: BhavnaLanguage,
        apiKey: String,
        memoryText: String,
        avatarUri: String?
    ) -> Unit,
    onSelectVoiceImmediate: (VoiceOption) -> Unit = {},
    onAddMemory: (String) -> Unit,
    onUpdateMemory: (String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onClearAllMemories: () -> Unit,
    onAddReminder: (String, String) -> Unit,
    onToggleReminder: (String, Boolean) -> Unit,
    onDeleteReminder: (String) -> Unit,
    onAddRoutine: (String, List<String>) -> Unit,
    onDeleteRoutine: (String) -> Unit,
    onRunRoutine: (RoutineItem) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onRunSelfTest: () -> Unit,
    onDismissSelfTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onDismiss() }

    var firstName by remember(profile.firstName) { mutableStateOf(profile.firstName) }
    var lastName by remember(profile.lastName) { mutableStateOf(profile.lastName) }
    var selectedVoice by remember(profile.voiceId) { mutableStateOf(profile.resolvedVoice) }
    var selectedLanguage by remember(profile.languageId) { mutableStateOf(profile.resolvedLanguage) }
    var apiKey by remember(optionalApiKey) { mutableStateOf(optionalApiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var memoryText by remember(profile.memoryText) { mutableStateOf(profile.memoryText) }
    var avatarUri by remember(profile.avatarUri) { mutableStateOf(profile.avatarUri) }

    var savedExpanded by remember { mutableStateOf(true) }
    var remindersExpanded by remember { mutableStateOf(true) }
    var routinesExpanded by remember { mutableStateOf(true) }

    var showMemoryDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<SavedMemory?>(null) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showRoutineDialog by remember { mutableStateOf(false) }
    var showTroubleDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            avatarUri = uri.toString()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF141B18),
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxSize()
                .border(1.dp, GlassBorder, RoundedCornerShape(28.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                activeTheme.secondaryGlow.copy(alpha = 0.22f),
                                Color(0xFF121815),
                                Color(0xFF0E1311)
                            )
                        )
                    )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(GlassCardFill)
                                .border(1.dp, GlassBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Profile & Memory",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Stored securely on your device",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(GlassCardFill)
                                .border(1.dp, GlassBorder, CircleShape)
                                .testTag("close_profile_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Profile & Memory",
                                tint = TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)

                    // Scrollable content
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // Avatar section
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Box(
                                    modifier = Modifier
                                        .size(92.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1D2723))
                                        .border(1.5.dp, GlassBorder, CircleShape)
                                        .clickable {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(
                                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                                )
                                            )
                                        }
                                        .testTag("avatar_picker_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!avatarUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = avatarUri,
                                            contentDescription = "Profile photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        val initials = listOf(firstName, lastName)
                                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                            .joinToString("")
                                            .ifBlank { "B" }
                                        Text(
                                            text = initials,
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = activeTheme.primaryGlow
                                        )
                                    }
                                }
                                if (!avatarUri.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF232C28))
                                            .border(1.dp, GlassBorder, CircleShape)
                                            .clickable { avatarUri = null }
                                            .testTag("clear_avatar_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Remove photo",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Tap photo to change",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }

                        // First Name / Last Name
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "First Name",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                DarkGlassInputBox(
                                    value = firstName,
                                    onValueChange = { firstName = it },
                                    placeholder = "First name",
                                    modifier = Modifier.testTag("first_name_input")
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Last Name",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                DarkGlassInputBox(
                                    value = lastName,
                                    onValueChange = { lastName = it },
                                    placeholder = "Last name",
                                    modifier = Modifier.testTag("last_name_input")
                                )
                            }
                        }

                        // Voice selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = selectedVoice.shortTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Puck  /  Kore",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextMuted
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1A221E))
                                    .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                                    .padding(4.dp)
                            ) {
                                VoiceOption.entries.forEach { option ->
                                    val selected = option == selectedVoice
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) Color(0xFF2D3933)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                selectedVoice = option
                                                onSelectVoiceImmediate(option)
                                            }
                                            .padding(vertical = 11.dp)
                                            .testTag("voice_${option.id.lowercase()}_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) TextPrimary else TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // Language & Dialect selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Speech & Reply Language",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = selectedLanguage.nativeLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = activeTheme.primaryGlow
                                )
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BhavnaLanguage.entries.forEach { langOption ->
                                    val selected = langOption == selectedLanguage
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (selected) activeTheme.accent.copy(alpha = 0.22f)
                                                else Color(0xFF1A221E)
                                            )
                                            .border(
                                                1.dp,
                                                if (selected) activeTheme.primaryGlow else GlassBorder,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedLanguage = langOption }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("profile_language_${langOption.id}")
                                    ) {
                                        Text(
                                            text = "${langOption.displayName} (${langOption.nativeLabel})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) TextPrimary else TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // API Key section
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Key,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "API Key",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (apiKey.isBlank()) "Built-in AI Active" else "Custom Key Saved",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = activeTheme.primaryGlow
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1B2320))
                                    .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(
                                    value = apiKey,
                                    onValueChange = { apiKey = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = TextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    cursorBrush = SolidColor(activeTheme.accent),
                                    visualTransformation = if (showApiKey) VisualTransformation.None
                                    else PasswordVisualTransformation(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("api_key_input"),
                                    decorationBox = { innerTextField ->
                                        if (apiKey.isEmpty()) {
                                            Text(
                                                text = "Optional — Gemini works automatically",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextMuted
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (showApiKey) "Hide" else "Show",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .clickable { showApiKey = !showApiKey }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .testTag("toggle_api_key_visibility")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Get a free key at aistudio.google.com/apikey",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                                Text(
                                    text = "Clear key",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .clickable { apiKey = "" }
                                        .padding(4.dp)
                                        .testTag("clear_api_key_button")
                                )
                            }
                        }

                        // Memory section
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Psychology,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Memory",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Always remembered",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextMuted
                                )
                            }
                            DarkGlassInputBox(
                                value = memoryText,
                                onValueChange = { memoryText = it },
                                placeholder = "Write anything you want Bhavna to always remember about you",
                                singleLine = false,
                                minLines = 3,
                                modifier = Modifier.testTag("memory_note_input")
                            )
                        }

                        // Saved by Bhavna card
                        CollapsibleSectionCard(
                            title = "Saved by Bhavna",
                            count = memories.size,
                            expanded = savedExpanded,
                            onToggleExpand = { savedExpanded = !savedExpanded },
                            trailingAction = {
                                IconButton(
                                    onClick = {
                                        editingMemory = null
                                        showMemoryDialog = true
                                    },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("add_memory_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Add memory",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        ) {
                            if (memories.isEmpty()) {
                                EmptyCardHint("No saved facts yet. Say 'Bhavna, remember that...' or tap edit to add.")
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    memories.forEachIndexed { index, item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF1F2724))
                                                .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.content,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = {
                                                    editingMemory = item
                                                    showMemoryDialog = true
                                                },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("edit_memory_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = "Edit memory",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteMemory(item.id) },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("delete_memory_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Delete memory",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Text(
                                            text = "Clear all",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                            modifier = Modifier
                                                .clickable { onClearAllMemories() }
                                                .padding(4.dp)
                                                .testTag("clear_all_memories_button")
                                        )
                                    }
                                }
                            }
                        }

                        // Reminders card
                        CollapsibleSectionCard(
                            title = "Reminders",
                            count = if (reminders.isNotEmpty()) reminders.size else null,
                            expanded = remindersExpanded,
                            onToggleExpand = { remindersExpanded = !remindersExpanded },
                            trailingAction = {
                                IconButton(
                                    onClick = { showReminderDialog = true },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("add_reminder_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add reminder",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        ) {
                            if (reminders.isEmpty()) {
                                EmptyCardHint("No reminders set yet. Say 'Bhavna, remind me...'")
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    reminders.forEachIndexed { index, reminder ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF1F2724))
                                                .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = reminder.completed,
                                                onCheckedChange = {
                                                    onToggleReminder(reminder.id, it)
                                                },
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = activeTheme.accent,
                                                    uncheckedColor = TextSecondary
                                                )
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = reminder.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (reminder.completed) TextMuted else TextPrimary,
                                                    textDecoration = if (reminder.completed) TextDecoration.LineThrough else null
                                                )
                                                if (reminder.triggerTimeLabel.isNotBlank()) {
                                                    Text(
                                                        text = reminder.triggerTimeLabel,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = activeTheme.primaryGlow
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onDeleteReminder(reminder.id) },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("delete_reminder_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Delete reminder",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Routines card
                        CollapsibleSectionCard(
                            title = "Routines",
                            count = routines.size,
                            expanded = routinesExpanded,
                            onToggleExpand = { routinesExpanded = !routinesExpanded },
                            trailingAction = {
                                IconButton(
                                    onClick = { showRoutineDialog = true },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("add_routine_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add routine",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        ) {
                            if (routines.isEmpty()) {
                                EmptyCardHint("No routines yet. Tap + to create a routine like Good morning.")
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    routines.forEachIndexed { index, routine ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF1F2724))
                                                .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    onRunRoutine(routine)
                                                    onDismiss()
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = routine.title,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Medium,
                                                    color = TextPrimary
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = routine.steps.joinToString("  →  "),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = TextSecondary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    onRunRoutine(routine)
                                                    onDismiss()
                                                },
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .testTag("run_routine_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Run routine",
                                                    tint = activeTheme.primaryGlow,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteRoutine(routine.id) },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .testTag("delete_routine_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Delete routine",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Save row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "No server account needed",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Button(
                                onClick = {
                                    onSaveProfile(
                                        firstName,
                                        lastName,
                                        selectedVoice,
                                        selectedLanguage,
                                        apiKey,
                                        memoryText,
                                        avatarUri
                                    )
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = activeTheme.accent,
                                    contentColor = Color(0xFF04140E)
                                ),
                                modifier = Modifier.testTag("save_profile_button")
                            ) {
                                Text(
                                    text = "Save",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }

                        // Account card
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF19211E),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Account",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Google",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted
                                    )
                                }
                                Text(
                                    text = userEmail.ifBlank { "Signed in with Google" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = onSignOut,
                                        shape = RoundedCornerShape(12.dp),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            GlassBorder
                                        ),
                                        modifier = Modifier.testTag("sign_out_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Sign out",
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }

                                    Text(
                                        text = "Delete account",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DangerRed,
                                        modifier = Modifier
                                            .clickable { showDeleteAccountDialog = true }
                                            .padding(6.dp)
                                            .testTag("delete_account_button")
                                    )
                                }
                            }
                        }

                        // Footer card
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF171E1B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Bhavna AI • Voice Assistant",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Having trouble?",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        textDecoration = TextDecoration.Underline,
                                        modifier = Modifier
                                            .clickable { showTroubleDialog = true }
                                            .padding(8.dp)
                                            .testTag("having_trouble_button")
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = onRunSelfTest,
                                        enabled = !isRunningSelfTest,
                                        shape = RoundedCornerShape(12.dp),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            GlassBorder
                                        ),
                                        modifier = Modifier.testTag("self_test_button")
                                    ) {
                                        if (isRunningSelfTest) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = activeTheme.primaryGlow,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.MonitorHeart,
                                                contentDescription = null,
                                                tint = activeTheme.primaryGlow,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isRunningSelfTest) "Testing..." else "Self Test",
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMemoryDialog) {
        MemoryEditDialog(
            initialText = editingMemory?.content.orEmpty(),
            isEdit = editingMemory != null,
            onDismiss = { showMemoryDialog = false },
            onConfirm = { text ->
                val target = editingMemory
                if (target == null) onAddMemory(text)
                else onUpdateMemory(target.id, text)
                showMemoryDialog = false
            }
        )
    }

    if (showReminderDialog) {
        AddReminderDialog(
            onDismiss = { showReminderDialog = false },
            onConfirm = { title, timeLabel ->
                onAddReminder(title, timeLabel)
                showReminderDialog = false
            }
        )
    }

    if (showRoutineDialog) {
        AddRoutineDialog(
            onDismiss = { showRoutineDialog = false },
            onConfirm = { title, steps ->
                onAddRoutine(title, steps)
                showRoutineDialog = false
            }
        )
    }

    if (showTroubleDialog) {
        AlertDialog(
            onDismissRequest = { showTroubleDialog = false },
            title = { Text("Assistant Troubleshooting") },
            text = {
                Text(
                    "1. Tap the mic and allow Microphone permission when prompted.\n" +
                        "2. On emulators without mic audio, tap the keyboard icon at the bottom left to type directly to Bhavna.\n" +
                        "3. Use Self Test below to verify Google Auth, Firestore Memory Sync, Speech Recognition, Voice Output, and Gemini AI."
                )
            },
            confirmButton = {
                TextButton(onClick = { showTroubleDialog = false }) {
                    Text("Got it")
                }
            }
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text("Delete Account?") },
            text = {
                Text("This permanently deletes your Bhavna profile, saved memories, reminders, routines, and account.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    }
                ) {
                    Text("Delete", color = DangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (selfTestResults != null) {
        AlertDialog(
            onDismissRequest = onDismissSelfTest,
            title = { Text("Bhavna Self Test") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    selfTestResults.forEach { check ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (check.passed) activeTheme.primaryGlow else DangerRed,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = check.name,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = check.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissSelfTest) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun DarkGlassInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1D2522))
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
            cursorBrush = SolidColor(TextPrimary),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
                innerTextField()
            }
        )
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    count: Int?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    trailingAction: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF18201D),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                if (count != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "($count)",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextMuted
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                trailingAction()
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = TextSecondary
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun EmptyCardHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E2623))
            .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
    }
}

@Composable
private fun MemoryEditDialog(
    initialText: String,
    isEdit: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "Edit Memory" else "Save Memory") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("What should Bhavna remember?") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddReminderDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var timeLabel by remember { mutableStateOf("Today, 6:00 PM") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Reminder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = timeLabel,
                    onValueChange = { timeLabel = it },
                    label = { Text("When") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, timeLabel) },
                enabled = title.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddRoutineDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, List<String>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var stepsRaw by remember { mutableStateOf("weather, memory_dates, web_search") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Routine") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Routine name") },
                    placeholder = { Text("e.g. Evening wrap-up") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = stepsRaw,
                    onValueChange = { stepsRaw = it },
                    label = { Text("Steps (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = stepsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onConfirm(title, parsed)
                },
                enabled = title.isNotBlank() && stepsRaw.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
