package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import com.example.R
import com.example.model.AssistantState
import com.example.ui.theme.OrbColorTheme
import kotlin.math.abs
import kotlin.math.min

private const val TAG = "FloatingPanelManager"

class FloatingPanelManager(
    private val context: Context,
    private val onToggleMute: () -> Unit,
    private val onStopService: () -> Unit,
    private val onClosePanel: () -> Unit,
    private val onOpenApp: () -> Unit,
    private val onPositionChanged: (Int, Int) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    // Overlay 1: Compact circular draggable app-icon bubble (44dp normal, 36dp minimized)
    private var rootContainer: FrameLayout? = null
    private var orbButtonFrame: FrameLayout? = null
    private var appIconView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // Overlay 2: Horizontally & vertically centered floating action panel in the middle of the display
    private var expandedBackdrop: FrameLayout? = null
    private var expandedCard: LinearLayout? = null
    private var statusBadgeView: TextView? = null
    private var muteMenuButton: TextView? = null
    private var minimizeMenuButton: TextView? = null

    private var isMenuExpanded = false
    private var isMinimized = false
    private var isAnimatingOut = false
    private var latestTheme = OrbColorTheme.EMERALD_PULSE
    private var latestState: AssistantState = AssistantState.Idle
    private var latestMuted = false
    private var latestContinuous = false

    val isShowing: Boolean
        get() = rootContainer != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(
        theme: OrbColorTheme,
        assistantState: AssistantState,
        muted: Boolean,
        continuousListening: Boolean,
        savedPosition: Pair<Int, Int>? = null
    ): Boolean {
        if (!BhavnaServiceBridge.canDrawOverlays(context)) {
            Log.w(TAG, "Cannot show floating panel without SYSTEM_ALERT_WINDOW permission")
            return false
        }
        if (rootContainer != null) {
            update(theme, assistantState, muted, continuousListening)
            return true
        }

        return try {
            val density = context.resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density).toInt()
            val screenWidth = context.resources.displayMetrics.widthPixels
            val screenHeight = context.resources.displayMetrics.heightPixels

            val orbSizePx = dp(ORB_NORMAL_DP)
            val defaultX = (screenWidth - orbSizePx - dp(16)).coerceAtLeast(dp(12))
            val defaultY = (screenHeight / 3).coerceIn(dp(72), screenHeight - orbSizePx - dp(96))
            val startX = (savedPosition?.first ?: defaultX).coerceIn(0, (screenWidth - orbSizePx).coerceAtLeast(0))
            val startY = (savedPosition?.second ?: defaultY).coerceIn(dp(24), (screenHeight - orbSizePx - dp(48)).coerceAtLeast(dp(24)))

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = startX
                y = startY
            }

            val container = FrameLayout(context)

            val circleFrame = FrameLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(orbSizePx, orbSizePx)
                elevation = dp(10).toFloat()
                isClickable = true
                isFocusable = true
                contentDescription = "Kamal X Bhavna floating assistant. Tap or long press for controls."
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }

            val iconView = ImageView(context).apply {
                val iconPad = dp(4)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                ).apply {
                    setMargins(iconPad, iconPad, iconPad, iconPad)
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(R.mipmap.ic_launcher_round)
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }
            circleFrame.addView(iconView)
            container.addView(circleFrame)

            orbButtonFrame = circleFrame
            appIconView = iconView

            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
            val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong().coerceAtLeast(380L)
            var initialX = 0
            var initialY = 0
            var downRawX = 0f
            var downRawY = 0f
            var isDragging = false
            var longPressTriggered = false

            val longPressRunnable = Runnable {
                if (!isDragging && rootContainer != null) {
                    longPressTriggered = true
                    circleFrame.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    toggleCenteredMenu()
                }
            }

            circleFrame.setOnTouchListener { view, event ->
                val lp = layoutParams ?: return@setOnTouchListener false
                val curMetrics = context.resources.displayMetrics
                val curWidth = curMetrics.widthPixels
                val curHeight = curMetrics.heightPixels

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = lp.x
                        initialY = lp.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        isDragging = false
                        longPressTriggered = false
                        view.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90L).start()
                        mainHandler.removeCallbacks(longPressRunnable)
                        mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                            isDragging = true
                            mainHandler.removeCallbacks(longPressRunnable)
                            if (isMenuExpanded) {
                                collapseMenu()
                            }
                        }
                        if (isDragging) {
                            val currentSize = if (isMinimized) dp(ORB_MIN_DP) else dp(ORB_NORMAL_DP)
                            val maxX = (curWidth - currentSize).coerceAtLeast(0)
                            val maxY = (curHeight - currentSize - dp(24)).coerceAtLeast(dp(24))
                            lp.x = (initialX + dx).coerceIn(0, maxX)
                            lp.y = (initialY + dy).coerceIn(dp(24), maxY)
                            try {
                                windowManager.updateViewLayout(container, lp)
                            } catch (_: Exception) {
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        view.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setInterpolator(OvershootInterpolator(1.4f))
                            .setDuration(150L)
                            .start()

                        if (isDragging) {
                            onPositionChanged(lp.x, lp.y)
                        } else if (!longPressTriggered) {
                            if (isMinimized) {
                                isMinimized = false
                                applyOrbSizeAndTheme()
                            }
                            toggleCenteredMenu()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        view.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                        true
                    }
                    else -> false
                }
            }

            rootContainer = container
            layoutParams = params
            windowManager.addView(container, params)
            container.alpha = 0f
            container.scaleX = 0.65f
            container.scaleY = 0.65f
            container.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setInterpolator(OvershootInterpolator(1.25f))
                .setDuration(220L)
                .start()

            update(theme, assistantState, muted, continuousListening)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to display floating circular icon", e)
            rootContainer = null
            layoutParams = null
            false
        }
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun toggleCenteredMenu() {
        if (isMenuExpanded) {
            collapseMenu()
        } else {
            expandCenteredMenu()
        }
    }

    private fun expandCenteredMenu() {
        if (expandedBackdrop != null && !isAnimatingOut) {
            isMenuExpanded = true
            applyExpandedCardTheme()
            return
        }
        removeExpandedOverlayImmediate()

        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        val screenWidth = context.resources.displayMetrics.widthPixels

        val backdrop = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            isClickable = true
            isFocusable = true
            setOnClickListener { collapseMenu() }
        }

        val cardWidth = min(screenWidth - dp(32), dp(348)).coerceAtLeast(dp(250))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(16), dp(16), dp(16))
            elevation = dp(16).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                cardWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            // Intercept clicks on card so outside backdrop click only closes when clicking outside
            setOnClickListener { }
        }

        // Header row: App icon + Title + Live status pill
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerIcon = ImageView(context).apply {
            val size = dp(28)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dp(10)
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(R.mipmap.ic_launcher_round)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }

        val titleView = TextView(context).apply {
            text = "Kamal X Bhavna"
            setTextColor(Color.parseColor("#F4F8F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val statusView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        headerRow.addView(headerIcon)
        headerRow.addView(titleView)
        headerRow.addView(statusView)
        card.addView(headerRow)

        val spacerTop = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(14)
            )
        }
        card.addView(spacerTop)

        // Primary action: Open app
        val openBtn = createPanelButton(
            label = "Open Kamal X Bhavna",
            bgColor = Color.parseColor("#382CE69B"),
            textColor = Color.parseColor("#E8FFF5"),
            dp = ::dp,
            minHeightDp = 46
        ) {
            collapseMenu()
            onOpenApp()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        card.addView(openBtn)

        val spacerMid = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(10)
            )
        }
        card.addView(spacerMid)

        // Secondary action grid (2 rows x 2 buttons for guaranteed responsive fit on all screens)
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val muteBtn = createPanelButton(
            label = if (latestMuted) "Unmute" else "Mute",
            bgColor = Color.parseColor("#24FFFFFF"),
            textColor = Color.parseColor("#F4F8F6"),
            dp = ::dp,
            minHeightDp = 44
        ) {
            onToggleMute()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val minBtn = createPanelButton(
            label = if (isMinimized) "Full Icon" else "Minimize",
            bgColor = Color.parseColor("#24FFFFFF"),
            textColor = Color.parseColor("#F4F8F6"),
            dp = ::dp,
            minHeightDp = 44
        ) {
            toggleMinimize()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row1.addView(muteBtn)
        row1.addView(minBtn)
        card.addView(row1)

        val spacerBottom = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(8)
            )
        }
        card.addView(spacerBottom)

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val stopBtn = createPanelButton(
            label = "Stop Service",
            bgColor = Color.parseColor("#44FF6B6B"),
            textColor = Color.parseColor("#FFDADA"),
            dp = ::dp,
            minHeightDp = 44
        ) {
            collapseMenu()
            onStopService()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val closeBtn = createPanelButton(
            label = "Close Panel",
            bgColor = Color.parseColor("#24FFFFFF"),
            textColor = Color.parseColor("#D5E2DC"),
            dp = ::dp,
            minHeightDp = 44
        ) {
            collapseMenu()
            onClosePanel()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row2.addView(stopBtn)
        row2.addView(closeBtn)
        card.addView(row2)

        backdrop.addView(card)

        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            x = 0
            y = 0
        }

        try {
            expandedBackdrop = backdrop
            expandedCard = card
            statusBadgeView = statusView
            muteMenuButton = muteBtn
            minimizeMenuButton = minBtn
            isMenuExpanded = true
            isAnimatingOut = false
            applyExpandedCardTheme()

            windowManager.addView(backdrop, panelParams)

            backdrop.alpha = 0f
            backdrop.animate().alpha(1f).setDuration(160L).start()

            card.alpha = 0f
            card.scaleX = 0.86f
            card.scaleY = 0.86f
            card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setInterpolator(OvershootInterpolator(1.12f))
                .setDuration(200L)
                .start()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to display centered floating action panel", e)
            removeExpandedOverlayImmediate()
        }
    }

    private fun createPanelButton(
        label: String,
        bgColor: Int,
        textColor: Int,
        dp: (Int) -> Int,
        minHeightDp: Int,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        minimumHeight = dp(minHeightDp)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isClickable = true
        isFocusable = true
        contentDescription = label
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(bgColor)
        }
        setOnClickListener { onClick() }
    }

    private fun collapseMenu() {
        isMenuExpanded = false
        val backdrop = expandedBackdrop ?: return
        val card = expandedCard
        if (isAnimatingOut) return
        isAnimatingOut = true

        backdrop.animate()
            .alpha(0f)
            .setDuration(140L)
            .setInterpolator(AccelerateInterpolator())
            .start()

        if (card != null) {
            card.animate()
                .alpha(0f)
                .scaleX(0.88f)
                .scaleY(0.88f)
                .setDuration(140L)
                .withEndAction {
                    removeExpandedOverlayImmediate()
                }
                .start()
        } else {
            removeExpandedOverlayImmediate()
        }
    }

    private fun removeExpandedOverlayImmediate() {
        isAnimatingOut = false
        isMenuExpanded = false
        val backdrop = expandedBackdrop
        expandedBackdrop = null
        expandedCard = null
        statusBadgeView = null
        muteMenuButton = null
        minimizeMenuButton = null
        if (backdrop != null) {
            try {
                windowManager.removeViewImmediate(backdrop)
            } catch (_: Exception) {
            }
        }
    }

    private fun toggleMinimize() {
        isMinimized = !isMinimized
        collapseMenu()
        applyOrbSizeAndTheme()
    }

    fun update(
        theme: OrbColorTheme,
        assistantState: AssistantState,
        muted: Boolean,
        continuousListening: Boolean
    ) {
        latestTheme = theme
        latestState = assistantState
        latestMuted = muted
        latestContinuous = continuousListening
        if (rootContainer == null) return
        applyOrbSizeAndTheme()
        if (expandedCard != null) {
            applyExpandedCardTheme()
        }
    }

    private fun applyOrbSizeAndTheme() {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        val circleFrame = orbButtonFrame ?: return
        val targetSize = if (isMinimized) dp(ORB_MIN_DP) else dp(ORB_NORMAL_DP)
        val lp = circleFrame.layoutParams
        if (lp.width != targetSize || lp.height != targetSize) {
            lp.width = targetSize
            lp.height = targetSize
            circleFrame.layoutParams = lp
        }
        circleFrame.alpha = if (isMinimized) 0.65f else 0.96f

        val accentArgb = latestTheme.accent.toArgb()
        val glowArgb = latestTheme.primaryGlow.toArgb()
        val ringColor = when {
            latestState is AssistantState.Error -> Color.parseColor("#FF6B6B")
            latestState is AssistantState.Listening || latestContinuous -> glowArgb
            latestState is AssistantState.Thinking ||
                latestState is AssistantState.Streaming ||
                latestState is AssistantState.Speaking -> accentArgb
            else -> Color.parseColor("#75FFFFFF")
        }
        val strokeWidth = if (
            latestState is AssistantState.Listening ||
            latestState is AssistantState.Speaking ||
            latestContinuous
        ) dp(2).coerceAtLeast(2) else dp(1).coerceAtLeast(1)

        circleFrame.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#D90D1411"))
            setStroke(strokeWidth, ringColor)
        }
    }

    private fun applyExpandedCardTheme() {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        val card = expandedCard ?: return
        val glowArgb = latestTheme.primaryGlow.toArgb()

        card.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor("#F0101815"))
            setStroke(dp(1).coerceAtLeast(1), glowArgb)
        }

        val statusLabel = when {
            latestMuted -> "Muted"
            latestState is AssistantState.Listening -> "Listening"
            latestState is AssistantState.Thinking -> "Thinking"
            latestState is AssistantState.Streaming -> "Replying"
            latestState is AssistantState.Speaking -> "Speaking"
            latestState is AssistantState.Error -> "Error"
            latestContinuous -> "Live"
            else -> "Ready"
        }
        statusBadgeView?.apply {
            text = statusLabel
            setTextColor(if (latestState is AssistantState.Error) Color.parseColor("#FFDADA") else glowArgb)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(
                    if (latestState is AssistantState.Error) Color.parseColor("#44FF6B6B")
                    else Color.parseColor("#24FFFFFF")
                )
            }
        }

        muteMenuButton?.apply {
            text = if (latestMuted) "Unmute" else "Mute"
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(if (latestMuted) Color.parseColor("#55F59E0B") else Color.parseColor("#24FFFFFF"))
            }
        }
        minimizeMenuButton?.text = if (isMinimized) "Full Icon" else "Minimize"
    }

    fun hide() {
        mainHandler.removeCallbacksAndMessages(null)
        removeExpandedOverlayImmediate()
        val view = rootContainer ?: return
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing floating panel", e)
        } finally {
            rootContainer = null
            orbButtonFrame = null
            appIconView = null
            layoutParams = null
            isMenuExpanded = false
            isMinimized = false
        }
    }

    companion object {
        private const val ORB_NORMAL_DP = 44
        private const val ORB_MIN_DP = 36
    }
}
