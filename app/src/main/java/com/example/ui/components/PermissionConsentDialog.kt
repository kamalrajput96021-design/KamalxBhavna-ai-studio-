package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.OrbColorTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class PermissionRequestTarget {
    MICROPHONE,
    NOTIFICATIONS,
    FLOATING_OVERLAY,
    ACCESSIBILITY_SCREEN_CONTROL,
    NOTIFICATION_ACCESS,
    BATTERY_OPTIMIZATION,
    ALL_ASSISTANT_PERMISSIONS
}

data class PermissionSnapshot(
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val accessibilityGranted: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false
) {
    val allRequiredForServiceGranted: Boolean
        get() = micGranted && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationsGranted)

    val allGranted: Boolean
        get() = allRequiredForServiceGranted && overlayGranted
}

@Composable
fun PermissionConsentDialog(
    target: PermissionRequestTarget,
    snapshot: PermissionSnapshot,
    activeTheme: OrbColorTheme,
    onRequestMicrophone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestOverlaySettings: () -> Unit,
    onRequestAccessibilitySettings: () -> Unit,
    onRequestNotificationAccessSettings: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onDismiss: () -> Unit
) {
    val showAll = target == PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS
    val showMic = target == PermissionRequestTarget.MICROPHONE || showAll
    val showNotifications = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
        (target == PermissionRequestTarget.NOTIFICATIONS || showAll)
    val showOverlay = target == PermissionRequestTarget.FLOATING_OVERLAY || showAll
    val showAccessibility = target == PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL || showAll
    val showNotificationAccess = target == PermissionRequestTarget.NOTIFICATION_ACCESS || showAll
    val showBattery = target == PermissionRequestTarget.BATTERY_OPTIMIZATION || showAll

    val title = when (target) {
        PermissionRequestTarget.MICROPHONE -> "Microphone Permission"
        PermissionRequestTarget.NOTIFICATIONS -> "Notification Permission"
        PermissionRequestTarget.FLOATING_OVERLAY -> "Floating Panel Permission"
        PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL -> "Screen Control & Reading"
        PermissionRequestTarget.NOTIFICATION_ACCESS -> "Notification & Call Reader"
        PermissionRequestTarget.BATTERY_OPTIMIZATION -> "Background Battery Setting"
        PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS -> "Permissions with Your Consent"
    }

    val subtitle = when (target) {
        PermissionRequestTarget.MICROPHONE ->
            "Bhavna only uses your microphone when you allow voice input or continuous listening."
        PermissionRequestTarget.NOTIFICATIONS ->
            "Allows Bhavna to show an ongoing foreground control notification with Mute, Stop, and Open App."
        PermissionRequestTarget.FLOATING_OVERLAY ->
            "Allows Bhavna to display the small circular floating assistant over other apps."
        PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL ->
            "Android Accessibility Service lets Bhavna scroll, tap buttons, navigate Back/Home, and read visible text only when you ask. Banking & UPI apps are always protected."
        PermissionRequestTarget.NOTIFICATION_ACCESS ->
            "Allows Bhavna to read your notifications aloud and announce incoming calls only when you enable it."
        PermissionRequestTarget.BATTERY_OPTIMIZATION ->
            "Android may pause background voice listening when battery optimization restricts Bhavna. Allowing unrestricted battery keeps the foreground service reliable."
        PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS ->
            "Review each Android permission below. You have full control over what you enable."
    }

    val nextActionLabel: String
    val nextAction: () -> Unit
    when {
        target == PermissionRequestTarget.ACCESSIBILITY_SCREEN_CONTROL && !snapshot.accessibilityGranted -> {
            nextActionLabel = "Open Accessibility Settings"
            nextAction = onRequestAccessibilitySettings
        }
        target == PermissionRequestTarget.NOTIFICATION_ACCESS && !snapshot.notificationAccessGranted -> {
            nextActionLabel = "Open Notification Access"
            nextAction = onRequestNotificationAccessSettings
        }
        target == PermissionRequestTarget.BATTERY_OPTIMIZATION && !snapshot.batteryOptimizationIgnored -> {
            nextActionLabel = "Allow Unrestricted Battery"
            nextAction = onRequestBatteryOptimization
        }
        showMic && !snapshot.micGranted -> {
            nextActionLabel = "Allow Microphone"
            nextAction = onRequestMicrophone
        }
        showNotifications && !snapshot.notificationsGranted -> {
            nextActionLabel = "Allow Notifications"
            nextAction = onRequestNotifications
        }
        showOverlay && !snapshot.overlayGranted -> {
            nextActionLabel = "Allow Floating Icon"
            nextAction = onRequestOverlaySettings
        }
        showAccessibility && !snapshot.accessibilityGranted -> {
            nextActionLabel = "Enable Accessibility"
            nextAction = onRequestAccessibilitySettings
        }
        showNotificationAccess && !snapshot.notificationAccessGranted -> {
            nextActionLabel = "Enable Notification Access"
            nextAction = onRequestNotificationAccessSettings
        }
        showBattery && !snapshot.batteryOptimizationIgnored -> {
            nextActionLabel = "Allow Battery Access"
            nextAction = onRequestBatteryOptimization
        }
        else -> {
            nextActionLabel = "Done"
            nextAction = onDismiss
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151D1A),
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))
                if (showMic) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.Mic,
                        title = "Microphone",
                        description = "Voice assistant & continuous speech recognition",
                        granted = snapshot.micGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showNotifications) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Notifications",
                        description = "Foreground service controls (Mute, Stop, Open App)",
                        granted = snapshot.notificationsGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showOverlay) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.Layers,
                        title = "Display Over Other Apps",
                        description = "Circular floating assistant icon across apps",
                        granted = snapshot.overlayGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showAccessibility) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.AccessibilityNew,
                        title = "Accessibility Service",
                        description = "Tap, scroll, navigate & read screen (UPI/bank apps protected)",
                        granted = snapshot.accessibilityGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showNotificationAccess) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Notification Access",
                        description = "Read alerts aloud & announce incoming callers",
                        granted = snapshot.notificationAccessGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showBattery) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.BatterySaver,
                        title = "Unrestricted Battery",
                        description = "Helps keep background service alive when minimized",
                        granted = snapshot.batteryOptimizationIgnored,
                        accent = activeTheme.primaryGlow
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = nextAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = activeTheme.accent,
                    contentColor = Color(0xFF04140E)
                ),
                modifier = Modifier.testTag("permission_consent_confirm_button")
            ) {
                Text(nextActionLabel, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("permission_consent_dismiss_button")
            ) {
                Text("Not now", color = TextMuted)
            }
        }
    )
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF1B2420),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) accent else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Granted",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = "Needed",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
    }
}
