package com.skydive.agent.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.skydive.agent.agent.AgentPhase
import com.skydive.agent.ui.theme.SkydiveColors

@Composable
fun SkyOrb(
    phase: AgentPhase,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = phase == AgentPhase.LISTENING || phase == AgentPhase.THINKING || phase == AgentPhase.EXECUTING
    val transition = rememberInfiniteTransition(label = "skyOrbPulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 1.18f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (active) 750 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )

    val (accent, secondary) = when (phase) {
        AgentPhase.LISTENING -> SkydiveColors.Emerald to SkydiveColors.SkyAccent
        AgentPhase.THINKING -> SkydiveColors.Indigo to SkydiveColors.SkyAccent
        AgentPhase.AWAITING_CONFIRMATION -> SkydiveColors.Amber to SkydiveColors.Coral
        AgentPhase.EXECUTING -> SkydiveColors.SkyAccent to SkydiveColors.Indigo
        AgentPhase.ERROR -> SkydiveColors.Coral to SkydiveColors.Amber
        else -> SkydiveColors.SkyAccent to SkydiveColors.Indigo
    }

    Box(
        modifier = modifier.size(164.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(144.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = if (active) 0.36f else 0.18f),
                            Color.Transparent,
                        )
                    )
                ),
        )
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.92f), secondary.copy(alpha = 0.88f))
                    )
                )
                .border(2.dp, Color.White.copy(alpha = 0.32f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val icon = when (phase) {
                AgentPhase.THINKING, AgentPhase.EXECUTING -> Icons.Rounded.Stop
                AgentPhase.AWAITING_CONFIRMATION -> Icons.Rounded.AutoAwesome
                else -> Icons.Rounded.Mic
            }
            Icon(
                imageVector = icon,
                contentDescription = if (active) "Stop Skydive" else "Start voice command",
                tint = SkydiveColors.Background,
                modifier = Modifier.size(42.dp),
            )
        }
    }
}
