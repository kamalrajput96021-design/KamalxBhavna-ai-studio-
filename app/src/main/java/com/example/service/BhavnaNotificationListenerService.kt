package com.example.service

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

class BhavnaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        liveInstance = this
    }

    override fun onListenerDisconnected() {
        if (liveInstance === this) {
            liveInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val isCallNotification = notification.category == Notification.CATEGORY_CALL ||
            DIALER_PACKAGES.any { pkg.contains(it, ignoreCase = true) }

        if (isCallNotification && BhavnaServiceBridge.callAssistantEnabled.value) {
            val extras = notification.extras
            val caller = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val callText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (caller.isNotBlank() && (callText.contains("incoming", ignoreCase = true) ||
                    notification.category == Notification.CATEGORY_CALL)
            ) {
                val now = System.currentTimeMillis()
                if (now - lastAnnouncedAtMs > 8_000L) {
                    lastAnnouncedAtMs = now
                    BhavnaServiceBridge.emitIncomingCallAnnouncement(caller)
                }
            }
        }
    }

    fun readRecentSummary(): List<String> {
        val list = try {
            activeNotifications.orEmpty().toList()
        } catch (_: Exception) {
            emptyList()
        }
        return list.asSequence()
            .filter { sbn ->
                val pkg = sbn.packageName.orEmpty()
                pkg != packageName &&
                    !sbn.isOngoing &&
                    SENSITIVE_PACKAGES.none { pkg.contains(it, ignoreCase = true) }
            }
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                when {
                    title.isNotBlank() && text.isNotBlank() -> "$title: $text"
                    title.isNotBlank() -> title
                    text.isNotBlank() -> text
                    else -> null
                }?.take(140)
            }
            .distinct()
            .take(6)
            .toList()
    }

    companion object {
        private val DIALER_PACKAGES = listOf(
            "dialer",
            "incallui",
            "com.android.phone",
            "com.android.server.telecom"
        )

        private val SENSITIVE_PACKAGES = listOf(
            "nbu.paisa",
            "phonepe",
            "paytm",
            "upiapp",
            "hdfc",
            "icici",
            "sbi.",
            "axis"
        )

        @Volatile
        private var liveInstance: BhavnaNotificationListenerService? = null

        @Volatile
        private var lastAnnouncedAtMs: Long = 0L

        fun currentInstance(): BhavnaNotificationListenerService? = liveInstance

        fun isNotificationAccessEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
