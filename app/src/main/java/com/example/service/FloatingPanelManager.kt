package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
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
    private val onOpenApp: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var statusDotView: View? = null
    private var statusTextView: TextView? = null
    private var muteButtonLayout: LinearLayout? = null
    private var muteIconView: ImageView? = null
    private var muteLabelView: TextView? = null

    val isShowing: Boolean
        get() = rootView != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(
        theme: OrbColorTheme,
        assistantState: AssistantState,
        muted: Boolean,
        continuousListening: Boolean
    ): Boolean {
        if (!BhavnaServiceBridge.canDrawOverlays(context)) {
            Log.w(TAG, "Cannot show floating panel without SYSTEM_ALERT_WINDOW permission")
            return false
        }
        if (rootView != null) {
            update(theme, assistantState, muted, continuousListening)
            return true
        }

        return try {
            val density = context.resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density).toInt()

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
                x = dp(20)
                y = dp(120)
            }

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(22).toFloat()
                    setColor(Color.parseColor("#EC111916"))
                    setStroke(dp(1), Color.parseColor("#38FFFFFF"))
                }
                elevation = dp(10).toFloat()
            }

            // Drag handle + status header
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(8))
            }

            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                    marginEnd = dp(8)
                }
            }
            statusDotView = dot

            val titleColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val titleLabel = TextView(context).apply {
                text = "Bhavna"
                setTextColor(Color.parseColor("#F5F9F7"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
            }
            val statusLabel = TextView(context).apply {
                setTextColor(Color.parseColor("#B6C5BE"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
            statusTextView = statusLabel

            titleColumn.addView(titleLabel)
            titleColumn.addView(statusLabel)
            headerRow.addView(dot)
            headerRow.addView(titleColumn)

            // Drag gesture attached to header
            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
            var initialX = 0
            var initialY = 0
            var touchStartX = 0f
            var touchStartY = 0f
            var isDragging = false

            headerRow.setOnTouchListener { _, event ->
                val lp = layoutParams ?: return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = lp.x
                        initialY = lp.y
                        touchStartX = event.rawX
                        touchStartY = event.rawY
                        isDragging = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchStartX).toInt()
                        val dy = (event.rawY - touchStartY).toInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            isDragging = true
                        }
                        if (isDragging) {
                            lp.x = initialX + dx
                            lp.y = initialY + dy
                            try {
                                windowManager.updateViewLayout(container, lp)
                            } catch (_: Exception) {
                            }
                        }
                        true
                    }
                    else -> false
                }
            }

            // Action row: Mute | Stop | Open App
            val actionsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val (muteLayout, muteIcon, muteLabel) = createActionButton(
                iconRes = android.R.drawable.ic_lock_silent_mode_off,
                label = "Mute",
                bgColor = Color.parseColor("#1FFFFFFF"),
                textColor = Color.parseColor("#F5F9F7"),
                dp = ::dp,
                onClick = onToggleMute
            )
            muteButtonLayout = muteLayout
            muteIconView = muteIcon
            muteLabelView = muteLabel

            val (stopLayout, _, _) = createActionButton(
                iconRes = android.R.drawable.ic_media_pause,
                label = "Stop",
                bgColor = Color.parseColor("#33FF6B6B"),
                textColor = Color.parseColor("#FFD2D2"),
                dp = ::dp,
                onClick = onStopService
            )

            val (openLayout, _, _) = createActionButton(
                iconRes = R.mipmap.ic_launcher_round,
                label = "Open",
                bgColor = Color.parseColor("#2A4BE0A8"),
                textColor = Color.parseColor("#E6FFF6"),
                dp = ::dp,
                tintIcon = false,
                onClick = onOpenApp
            )

            (muteLayout.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
            (stopLayout.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)

            actionsRow.addView(muteLayout)
            actionsRow.addView(stopLayout)
            actionsRow.addView(openLayout)

            container.addView(headerRow)
            container.addView(actionsRow)

            rootView = container
            layoutParams = params
            windowManager.addView(container, params)
            update(theme, assistantState, muted, continuousListening)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to display floating panel", e)
            rootView = null
            layoutParams = null
            false
        }
    }

    private fun createActionButton(
        iconRes: Int,
        label: String,
        bgColor: Int,
        textColor: Int,
        dp: (Int) -> Int,
        tintIcon: Boolean = true,
        onClick: () -> Unit
    ): Triple<LinearLayout, ImageView, TextView> {
        val button = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minimumWidth = dp(70)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = label
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(bgColor)
                setStroke(dp(1), Color.parseColor("#28FFFFFF"))
            }
            setOnClickListener { onClick() }
        }
        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            if (tintIcon) {
                setColorFilter(textColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply {
                marginEnd = dp(6)
            }
        }
        val textView = TextView(context).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
        }
        button.addView(icon)
        button.addView(textView)
        return Triple(button, icon, textView)
    }

    fun update(
        theme: OrbColorTheme,
        assistantState: AssistantState,
        muted: Boolean,
        continuousListening: Boolean
    ) {
        if (rootView == null) return
        val accentArgb = theme.accent.toArgb()
        val glowArgb = theme.primaryGlow.toArgb()
        val dotColor = when {
            assistantState is AssistantState.Error -> Color.parseColor("#FF6B6B")
            assistantState is AssistantState.Listening || continuousListening -> glowArgb
            assistantState is AssistantState.Thinking || assistantState is AssistantState.Streaming -> accentArgb
            else -> Color.parseColor("#8FA39B")
        }
        statusDotView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(dotColor)
        }

        statusTextView?.text = when (assistantState) {
            is AssistantState.Listening -> "Listening..."
            is AssistantState.Thinking -> "Thinking..."
            is AssistantState.Streaming -> "Replying..."
            is AssistantState.Speaking -> if (muted) "Muted" else "Speaking..."
            is AssistantState.Error -> "Mic paused"
            AssistantState.Idle -> when {
                muted && continuousListening -> "Listening (Muted)"
                continuousListening -> "Continuous ready"
                muted -> "Muted"
                else -> "Ready"
            }
        }

        val density = context.resources.displayMetrics.density
        val radius = (14 * density)
        val strokeWidth = (1 * density).toInt().coerceAtLeast(1)
        muteIconView?.setImageResource(
            if (muted) android.R.drawable.ic_lock_silent_mode
            else android.R.drawable.ic_lock_silent_mode_off
        )
        muteLabelView?.text = if (muted) "Unmute" else "Mute"
        muteButtonLayout?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(if (muted) Color.parseColor("#44F59E0B") else Color.parseColor("#1FFFFFFF"))
            setStroke(strokeWidth, Color.parseColor("#28FFFFFF"))
        }
    }

    fun hide() {
        val view = rootView ?: return
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing floating panel", e)
        } finally {
            rootView = null
            layoutParams = null
            statusDotView = null
            statusTextView = null
            muteButtonLayout = null
            muteIconView = null
            muteLabelView = null
        }
    }
}
