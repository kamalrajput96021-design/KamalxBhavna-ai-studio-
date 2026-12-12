package com.example.device

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.example.model.DeviceActionCommand
import com.example.model.DeviceActionType
import com.example.model.UserProfile
import com.example.service.BhavnaAccessibilityService
import com.example.service.BhavnaNotificationListenerService

private const val TAG = "DeviceController"

enum class RequiredSystemPermission {
    NONE,
    ACCESSIBILITY_SCREEN_CONTROL,
    NOTIFICATION_ACCESS
}

data class DeviceActionResult(
    val executed: Boolean,
    val statusMessage: String,
    val requiredPermission: RequiredSystemPermission = RequiredSystemPermission.NONE
)

class DeviceController(private val context: Context) {

    private var torchEnabled = false

    fun execute(command: DeviceActionCommand, profile: UserProfile): DeviceActionResult {
        if (command.type == DeviceActionType.NONE) {
            return DeviceActionResult(executed = false, statusMessage = "")
        }

        return when (command.type) {
            DeviceActionType.OPEN_APP -> openAppByName(command.target)
            DeviceActionType.TOGGLE_FLASHLIGHT -> setFlashlight(!torchEnabled)
            DeviceActionType.FLASHLIGHT_ON -> setFlashlight(true)
            DeviceActionType.FLASHLIGHT_OFF -> setFlashlight(false)
            DeviceActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE, "Volume increased.")
            DeviceActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER, "Volume decreased.")
            DeviceActionType.VOLUME_MUTE -> adjustVolume(AudioManager.ADJUST_MUTE, "Media volume muted.")
            DeviceActionType.OPEN_WIFI_SETTINGS -> openSettings(
                primaryAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS,
                fallbackAction = Settings.ACTION_WIFI_SETTINGS,
                label = "Wi-Fi settings"
            )
            DeviceActionType.OPEN_BLUETOOTH_SETTINGS -> openSettings(
                primaryAction = Settings.ACTION_BLUETOOTH_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                label = "Bluetooth settings"
            )
            DeviceActionType.OPEN_DISPLAY_SETTINGS -> openSettings(
                primaryAction = Settings.ACTION_DISPLAY_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                label = "Display settings"
            )
            DeviceActionType.OPEN_SETTINGS -> openSettings(
                primaryAction = Settings.ACTION_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                label = "Device Settings"
            )
            DeviceActionType.READ_NOTIFICATIONS -> readNotifications(profile)
            DeviceActionType.NAVIGATE_BACK,
            DeviceActionType.NAVIGATE_HOME,
            DeviceActionType.OPEN_RECENTS,
            DeviceActionType.OPEN_NOTIFICATIONS,
            DeviceActionType.OPEN_QUICK_SETTINGS,
            DeviceActionType.SCROLL_DOWN,
            DeviceActionType.SCROLL_UP,
            DeviceActionType.TAP_TEXT,
            DeviceActionType.TYPE_TEXT,
            DeviceActionType.READ_SCREEN -> executeAccessibilityAction(command, profile)
            DeviceActionType.NONE -> DeviceActionResult(false, "")
        }
    }

    private fun executeAccessibilityAction(
        command: DeviceActionCommand,
        profile: UserProfile
    ): DeviceActionResult {
        if (command.type == DeviceActionType.READ_SCREEN && !profile.screenReadingEnabled) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "Screen reading is off. Enable it in the menu and grant Accessibility permission.",
                requiredPermission = RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL
            )
        }
        if (command.type != DeviceActionType.READ_SCREEN && !profile.screenControlEnabled) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "Screen control is off. Enable it in the menu and allow Accessibility permission.",
                requiredPermission = RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL
            )
        }

        val service = BhavnaAccessibilityService.currentInstance()
        if (service == null || !BhavnaAccessibilityService.isAccessibilityEnabled(context)) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "Accessibility permission is required to control or read your screen. Please enable Bhavna in Accessibility settings.",
                requiredPermission = RequiredSystemPermission.ACCESSIBILITY_SCREEN_CONTROL
            )
        }

        return when (command.type) {
            DeviceActionType.NAVIGATE_BACK -> {
                val ok = service.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_BACK)
                DeviceActionResult(ok, if (ok) "Navigated back." else "Could not perform Back navigation.")
            }
            DeviceActionType.NAVIGATE_HOME -> {
                val ok = service.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_HOME)
                DeviceActionResult(ok, if (ok) "Went to Home screen." else "Could not navigate to Home screen.")
            }
            DeviceActionType.OPEN_RECENTS -> {
                val ok = service.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_RECENTS)
                DeviceActionResult(ok, if (ok) "Opened recent apps." else "Could not open recent apps.")
            }
            DeviceActionType.OPEN_NOTIFICATIONS -> {
                val ok = service.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                DeviceActionResult(ok, if (ok) "Opened notifications shade." else "Could not open notifications shade.")
            }
            DeviceActionType.OPEN_QUICK_SETTINGS -> {
                val ok = service.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                DeviceActionResult(ok, if (ok) "Opened Quick Settings." else "Could not open Quick Settings.")
            }
            DeviceActionType.SCROLL_DOWN -> service.scrollScreen(forward = true).fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Scroll failed.") }
            )
            DeviceActionType.SCROLL_UP -> service.scrollScreen(forward = false).fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Scroll failed.") }
            )
            DeviceActionType.TAP_TEXT -> service.tapByText(command.target).fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Tap failed.") }
            )
            DeviceActionType.TYPE_TEXT -> service.typeIntoFocusedField(command.target).fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Could not type into field.") }
            )
            DeviceActionType.READ_SCREEN -> service.readVisibleScreenSummary().fold(
                onSuccess = { summary -> DeviceActionResult(true, "Screen text: $summary") },
                onFailure = { DeviceActionResult(false, it.message ?: "Could not read current screen.") }
            )
            else -> DeviceActionResult(false, "Unsupported screen action.")
        }
    }

    private fun readNotifications(profile: UserProfile): DeviceActionResult {
        if (!profile.notificationAccessEnabled ||
            !BhavnaNotificationListenerService.isNotificationAccessEnabled(context)
        ) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "Notification access permission is required to read your notifications.",
                requiredPermission = RequiredSystemPermission.NOTIFICATION_ACCESS
            )
        }
        val listener = BhavnaNotificationListenerService.currentInstance()
            ?: return DeviceActionResult(
                executed = false,
                statusMessage = "Notification service is not active yet. Please re-enable Bhavna in Notification Access settings.",
                requiredPermission = RequiredSystemPermission.NOTIFICATION_ACCESS
            )
        val items = listener.readRecentSummary()
        return if (items.isEmpty()) {
            DeviceActionResult(true, "You have no active notifications right now.")
        } else {
            DeviceActionResult(true, "Recent notifications: ${items.joinToString("; ")}")
        }
    }

    fun openAppByName(rawQuery: String): DeviceActionResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return DeviceActionResult(false, "Please tell me which app you want to open.")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val normalizedQuery = normalizeAppToken(query)
        val aliasKeywords = APP_ALIASES[normalizedQuery] ?: listOf(normalizedQuery)

        val exactOrStarts = apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm)?.toString().orEmpty()
            val normLabel = normalizeAppToken(label)
            val normPkg = normalizeAppToken(resolveInfo.activityInfo.packageName)
            normLabel == normalizedQuery ||
                aliasKeywords.any { kw -> normLabel == kw || normLabel.startsWith(kw) } ||
                aliasKeywords.any { kw -> normPkg.endsWith(kw) }
        }

        val partial = exactOrStarts ?: apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(pm)?.toString().orEmpty()
            val normLabel = normalizeAppToken(label)
            val normPkg = normalizeAppToken(resolveInfo.activityInfo.packageName)
            normLabel.contains(normalizedQuery) ||
                aliasKeywords.any { kw -> normLabel.contains(kw) || normPkg.contains(kw) }
        }

        if (partial == null) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "I couldn't find an installed app named '$query' on your phone."
            )
        }

        val launchIntent = pm.getLaunchIntentForPackage(partial.activityInfo.packageName)
            ?: return DeviceActionResult(
                executed = false,
                statusMessage = "Unable to launch '${partial.loadLabel(pm)}'."
            )

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            val appLabel = partial.loadLabel(pm)?.toString().orEmpty().ifBlank { query }
            DeviceActionResult(true, "Opened $appLabel.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching ${partial.activityInfo.packageName}", e)
            DeviceActionResult(false, "Failed to open '$query': ${e.localizedMessage ?: "unknown error"}.")
        }
    }

    private fun setFlashlight(enable: Boolean): DeviceActionResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return DeviceActionResult(false, "No camera flashlight hardware found on this device.")

            cameraManager.setTorchMode(cameraId, enable)
            torchEnabled = enable
            DeviceActionResult(true, if (enable) "Flashlight turned on." else "Flashlight turned off.")
        } catch (e: Exception) {
            Log.e(TAG, "Flashlight toggle failed", e)
            DeviceActionResult(false, "Could not control flashlight: ${e.localizedMessage ?: "error"}.")
        }
    }

    private fun adjustVolume(direction: Int, successMsg: String): DeviceActionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            DeviceActionResult(true, successMsg)
        } catch (e: Exception) {
            Log.e(TAG, "Volume adjust failed", e)
            DeviceActionResult(false, "Could not change volume: ${e.localizedMessage ?: "error"}.")
        }
    }

    private fun openSettings(primaryAction: String, fallbackAction: String, label: String): DeviceActionResult {
        return try {
            val intent = Intent(primaryAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            DeviceActionResult(true, "Opened $label.")
        } catch (_: Exception) {
            try {
                val fallback = Intent(fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                DeviceActionResult(true, "Opened $label.")
            } catch (e: Exception) {
                DeviceActionResult(false, "Could not open $label on this device.")
            }
        }
    }

    private fun normalizeAppToken(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]"), "")

    companion object {
        private val APP_ALIASES = mapOf(
            "youtube" to listOf("youtube"),
            "whatsapp" to listOf("whatsapp"),
            "chrome" to listOf("chrome", "browser"),
            "camera" to listOf("camera"),
            "settings" to listOf("settings", "setting"),
            "maps" to listOf("maps", "googlemaps"),
            "calculator" to listOf("calculator", "calc"),
            "photos" to listOf("photos", "gallery", "album"),
            "gallery" to listOf("gallery", "photos", "album"),
            "clock" to listOf("clock", "alarm"),
            "alarm" to listOf("clock", "alarm"),
            "playstore" to listOf("playstore", "googleplay"),
            "gmail" to listOf("gmail", "mail"),
            "phone" to listOf("phone", "dialer", "contacts"),
            "dialer" to listOf("phone", "dialer"),
            "messages" to listOf("messages", "messaging", "sms"),
            "calendar" to listOf("calendar"),
            "files" to listOf("files", "filemanager")
        )
    }
}
