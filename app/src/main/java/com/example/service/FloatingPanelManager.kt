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

    private var rootContainer: LinearLayout? = null
    private var orbButtonFrame: FrameLayout? = null
    private var appIconView: ImageView? = null
    private var quickMenuRow: LinearLayout? = null
    private var muteMenuButton: TextView? = null
    private var minimizeMenuButton: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isMenuExpanded = false
    private var isMinimized = false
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

            val orbSizePx = dp(52)
            val defaultX = (screenWidth - orbSizePx - dp(16)).coerceAtLeast(dp(12))
            val defaultY = (screenHeight / 3).coerceIn(dp(72), screenHeight - orbSizePx - dp(96))
            val startX = (savedPosition?.first ?: defaultX).coerceIn(0, (screenWidth - orbSizePx).coerceAtLeast(0))
            val startY = (savedPosition?.second ?: defaultY).coerceIn(dp(24), (screenHeight - orbSizePx - dp(48)).coerceAtLeast(dp(24)))

            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = startX
                y = startY
            }

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val circleFrame = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(orbSizePx, orbSizePx)
                elevation = dp(10).toFloat()
                isClickable = true
                isFocusable = true
                contentDescription = "Bhavna floating assistant. Tap to open, long press for controls."
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }

            val iconView = ImageView(context).apply {
                val iconPad = dp(6)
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

            val menuPill = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = View.GONE
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(24).toFloat()
                    setColor(Color.parseColor("#E60F1613"))
                    setStroke(dp(1), Color.parseColor("#38FFFFFF"))
                }
                elevation = dp(8).toFloat()
            }

            val openBtn = createCompactActionChip(
                label = "Open",
                bgColor = Color.parseColor("#382CE69B"),
                textColor = Color.parseColor("#D8FFF0"),
                dp = ::dp
            ) {
                collapseMenu()
                onOpenApp()
            }
            val muteBtn = createCompactActionChip(
                label = if (muted) "Unmute" else "Mute",
                bgColor = Color.parseColor("#24FFFFFF"),
                textColor = Color.parseColor("#F4F8F6"),
                dp = ::dp
            ) {
                onToggleMute()
            }
            val minBtn = createCompactActionChip(
                label = "Min",
                bgColor = Color.parseColor("#24FFFFFF"),
                textColor = Color.parseColor("#F4F8F6"),
                dp = ::dp
            ) {
                toggleMinimize()
            }
            val stopBtn = createCompactActionChip(
                label = "Stop",
                bgColor = Color.parseColor("#44FF6B6B"),
                textColor = Color.parseColor("#FFDADA"),
                dp = ::dp
            ) {
                collapseMenu()
                onStopService()
            }
            val closeBtn = createCompactActionChip(
                label = "Close",
                bgColor = Color.parseColor("#24FFFFFF"),
                textColor = Color.parseColor("#D5E2DC"),
                dp = ::dp
            ) {
                collapseMenu()
                onClosePanel()
            }

            listOf(openBtn, muteBtn, minBtn, stopBtn).forEach { chip ->
                (chip.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(5)
            }
            menuPill.addView(openBtn)
            menuPill.addView(muteBtn)
            menuPill.addView(minBtn)
            menuPill.addView(stopBtn)
            menuPill.addView(closeBtn)

            orbButtonFrame = circleFrame
            appIconView = iconView
            quickMenuRow = menuPill
            muteMenuButton = muteBtn
            minimizeMenuButton = minBtn

            // Initial child order based on screen side
            arrangeContainerOrder(container, circleFrame, menuPill, startX, screenWidth, ::dp)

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
                    toggleMenu(screenWidth, ::dp)
                }
            }

            circleFrame.setOnTouchListener { view, event ->
                val lp = layoutParams ?: return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = lp.x
                        initialY = lp.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        isDragging = false
                        longPressTriggered = false
                        view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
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
                            val currentSize = if (isMinimized) dp(38) else orbSizePx
                            val maxX = (screenWidth - currentSize).coerceAtLeast(0)
                            val maxY = (screenHeight - currentSize - dp(24)).coerceAtLeast(dp(24))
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
                            arrangeContainerOrder(container, circleFrame, menuPill, lp.x, screenWidth, ::dp)
                            onPositionChanged(lp.x, lp.y)
                        } else if (!longPressTriggered) {
                            if (isMinimized) {
                                isMinimized = false
                                applyOrbSizeAndTheme()
                            } else if (isMenuExpanded) {
                                collapseMenu()
                            } else {
                                onOpenApp()
                            }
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
            container.scaleX = 0.7f
            container.scaleY = 0.7f
            container.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setInterpolator(OvershootInterpolator(1.2f))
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

    private fun createCompactActionChip(
        label: String,
        bgColor: Int,
        textColor: Int,
        dp: (Int) -> Int,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        minimumHeight = dp(36)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        isClickable = true
        isFocusable = true
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(bgColor)
        }
        setOnClickListener { onClick() }
    }

    private fun arrangeContainerOrder(
        container: LinearLayout,
        circleFrame: FrameLayout,
        menuPill: LinearLayout,
        orbX: Int,
        screenWidth: Int,
        dp: (Int) -> Int
    ) {
        container.removeAllViews()
        val showMenuOnLeft = orbX > screenWidth / 2
        val menuParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            if (showMenuOnLeft) marginEnd = dp(8) else marginStart = dp(8)
        }
        menuPill.layoutParams = menuParams
        if (showMenuOnLeft) {
            container.addView(menuPill)
            container.addView(circleFrame)
        } else {
            container.addView(circleFrame)
            container.addView(menuPill)
        }
    }

    private fun toggleMenu(screenWidth: Int, dp: (Int) -> Int) {
        val container = rootContainer ?: return
        val circleFrame = orbButtonFrame ?: return
        val menuPill = quickMenuRow ?: return
        val lp = layoutParams ?: return
        isMenuExpanded = !isMenuExpanded
        if (isMenuExpanded) {
            if (isMinimized) {
                isMinimized = false
                applyOrbSizeAndTheme()
            }
            arrangeContainerOrder(container, circleFrame, menuPill, lp.x, screenWidth, dp)
            menuPill.visibility = View.VISIBLE
            menuPill.alpha = 0f
            menuPill.animate().alpha(1f).setDuration(160L).start()
        } else {
            menuPill.visibility = View.GONE
        }
        try {
            windowManager.updateViewLayout(container, lp)
        } catch (_: Exception) {
        }
    }

    private fun collapseMenu() {
        isMenuExpanded = false
        quickMenuRow?.visibility = View.GONE
        val container = rootContainer ?: return
        val lp = layoutParams ?: return
        try {
            windowManager.updateViewLayout(container, lp)
        } catch (_: Exception) {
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
    }

    private fun applyOrbSizeAndTheme() {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        val circleFrame = orbButtonFrame ?: return
        val targetSize = if (isMinimized) dp(38) else dp(52)
        val lp = circleFrame.layoutParams
        if (lp.width != targetSize || lp.height != targetSize) {
            lp.width = targetSize
            lp.height = targetSize
            circleFrame.layoutParams = lp
        }
        circleFrame.alpha = if (isMinimized) 0.60f else 0.96f

        val accentArgb = latestTheme.accent.toArgb()
        val glowArgb = latestTheme.primaryGlow.toArgb()
        val ringColor = when {
            latestState is AssistantState.Error -> Color.parseColor("#FF6B6B")
            latestState is AssistantState.Listening || latestContinuous -> glowArgb
            latestState is AssistantState.Thinking ||
                latestState is AssistantState.Streaming ||
                latestState is AssistantState.Speaking -> accentArgb
            else -> Color.parseColor("#70FFFFFF")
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

        muteMenuButton?.apply {
            text = if (latestMuted) "Unmute" else "Mute"
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(if (latestMuted) Color.parseColor("#55F59E0B") else Color.parseColor("#24FFFFFF"))
            }
        }
        minimizeMenuButton?.text = if (isMinimized) "Full" else "Min"
    }

    fun hide() {
        mainHandler.removeCallbacksAndMessages(null)
        val view = rootContainer ?: return
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing floating panel", e)
        } finally {
            rootContainer = null
            orbButtonFrame = null
            appIconView = null
            quickMenuRow = null
            muteMenuButton = null
            minimizeMenuButton = null
            layoutParams = null
            isMenuExpanded = false
            isMinimized = false
        }
    }
}
