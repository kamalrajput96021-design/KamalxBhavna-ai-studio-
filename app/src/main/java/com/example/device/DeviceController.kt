package com.example.device

import android.accessibilityservice.AccessibilityService
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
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
            DeviceActionType.VOLUME_MAX -> setVolumeMax()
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
            DeviceActionType.OPEN_SOUND_SETTINGS -> openSettings(
                primaryAction = Settings.ACTION_SOUND_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                label = "Sound settings"
            )
            DeviceActionType.OPEN_SETTINGS -> openSettings(
                primaryAction = Settings.ACTION_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                label = "Device Settings"
            )
            DeviceActionType.READ_NOTIFICATIONS -> readNotifications()
            DeviceActionType.WEB_SEARCH -> performWebSearch(command.target)
            DeviceActionType.YOUTUBE_SEARCH -> performYouTubeSearch(command.target)
            DeviceActionType.DIAL_NUMBER -> dialNumberOrOpenDialer(command.target)
            DeviceActionType.SET_ALARM -> setAlarm(command.target)
            DeviceActionType.SET_TIMER -> setTimer(command.target)
            DeviceActionType.MEDIA_PLAY_PAUSE -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled media playback.")
            DeviceActionType.MEDIA_NEXT -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to next track.")
            DeviceActionType.MEDIA_PREVIOUS -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Went to previous track.")
            DeviceActionType.NAVIGATE_BACK,
            DeviceActionType.NAVIGATE_HOME,
            DeviceActionType.OPEN_RECENTS,
            DeviceActionType.OPEN_NOTIFICATIONS,
            DeviceActionType.OPEN_QUICK_SETTINGS,
            DeviceActionType.SCROLL_DOWN,
            DeviceActionType.SCROLL_UP,
            DeviceActionType.TAP_TEXT,
            DeviceActionType.TYPE_TEXT,
            DeviceActionType.READ_SCREEN,
            DeviceActionType.TAKE_SCREENSHOT,
            DeviceActionType.LOCK_SCREEN -> executeAccessibilityAction(command)
            DeviceActionType.NONE -> DeviceActionResult(false, "")
        }
    }

    private fun executeAccessibilityAction(command: DeviceActionCommand): DeviceActionResult {
        val service = BhavnaAccessibilityService.currentInstance()
        if (service == null || !BhavnaAccessibilityService.isAccessibilityEnabled(context)) {
            return DeviceActionResult(
                executed = false,
                statusMessage = "Accessibility permission is needed for screen control. Please allow Bhavna in Accessibility settings.",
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
            DeviceActionType.TAKE_SCREENSHOT -> service.takeScreenshotAction().fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Screenshot failed.") }
            )
            DeviceActionType.LOCK_SCREEN -> service.lockScreenAction().fold(
                onSuccess = { DeviceActionResult(true, it) },
                onFailure = { DeviceActionResult(false, it.message ?: "Lock screen failed.") }
            )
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

    private fun readNotifications(): DeviceActionResult {
        if (!BhavnaNotificationListenerService.isNotificationAccessEnabled(context)) {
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

    private fun performWebSearch(rawQuery: String): DeviceActionResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return openAppByName("Chrome")
        }
        val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val browserFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(webSearchIntent)
            DeviceActionResult(true, "Searching Google for '$query'.")
        } catch (_: Exception) {
            try {
                context.startActivity(browserFallback)
                DeviceActionResult(true, "Searching Google for '$query'.")
            } catch (e: Exception) {
                Log.e(TAG, "Web search failed", e)
                DeviceActionResult(false, "Could not launch web search.")
            }
        }
    }

    private fun performYouTubeSearch(rawQuery: String): DeviceActionResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return openAppByName("YouTube")
        }
        val appSearch = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val webFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(appSearch)
            DeviceActionResult(true, "Searching YouTube for '$query'.")
        } catch (_: Exception) {
            try {
                context.startActivity(webFallback)
                DeviceActionResult(true, "Opened YouTube search for '$query'.")
            } catch (e: Exception) {
                Log.e(TAG, "YouTube search failed", e)
                DeviceActionResult(false, "Could not open YouTube search.")
            }
        }
    }

    private fun dialNumberOrOpenDialer(rawTarget: String): DeviceActionResult {
        val target = rawTarget.trim()
        val digits = target.replace(Regex("[^+0-9*#]"), "")
        return try {
            if (digits.length >= 3) {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dialIntent)
                DeviceActionResult(true, "Opening Phone dialer for $digits. Tap Call to confirm.")
            } else {
                val dialIntent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dialIntent)
                val promptTarget = if (target.isNotBlank()) " Select $target and tap Call to confirm." else " Tap Call to confirm."
                DeviceActionResult(true, "Opened Phone dialer.$promptTarget")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed opening dialer", e)
            DeviceActionResult(false, "Could not open phone dialer on this device.")
        }
    }

    private fun setAlarm(rawTarget: String): DeviceActionResult {
        val parts = rawTarget.split("|", limit = 2)
        val timePart = parts.getOrNull(0)?.trim().orEmpty()
        val label = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Bhavna Alarm" }
        val hm = timePart.split(":")
        val hour = hm.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = hm.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            DeviceActionResult(true, String.format("Alarm set for %02d:%02d.", hour, minute))
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting alarm", e)
            DeviceActionResult(false, "No Clock app available to set an alarm.")
        }
    }

    private fun setTimer(rawTarget: String): DeviceActionResult {
        val parts = rawTarget.split("|", limit = 2)
        val seconds = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 60
        val label = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Bhavna Timer" }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            DeviceActionResult(true, "Timer set for $seconds seconds.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting timer", e)
            DeviceActionResult(false, "No Clock app available to set a timer.")
        }
    }

    private fun dispatchMediaKey(keyCode: Int, successMsg: String): DeviceActionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            DeviceActionResult(true, successMsg)
        } catch (e: Exception) {
            Log.e(TAG, "Media key dispatch failed", e)
            DeviceActionResult(false, "Could not control media playback.")
        }
    }

    fun openAppByName(rawQuery: String): DeviceActionResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return DeviceActionResult(false, "Please tell me which app you want to open.")
        }

        val mappedHindi = HINDI_APP_MAP[query.lowercase()] ?: query
        val normalizedQuery = normalizeAppToken(mappedHindi)
        if (normalizedQuery == "settings" || normalizedQuery == "setting") {
            return openSettings(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS, "Device Settings")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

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
            return trySystemAppFallback(normalizedQuery, query)
                ?: DeviceActionResult(
                    executed = false,
                    statusMessage = "I couldn't find an installed app named '$query' on your phone."
                )
        }

        val launchIntent = pm.getLaunchIntentForPackage(partial.activityInfo.packageName)
            ?: return trySystemAppFallback(normalizedQuery, query)
                ?: DeviceActionResult(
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

    private fun trySystemAppFallback(normalizedQuery: String, originalQuery: String): DeviceActionResult? {
        val fallbackSpec: Pair<Intent, String>? = when (normalizedQuery) {
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) to "Camera"
            "gallery", "photos" -> Intent(Intent.ACTION_VIEW).apply {
                type = "image/*"
            } to "Gallery"
            "chrome", "browser" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")) to "Browser"
            "youtube", "yt" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")) to "YouTube"
            "phone", "dialer", "call" -> Intent(Intent.ACTION_DIAL) to "Phone dialer"
            else -> null
        }
        val (intent, label) = fallbackSpec ?: return null
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            DeviceActionResult(true, "Opened $label.")
        } catch (e: Exception) {
            Log.w(TAG, "System fallback failed for $originalQuery", e)
            null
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

    private fun setVolumeMax(): DeviceActionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
            DeviceActionResult(true, "Media volume set to maximum.")
        } catch (e: Exception) {
            Log.e(TAG, "Max volume failed", e)
            DeviceActionResult(false, "Could not change volume.")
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
        private val HINDI_APP_MAP = mapOf(
            "यूट्यूब" to "youtube",
            "क्रोम" to "chrome",
            "गैलरी" to "gallery",
            "फोटो" to "photos",
            "कैमरा" to "camera",
            "सेटिंग" to "settings",
            "सेटिंग्स" to "settings",
            "फोन" to "phone",
            "डायलर" to "dialer",
            "कैलकुलेटर" to "calculator",
            "व्हाट्सएप" to "whatsapp",
            "इंस्टाग्राम" to "instagram",
            "मैप्स" to "maps"
        )

        private val APP_ALIASES = mapOf(
            "youtube" to listOf("youtube"),
            "yt" to listOf("youtube"),
            "whatsapp" to listOf("whatsapp"),
            "wa" to listOf("whatsapp"),
            "instagram" to listOf("instagram"),
            "insta" to listOf("instagram"),
            "facebook" to listOf("facebook"),
            "fb" to listOf("facebook"),
            "chrome" to listOf("chrome", "browser"),
            "google" to listOf("google", "chrome"),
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
            "call" to listOf("phone", "dialer"),
            "messages" to listOf("messages", "messaging", "sms"),
            "sms" to listOf("messages", "messaging", "sms"),
            "calendar" to listOf("calendar"),
            "files" to listOf("files", "filemanager"),
            "spotify" to listOf("spotify"),
            "telegram" to listOf("telegram"),
            "snapchat" to listOf("snapchat"),
            "paytm" to listOf("paytm"),
            "phonepe" to listOf("phonepe"),
            "gpay" to listOf("gpay", "googlepay", "paisa")
        )
    }
}
