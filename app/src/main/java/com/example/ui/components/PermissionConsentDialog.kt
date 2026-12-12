package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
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
    ALL_ASSISTANT_PERMISSIONS
}

data class PermissionSnapshot(
    val micGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean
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
    onDismiss: () -> Unit
) {
    val showMic = target == PermissionRequestTarget.MICROPHONE ||
        target == PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS
    val showNotifications = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
        (target == PermissionRequestTarget.NOTIFICATIONS ||
            target == PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS)
    val showOverlay = target == PermissionRequestTarget.FLOATING_OVERLAY ||
        target == PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS

    val title = when (target) {
        PermissionRequestTarget.MICROPHONE -> "Microphone Permission"
        PermissionRequestTarget.NOTIFICATIONS -> "Notification Permission"
        PermissionRequestTarget.FLOATING_OVERLAY -> "Floating Panel Permission"
        PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS -> "Permissions with Your Consent"
    }

    val subtitle = when (target) {
        PermissionRequestTarget.MICROPHONE ->
            "Bhavna only uses your microphone when you allow voice input or continuous listening."
        PermissionRequestTarget.NOTIFICATIONS ->
            "Allows Bhavna to show an ongoing control notification with Mute, Stop, and Open buttons."
        PermissionRequestTarget.FLOATING_OVERLAY ->
            "Allows Bhavna to display the floating panel (Mute, Stop, and Open App) over other apps."
        PermissionRequestTarget.ALL_ASSISTANT_PERMISSIONS ->
            "Review each permission below. You decide which features to allow."
    }

    val nextActionLabel: String
    val nextAction: () -> Unit
    when {
        showMic && !snapshot.micGranted -> {
            nextActionLabel = "Allow Microphone"
            nextAction = onRequestMicrophone
        }
        showNotifications && !snapshot.notificationsGranted -> {
            nextActionLabel = "Allow Notifications"
            nextAction = onRequestNotifications
        }
        showOverlay && !snapshot.overlayGranted -> {
            nextActionLabel = "Allow Floating Panel"
            nextAction = onRequestOverlaySettings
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        description = "Hear your voice & continuous speech recognition",
                        granted = snapshot.micGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showNotifications) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Notifications",
                        description = "Show active foreground service & quick Mute/Stop controls",
                        granted = snapshot.notificationsGranted,
                        accent = activeTheme.primaryGlow
                    )
                }
                if (showOverlay) {
                    PermissionStatusRow(
                        icon = Icons.Outlined.Layers,
                        title = "Display Over Other Apps",
                        description = "Show floating Mute, Stop & Open App panel",
                        granted = snapshot.overlayGranted,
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
