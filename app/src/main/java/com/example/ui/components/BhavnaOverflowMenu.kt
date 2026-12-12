package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.BhavnaLanguage
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.OrbColorTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class OverflowSubmenu {
    MAIN,
    COLOUR,
    LANGUAGE,
    VOICE
}

@Composable
fun BhavnaOverflowMenu(
    profile: UserProfile,
    activeTheme: OrbColorTheme,
    continuousListeningActive: Boolean,
    floatingPanelVisible: Boolean,
    accessibilityGranted: Boolean,
    notificationAccessGranted: Boolean,
    batteryUnrestricted: Boolean,
    onSelectOrbColor: (OrbColorTheme) -> Unit,
    onSelectLanguage: (BhavnaLanguage) -> Unit,
    onSelectVoice: (VoiceOption) -> Unit,
    onToggleContinuousService: (Boolean) -> Unit,
    onToggleFloatingPanel: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onToggleAccessibilityFeature: (fieldName: String, enabled: Boolean) -> Unit,
    onToggleNotificationFeature: (fieldName: String, enabled: Boolean) -> Unit,
    onToggleFeature: (fieldName: String, enabled: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSubmenu by remember { mutableStateOf(OverflowSubmenu.MAIN) }
    val selectedLanguage = profile.resolvedLanguage
    val selectedVoice = profile.resolvedVoice

    BackHandler {
        if (activeSubmenu != OverflowSubmenu.MAIN) {
            activeSubmenu = OverflowSubmenu.MAIN
        } else {
            onDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .padding(top = 66.dp, end = 16.dp, start = 16.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xE8131B18),
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(min = 276.dp, max = 336.dp)
                .heightIn(max = 580.dp)
                .border(1.dp, GlassBorder, RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            AnimatedContent(
                targetState = activeSubmenu,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "overflow_menu_content"
            ) { submenu ->
                when (submenu) {
                    OverflowSubmenu.MAIN -> {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.COLOUR }
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("menu_colour_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = "Colour theme",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Colour",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(activeTheme.dotColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open colour list",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.LANGUAGE }
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("menu_language_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = "Language",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Language",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = selectedLanguage.nativeLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = activeTheme.primaryGlow
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open language list",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.VOICE }
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("menu_voice_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = "Voice",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Voice",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = selectedVoice.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = activeTheme.primaryGlow
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open voice selector",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onOpenPermissions()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 13.dp)
                                    .testTag("menu_permissions_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = "App permissions",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "App permissions",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Review permissions",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onOpenBatterySettings()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 13.dp)
                                    .testTag("menu_battery_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BatterySaver,
                                    contentDescription = "Background battery optimization",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Battery & background",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (batteryUnrestricted) "Unrestricted active" else "Tap to prevent background pause",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (batteryUnrestricted) activeTheme.primaryGlow else TextMuted
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open battery setting",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)

                            MenuToggleRow(
                                title = "Continuous voice service",
                                subtitle = "Foreground service for continuous hands-free speech recognition",
                                statusNote = if (continuousListeningActive) "Foreground listening active." else null,
                                checked = continuousListeningActive,
                                accent = activeTheme.accent,
                                testTag = "toggle_continuous_service",
                                onCheckedChange = onToggleContinuousService
                            )

                            MenuToggleRow(
                                title = "Floating assistant icon",
                                subtitle = "Circular app-icon overlay (tap to open, long-press for controls)",
                                statusNote = if (floatingPanelVisible) "Floating icon visible." else null,
                                checked = floatingPanelVisible,
                                accent = activeTheme.accent,
                                testTag = "toggle_floating_panel",
                                onCheckedChange = onToggleFloatingPanel
                            )

                            HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)

                            MenuToggleRow(
                                title = "Screen reading",
                                subtitle = "Bhavna reads visible screen content when you ask (Accessibility)",
                                statusNote = when {
                                    profile.screenReadingEnabled && accessibilityGranted -> "Accessibility connected."
                                    profile.screenReadingEnabled -> "Needs Accessibility permission."
                                    else -> null
                                },
                                checked = profile.screenReadingEnabled && accessibilityGranted,
                                accent = activeTheme.accent,
                                testTag = "toggle_screen_reading",
                                onCheckedChange = {
                                    onToggleAccessibilityFeature("screenReadingEnabled", it)
                                }
                            )

                            MenuToggleRow(
                                title = "Screen control",
                                subtitle = "Bhavna can tap, scroll, type, and navigate Back/Home (Accessibility)",
                                statusNote = when {
                                    profile.screenControlEnabled && accessibilityGranted -> "Screen control ready."
                                    profile.screenControlEnabled -> "Needs Accessibility permission."
                                    else -> null
                                },
                                checked = profile.screenControlEnabled && accessibilityGranted,
                                accent = activeTheme.accent,
                                testTag = "toggle_screen_control",
                                onCheckedChange = {
                                    onToggleAccessibilityFeature("screenControlEnabled", it)
                                }
                            )

                            MenuToggleRow(
                                title = "Hey Bhavna",
                                subtitle = "Say 'Hey Bhavna' to activate while listening",
                                statusNote = if (profile.heyBhavnaEnabled) "Hey Bhavna is on." else null,
                                checked = profile.heyBhavnaEnabled,
                                accent = activeTheme.accent,
                                testTag = "toggle_hey_bhavna",
                                onCheckedChange = {
                                    onToggleFeature("heyBhavnaEnabled", it)
                                }
                            )

                            MenuToggleRow(
                                title = "Bubble on Hey Bhavna",
                                subtitle = "Keep Bhavna compact when answering via floating bubble",
                                checked = profile.bubbleOnHeyBhavnaEnabled,
                                accent = activeTheme.accent,
                                testTag = "toggle_bubble_hey_bhavna",
                                onCheckedChange = {
                                    onToggleFeature("bubbleOnHeyBhavnaEnabled", it)
                                }
                            )

                            MenuToggleRow(
                                title = "Call assistant",
                                subtitle = "Bhavna announces incoming callers aloud (Notification Access)",
                                statusNote = when {
                                    profile.callAssistantEnabled && notificationAccessGranted -> "Call alerts ready."
                                    profile.callAssistantEnabled -> "Needs Notification Access."
                                    else -> null
                                },
                                checked = profile.callAssistantEnabled && notificationAccessGranted,
                                accent = activeTheme.accent,
                                testTag = "toggle_call_assistant",
                                onCheckedChange = {
                                    onToggleNotificationFeature("callAssistantEnabled", it)
                                }
                            )

                            MenuToggleRow(
                                title = "Notification access",
                                subtitle = "Bhavna reads recent notifications aloud when you ask",
                                statusNote = when {
                                    profile.notificationAccessEnabled && notificationAccessGranted -> "Notification access active."
                                    profile.notificationAccessEnabled -> "Needs Notification Access."
                                    else -> null
                                },
                                checked = profile.notificationAccessEnabled && notificationAccessGranted,
                                accent = activeTheme.accent,
                                testTag = "toggle_notification_access",
                                onCheckedChange = {
                                    onToggleNotificationFeature("notificationAccessEnabled", it)
                                }
                            )

                            Text(
                                text = "Payment apps like Google Pay and PhonePe are always protected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }

                    OverflowSubmenu.COLOUR -> {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.MAIN }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("colour_back_button"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Back to menu",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Colour",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                            }

                            HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)
                            Spacer(modifier = Modifier.height(6.dp))

                            OrbColorTheme.entries.forEach { themeOption ->
                                val isSelected = themeOption == activeTheme
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) Color.White.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            onSelectOrbColor(themeOption)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                        .testTag("colour_option_${themeOption.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(themeOption.dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = themeOption.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    OverflowSubmenu.LANGUAGE -> {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.MAIN }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("language_back_button"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Back to menu",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Language",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                            }

                            HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)
                            Spacer(modifier = Modifier.height(6.dp))

                            BhavnaLanguage.entries.forEach { langOption ->
                                val isSelected = langOption == selectedLanguage
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) Color.White.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            onSelectLanguage(langOption)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp)
                                        .testTag("language_option_${langOption.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = langOption.displayName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = langOption.nativeLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) activeTheme.primaryGlow else TextSecondary
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = activeTheme.primaryGlow,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    OverflowSubmenu.VOICE -> {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSubmenu = OverflowSubmenu.MAIN }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("voice_back_button"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Back to menu",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Assistant Voice (1.0x)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                            }

                            HorizontalDivider(color = GlassBorder, thickness = 0.8.dp)
                            Spacer(modifier = Modifier.height(6.dp))

                            VoiceOption.entries.forEach { voiceOption ->
                                val isSelected = voiceOption == selectedVoice
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) Color.White.copy(alpha = 0.14f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            onSelectVoice(voiceOption)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                        .testTag("menu_voice_option_${voiceOption.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = voiceOption.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = activeTheme.primaryGlow,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
    statusNote: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (!statusNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent
                )
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = Color(0xFFB4C2BC),
                uncheckedTrackColor = Color(0xFF28332E),
                uncheckedBorderColor = Color(0xFF3A4942)
            )
        )
    }
}
