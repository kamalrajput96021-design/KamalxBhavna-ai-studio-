package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "BhavnaAccessibilitySvc"

class BhavnaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        liveInstance = this
        _isConnected.value = true
        Log.i(TAG, "Bhavna Accessibility Service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events handled on demand when user invokes screen reading or screen control.
    }

    override fun onInterrupt() {
        Log.w(TAG, "Bhavna Accessibility Service interrupted")
    }

    override fun onDestroy() {
        if (liveInstance === this) {
            liveInstance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    private fun resolveTargetRootWindow(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        val activePkg = active?.packageName?.toString()
        if (active != null && activePkg != packageName) {
            return active
        }
        val appWindowRoot = windows
            ?.asSequence()
            ?.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.sortedByDescending { it.layer }
            ?.mapNotNull { it.root }
            ?.firstOrNull { it.packageName?.toString() != packageName }
        return appWindowRoot ?: active
    }

    fun isProtectedPaymentPackage(pkgName: String?): Boolean {
        if (pkgName.isNullOrBlank()) return false
        val lower = pkgName.lowercase()
        return PROTECTED_PAYMENT_PREFIXES.any { lower.contains(it) }
    }

    fun currentPackageName(): String? = resolveTargetRootWindow()?.packageName?.toString()

    fun performGlobalNavigation(action: Int): Boolean {
        return try {
            performGlobalAction(action)
        } catch (e: Exception) {
            Log.e(TAG, "Global action $action failed", e)
            false
        }
    }

    fun takeScreenshotAction(): Result<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.failure(IllegalStateException("Voice screenshot requires Android 9 or newer."))
        }
        return if (performGlobalNavigation(GLOBAL_ACTION_TAKE_SCREENSHOT)) {
            Result.success("Taking screenshot.")
        } else {
            Result.failure(IllegalStateException("Could not take screenshot on this screen."))
        }
    }

    fun lockScreenAction(): Result<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.failure(IllegalStateException("Voice lock screen requires Android 9 or newer."))
        }
        return if (performGlobalNavigation(GLOBAL_ACTION_LOCK_SCREEN)) {
            Result.success("Screen locked.")
        } else {
            Result.failure(IllegalStateException("Could not lock the screen."))
        }
    }

    fun scrollScreen(forward: Boolean): Result<String> {
        val root = resolveTargetRootWindow()
            ?: return Result.failure(IllegalStateException("No active screen window found to scroll."))
        if (isProtectedPaymentPackage(root.packageName?.toString())) {
            return Result.failure(IllegalStateException("Payment and banking apps are protected from screen control."))
        }

        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD

        val scrollable = findFirstScrollable(root)
        if (scrollable != null && scrollable.performAction(action)) {
            return Result.success(if (forward) "Scrolled down." else "Scrolled up.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val metrics = resources.displayMetrics
            val centerX = metrics.widthPixels * 0.5f
            val startY = if (forward) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.28f
            val endY = if (forward) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.72f
            val path = Path().apply {
                moveTo(centerX, startY)
                lineTo(centerX, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
                .build()
            val dispatched = dispatchGesture(gesture, null, null)
            if (dispatched) {
                return Result.success(if (forward) "Scrolled down." else "Scrolled up.")
            }
        }
        return Result.failure(IllegalStateException("Could not scroll this screen."))
    }

    fun tapByText(query: String): Result<String> {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please specify what to tap on screen."))
        }
        val root = resolveTargetRootWindow()
            ?: return Result.failure(IllegalStateException("No active window available to inspect."))
        if (isProtectedPaymentPackage(root.packageName?.toString())) {
            return Result.failure(IllegalStateException("Payment and banking apps are protected from screen control."))
        }

        val candidates = root.findAccessibilityNodeInfosByText(clean).orEmpty()
        val matchedNode = candidates.firstOrNull { it.isVisibleToUser && !it.isPassword }
            ?: candidates.firstOrNull()
            ?: findNodeByTextOrDesc(root, clean)
            ?: return Result.failure(IllegalStateException("Could not find '$clean' on the current screen."))

        var clickable: AccessibilityNodeInfo? = matchedNode
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return Result.success("Tapped '$clean'.")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val bounds = Rect()
            matchedNode.getBoundsInScreen(bounds)
            if (!bounds.isEmpty && bounds.centerX() > 0 && bounds.centerY() > 0) {
                val path = Path().apply {
                    moveTo(bounds.centerX().toFloat(), bounds.centerY().toFloat())
                }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                    .build()
                if (dispatchGesture(gesture, null, null)) {
                    return Result.success("Tapped '$clean'.")
                }
            }
        }
        return Result.failure(IllegalStateException("Found '$clean', but it is not clickable."))
    }

    fun typeIntoFocusedField(text: String): Result<String> {
        val root = resolveTargetRootWindow()
            ?: return Result.failure(IllegalStateException("No active window available for typing."))
        if (isProtectedPaymentPackage(root.packageName?.toString())) {
            return Result.failure(IllegalStateException("Payment and banking apps are protected from screen control."))
        }

        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return Result.failure(IllegalStateException("No active text field found on screen."))

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            Result.success("Typed into the active field.")
        } else {
            Result.failure(IllegalStateException("The current text field did not accept text input."))
        }
    }

    fun readVisibleScreenSummary(): Result<String> {
        val root = resolveTargetRootWindow()
            ?: return Result.failure(IllegalStateException("No active screen content is visible right now."))
        val pkg = root.packageName?.toString()
        if (isProtectedPaymentPackage(pkg)) {
            return Result.failure(IllegalStateException("Payment and banking apps are always protected from screen reading."))
        }

        val collected = LinkedHashSet<String>()
        collectReadableText(root, collected)
        if (collected.isEmpty()) {
            return Result.failure(IllegalStateException("No readable text found on the current screen."))
        }
        val summary = collected.take(18).joinToString(" | ").take(900)
        return Result.success(summary)
    }

    private fun collectReadableText(node: AccessibilityNodeInfo?, out: MutableSet<String>) {
        if (node == null || out.size >= 18) return
        if (!node.isPassword && node.isVisibleToUser) {
            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (txt.isNotBlank() && txt.length <= 120) out.add(txt)
            else if (desc.isNotBlank() && desc.length <= 120) out.add(desc)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= 18) break
            collectReadableText(node.getChild(i), out)
        }
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            findFirstScrollable(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && !node.isPassword) return node
        for (i in 0 until node.childCount) {
            findFirstEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun findNodeByTextOrDesc(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && !node.isPassword) {
            val txt = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            if (txt.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            findNodeByTextOrDesc(node.getChild(i), query)?.let { return it }
        }
        return null
    }

    companion object {
        private val PROTECTED_PAYMENT_PREFIXES = listOf(
            "com.google.android.apps.nbu.paisa",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "com.dreamplug.androidapp",
            "com.mobikwik_new",
            "com.freecharge",
            "com.sbi.",
            "com.snapwork.hdfc",
            "com.csam.icici",
            "com.axis.mobile",
            "com.msf.kbank"
        )

        @Volatile
        private var liveInstance: BhavnaAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun currentInstance(): BhavnaAccessibilityService? = liveInstance

        fun isAccessibilityEnabled(context: Context): Boolean {
            if (liveInstance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(context, BhavnaAccessibilityService::class.java).flattenToString()
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }
}
