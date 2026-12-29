package com.skydive.agent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.skydive.agent.agent.AgentPhase
import com.skydive.agent.agent.AgentUiState
import com.skydive.agent.agent.LlmProvider
import com.skydive.agent.data.AppSettings
import com.skydive.agent.ui.components.SkyOrb
import com.skydive.agent.ui.theme.SkydiveColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: AgentUiState,
    settings: AppSettings,
    accessibilityReady: Boolean,
    overlayReady: Boolean,
    micReady: Boolean,
    onOrbClick: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onStop: () -> Unit,
    onConfirmAction: () -> Unit,
    onCancelAction: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleContinuousVoice: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var inputText by rememberSaveable { mutableStateOf("") }

    val quickChips = listOf(
        "Camera kholo",
        "Set a 5 minute timer",
        "Torch jalao",
        "Battery check",
        "What's on my screen?",
        "Scroll down",
        "Open WiFi settings",
        "Go back",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(14.dp))

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Skydive",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = SkydiveColors.TextPrimary,
                    )
                    val brainLabel = when {
                        settings.provider == LlmProvider.LOCAL_ONLY -> "Local engine • ${settings.languageMode.displayName}"
                        settings.apiKeyPresent -> "${settings.provider.displayName} • ${settings.model}"
                        else -> "${settings.provider.displayName} (key missing)"
                    }
                    Text(
                        text = brainLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = SkydiveColors.TextSecondary,
                        modifier = Modifier.clickable(onClick = onOpenSettings),
                    )
                }
                if (uiState.sessionRemainingSec > 0) {
                    val m = uiState.sessionRemainingSec / 60
                    val s = uiState.sessionRemainingSec % 60
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(SkydiveColors.SkyAccent.copy(alpha = 0.16f))
                            .border(1.dp, SkydiveColors.SkyAccent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Bubble %d:%02d".format(m, s),
                            style = MaterialTheme.typography.labelSmall,
                            color = SkydiveColors.SkyAccent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Permission health pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(
                    label = "Accessibility",
                    ready = accessibilityReady,
                    onClick = onOpenPermissions,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    label = "Overlay",
                    ready = overlayReady,
                    onClick = onOpenPermissions,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    label = "Mic",
                    ready = micReady,
                    onClick = onOpenPermissions,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(12.dp))

            // Floating bubble toggle card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SkydiveColors.Surface)
                    .border(1.dp, SkydiveColors.Border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.BubbleChart,
                        contentDescription = null,
                        tint = SkydiveColors.SkyAccent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Floating assistant bubble",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SkydiveColors.TextPrimary,
                        )
                        Text(
                            text = "Tap bubble to talk, double-tap to close (${settings.sessionMinutes}m max)",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkydiveColors.TextSecondary,
                        )
                    }
                }
                Switch(
                    checked = uiState.overlayRunning,
                    onCheckedChange = { enabled ->
                        if (enabled && !overlayReady) onOpenPermissions() else onToggleOverlay(enabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SkydiveColors.Background,
                        checkedTrackColor = SkydiveColors.SkyAccent,
                    ),
                )
            }

            Spacer(Modifier.height(8.dp))

            // Continuous hands-free voice toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SkydiveColors.Surface)
                    .border(
                        1.dp,
                        if (settings.continuousVoice) SkydiveColors.Emerald.copy(alpha = 0.5f) else SkydiveColors.Border,
                        RoundedCornerShape(18.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (settings.continuousVoice) SkydiveColors.Emerald else SkydiveColors.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Hands-free continuous voice",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SkydiveColors.TextPrimary,
                        )
                        Text(
                            text = "Auto-listens again after replies; say \"ruko\" or \"stop\" to pause",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkydiveColors.TextSecondary,
                        )
                    }
                }
                Switch(
                    checked = settings.continuousVoice,
                    onCheckedChange = onToggleContinuousVoice,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SkydiveColors.Background,
                        checkedTrackColor = SkydiveColors.Emerald,
                    ),
                )
            }

            Spacer(Modifier.height(16.dp))

            // Center interactive orb
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SkyOrb(
                    phase = uiState.phase,
                    onClick = onOrbClick,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (uiState.partialTranscript.isNotBlank() && uiState.phase == AgentPhase.LISTENING) {
                        "“${uiState.partialTranscript}”"
                    } else {
                        uiState.statusText
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (uiState.phase) {
                        AgentPhase.ERROR -> SkydiveColors.Coral
                        AgentPhase.AWAITING_CONFIRMATION -> SkydiveColors.Amber
                        AgentPhase.LISTENING -> SkydiveColors.Emerald
                        else -> SkydiveColors.TextSecondary
                    },
                )
            }

            // Safety confirmation card
            uiState.pendingConfirmation?.let { pending ->
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SkydiveColors.Amber.copy(alpha = 0.12f))
                        .border(1.5.dp, SkydiveColors.Amber, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = SkydiveColors.Amber,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Confirm action before running",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = SkydiveColors.Amber,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = pending.action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SkydiveColors.TextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pending.risk.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = SkydiveColors.TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onCancelAction,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel")
                        }
                        Button(
                            onClick = onConfirmAction,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SkydiveColors.Amber,
                                contentColor = SkydiveColors.Background,
                            ),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Allow Once")
                        }
                    }
                }
            }

            // Assistant reply card
            if (uiState.lastReply.isNotBlank() && uiState.pendingConfirmation == null) {
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(SkydiveColors.Surface)
                        .border(1.dp, SkydiveColors.Border, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                ) {
                    if (uiState.lastUserCommand.isNotBlank()) {
                        Text(
                            text = "You: ${uiState.lastUserCommand}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SkydiveColors.SkyAccent,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = uiState.lastReply,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SkydiveColors.TextPrimary,
                    )
                }
            }

            // Quick commands (English + Hinglish)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Try a command",
                style = MaterialTheme.typography.labelLarge,
                color = SkydiveColors.TextSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickChips.forEach { prompt ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(SkydiveColors.SurfaceElevated)
                            .border(1.dp, SkydiveColors.Border, RoundedCornerShape(999.dp))
                            .clickable { onSubmitCommand(prompt) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = SkydiveColors.TextPrimary,
                        )
                    }
                }
            }

            if (!accessibilityReady) {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SkydiveColors.Indigo.copy(alpha = 0.16f))
                        .border(1.dp, SkydiveColors.Indigo.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenPermissions)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = SkydiveColors.SkyAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Enable Accessibility Service in Setup so Skydive can read, highlight, tap, and scroll other apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SkydiveColors.TextPrimary,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // Bottom command composer bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask Skydive (EN / Hinglish / हिन्दी)…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkydiveColors.SkyAccent,
                    unfocusedBorderColor = SkydiveColors.Border,
                    focusedContainerColor = SkydiveColors.Surface,
                    unfocusedContainerColor = SkydiveColors.Surface,
                    focusedTextColor = SkydiveColors.TextPrimary,
                    unfocusedTextColor = SkydiveColors.TextPrimary,
                    focusedPlaceholderColor = SkydiveColors.TextSecondary,
                    unfocusedPlaceholderColor = SkydiveColors.TextSecondary,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotBlank()) {
                            onSubmitCommand(inputText)
                            inputText = ""
                        }
                    }
                ),
            )
            if (uiState.isBusy || uiState.phase == AgentPhase.LISTENING) {
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SkydiveColors.Coral),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White)
                }
            } else {
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            onSubmitCommand(inputText)
                            inputText = ""
                        } else {
                            onOrbClick()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SkydiveColors.SkyAccent),
                ) {
                    Icon(
                        imageVector = if (inputText.isNotBlank()) Icons.Rounded.Send else Icons.Rounded.Mic,
                        contentDescription = if (inputText.isNotBlank()) "Send" else "Voice",
                        tint = SkydiveColors.Background,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (ready) SkydiveColors.Emerald else SkydiveColors.Amber
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SkydiveColors.TextPrimary,
            maxLines = 1,
        )
    }
}
