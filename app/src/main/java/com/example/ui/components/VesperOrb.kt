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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.AssistantStatus
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusHealthy
import com.example.ui.theme.TagQuality
import com.example.ui.theme.VesperCyan
import com.example.ui.theme.VesperTeal

@Composable
fun VesperOrb(
    status: AssistantStatus,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
) {
    val accent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.READY -> VesperCyan
            AssistantStatus.LISTENING -> StatusHealthy
            AssistantStatus.THINKING -> StatusAmber
            AssistantStatus.SPEAKING -> TagQuality
        },
        animationSpec = tween(260),
        label = "orb_accent",
    )

    val secondary by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.READY -> VesperTeal
            AssistantStatus.LISTENING -> VesperCyan
            AssistantStatus.THINKING -> VesperCyan
            AssistantStatus.SPEAKING -> VesperCyan
        },
        animationSpec = tween(260),
        label = "orb_secondary",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "vesper_orb")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.READY -> 2600
                    AssistantStatus.LISTENING -> 900
                    AssistantStatus.THINKING -> 750
                    AssistantStatus.SPEAKING -> 1000
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_pulse",
    )
    val rotationSlow by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 2600 else 11000,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rot_slow",
    )
    val rotationCounter by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rot_counter",
    )

    val reactiveBoost by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 220f),
        label = "orb_amp",
    )

    val cdText = when (status) {
        AssistantStatus.READY -> "Tap to start Live Voice"
        AssistantStatus.LISTENING -> "Listening. Tap to stop"
        AssistantStatus.THINKING -> "Thinking"
        AssistantStatus.SPEAKING -> "Speaking. Tap to stop"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("vesper_voice_orb")
            .semantics { contentDescription = cdText },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = this.size.width
            val h = this.size.height
            val center = Offset(w / 2f, h / 2f)
            val baseRadius = minOf(w, h) / 2f
            val boost = reactiveBoost * 0.14f

            // Outer ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.28f + boost),
                        secondary.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = baseRadius * (pulse * 0.98f + boost).coerceAtMost(1.0f),
                ),
                radius = baseRadius,
                center = center,
            )

            // Outer segmented HUD ring
            rotate(rotationSlow, pivot = center) {
                val ringRadius = baseRadius * 0.80f
                val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)
                val arcSize = Size(ringRadius * 2, ringRadius * 2)
                drawArc(
                    color = accent.copy(alpha = 0.35f),
                    startAngle = 0f,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = secondary.copy(alpha = 0.55f),
                    startAngle = 120f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent.copy(alpha = 0.25f),
                    startAngle = 265f,
                    sweepAngle = 55f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Counter-rotating fine ring
            rotate(rotationCounter, pivot = center) {
                val ringRadius = baseRadius * 0.67f
                val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)
                val arcSize = Size(ringRadius * 2, ringRadius * 2)
                drawArc(
                    color = accent.copy(alpha = 0.62f),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = secondary.copy(alpha = 0.4f),
                    startAngle = 205f,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Glassy inner sphere core
            val coreRadius = baseRadius * (0.49f + boost * 0.6f) * (0.96f + (pulse - 0.88f) * 0.25f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.42f),
                        Color(0xFF0A1D2C).copy(alpha = 0.94f),
                        ObsidianVoid.copy(alpha = 0.96f),
                    ),
                    center = Offset(center.x - coreRadius * 0.18f, center.y - coreRadius * 0.22f),
                    radius = coreRadius * 1.15f,
                ),
                radius = coreRadius,
                center = center,
            )
            drawCircle(
                color = accent.copy(alpha = 0.85f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 1.8.dp.toPx()),
            )
        }

        // Center Icon
        val icon = when (status) {
            AssistantStatus.READY -> Icons.Rounded.Mic
            AssistantStatus.LISTENING -> Icons.Rounded.GraphicEq
            AssistantStatus.THINKING -> Icons.Rounded.GraphicEq
            AssistantStatus.SPEAKING -> Icons.Rounded.Stop
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(44.dp),
        )
    }
}

@Composable
fun StatusPill(
    status: AssistantStatus,
    modifier: Modifier = Modifier,
) {
    val dotColor by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.READY -> VesperCyan
            AssistantStatus.LISTENING -> StatusHealthy
            AssistantStatus.THINKING -> StatusAmber
            AssistantStatus.SPEAKING -> TagQuality
        },
        label = "status_dot",
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(dotColor.copy(alpha = 0.12f))
            .border(1.dp, dotColor.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("assistant_status_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelMedium,
            color = dotColor,
        )
    }
}
