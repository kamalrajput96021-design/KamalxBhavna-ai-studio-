package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AssistantState
import com.example.ui.theme.OrbColorTheme
import com.example.ui.theme.TextPrimary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BhavnaOrb(
    theme: OrbColorTheme,
    assistantState: AssistantState,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 228.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_motion")

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val swirlAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (assistantState is AssistantState.Thinking) 3200 else 12000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "swirl"
    )

    val speakPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speak_pulse"
    )

    val primaryGlow by animateColorAsState(
        targetValue = theme.primaryGlow,
        animationSpec = tween(550),
        label = "primary_glow"
    )
    val secondaryGlow by animateColorAsState(
        targetValue = theme.secondaryGlow,
        animationSpec = tween(550),
        label = "secondary_glow"
    )
    val deepShadow by animateColorAsState(
        targetValue = theme.deepShadow,
        animationSpec = tween(550),
        label = "deep_shadow"
    )

    val reactiveBoost by animateFloatAsState(
        targetValue = when (assistantState) {
            is AssistantState.Listening -> 1.02f + audioLevel * 0.14f
            is AssistantState.Thinking -> 1.04f
            is AssistantState.Streaming, is AssistantState.Speaking -> 1.01f + speakPulse * 0.08f
            else -> breathe
        },
        animationSpec = spring(stiffness = 220f, dampingRatio = 0.7f),
        label = "reactive_boost"
    )

    Box(
        modifier = modifier
            .size(orbSize + 84.dp)
            .semantics {
                contentDescription = "Bhavna glowing orb. Tap to talk or stop."
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (orbSize.toPx() / 2f) * reactiveBoost

            // 1. Wide ambient aura behind the orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.42f),
                        secondaryGlow.copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.65f
                ),
                radius = baseRadius * 1.65f,
                center = center
            )

            // 2. Main 3D sphere gradient body
            val lightCenter = Offset(
                x = center.x - baseRadius * 0.28f,
                y = center.y - baseRadius * 0.30f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to primaryGlow.copy(alpha = 0.96f),
                        0.45f to secondaryGlow.copy(alpha = 0.92f),
                        0.82f to deepShadow.copy(alpha = 0.96f),
                        1.0f to deepShadow.copy(alpha = 0.85f)
                    ),
                    center = lightCenter,
                    radius = baseRadius * 1.48f
                ),
                radius = baseRadius,
                center = center
            )

            // 3. Rotating subtle caustic energy ring inside the sphere
            rotate(degrees = swirlAngle, pivot = center) {
                val causticCenter = Offset(
                    x = center.x + baseRadius * 0.16f,
                    y = center.y + baseRadius * 0.12f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = 0.34f),
                            Color.Transparent
                        ),
                        center = causticCenter,
                        radius = baseRadius * 0.85f
                    ),
                    radius = baseRadius * 0.92f,
                    center = center
                )
            }

            // 4. Outer glass rim highlight
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        primaryGlow.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.14f)
                    ),
                    start = Offset(center.x - baseRadius, center.y - baseRadius),
                    end = Offset(center.x + baseRadius, center.y + baseRadius)
                ),
                radius = baseRadius - 1.5.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // 5. Soft upper-left bloom & crisp glass specular capsule
            val specCenter = Offset(
                x = center.x - baseRadius * 0.40f,
                y = center.y - baseRadius * 0.44f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f),
                        Color.White.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = specCenter,
                    radius = baseRadius * 0.52f
                ),
                radius = baseRadius * 0.52f,
                center = specCenter
            )

            rotate(degrees = -34f, pivot = specCenter) {
                drawOval(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(
                        x = specCenter.x - baseRadius * 0.11f,
                        y = specCenter.y - baseRadius * 0.055f
                    ),
                    size = Size(baseRadius * 0.22f, baseRadius * 0.11f)
                )
            }
        }
    }
}

@Composable
fun BhavnaWaveformPromptRow(
    theme: OrbColorTheme,
    statusText: String,
    assistantState: AssistantState,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "wave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val activeAmplitude = when (assistantState) {
        is AssistantState.Listening -> 0.45f + audioLevel * 0.55f
        is AssistantState.Thinking -> 0.35f
        is AssistantState.Streaming, is AssistantState.Speaking -> 0.65f
        else -> 0.18f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SideWaveformCanvas(
            color = theme.primaryGlow,
            secondary = theme.accent,
            phase = phase,
            amplitudeFactor = activeAmplitude,
            mirror = false,
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
        )

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary.copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        SideWaveformCanvas(
            color = theme.primaryGlow,
            secondary = theme.accent,
            phase = phase,
            amplitudeFactor = activeAmplitude,
            mirror = true,
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
        )
    }
}

@Composable
private fun SideWaveformCanvas(
    color: Color,
    secondary: Color,
    phase: Float,
    amplitudeFactor: Float,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val midY = size.height / 2f
        val width = size.width
        val steps = 36

        val path1 = Path()
        val path2 = Path()

        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = if (mirror) width * (1f - t) else width * t
            val envelope = sin(t * PI).toFloat()
            val y1 = midY + sin(t * 9f + phase) * (size.height * 0.36f * amplitudeFactor * envelope)
            val y2 = midY + cos(t * 7f - phase * 1.2f) * (size.height * 0.24f * amplitudeFactor * envelope)
            if (i == 0) {
                path1.moveTo(x, y1)
                path2.moveTo(x, y2)
            } else {
                path1.lineTo(x, y1)
                path2.lineTo(x, y2)
            }
        }

        drawPath(
            path = path2,
            brush = Brush.horizontalGradient(
                colors = if (mirror) listOf(secondary.copy(alpha = 0.55f), Color.Transparent)
                else listOf(Color.Transparent, secondary.copy(alpha = 0.55f))
            ),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = path1,
            brush = Brush.horizontalGradient(
                colors = if (mirror) listOf(color.copy(alpha = 0.85f), Color.Transparent)
                else listOf(Color.Transparent, color.copy(alpha = 0.85f))
            ),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
