package com.skydive.agent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skydive.agent.ui.theme.SkydiveColors

@Composable
fun PermissionsScreen(
    accessibilityReady: Boolean,
    overlayReady: Boolean,
    micReady: Boolean,
    notificationsReady: Boolean,
    disclosureAccepted: Boolean,
    onAcceptDisclosure: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Setup & Safety",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = SkydiveColors.TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Grant only the permissions you want. Local commands work immediately without Accessibility.",
            style = MaterialTheme.typography.bodySmall,
            color = SkydiveColors.TextSecondary,
        )

        Spacer(Modifier.height(16.dp))

        // Accessibility Disclosure Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SkydiveColors.Surface)
                .border(1.dp, SkydiveColors.SkyAccent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = SkydiveColors.SkyAccent)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Accessibility & Privacy Disclosure",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = SkydiveColors.TextPrimary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "• Reads visible text, element labels, and coordinates only when you trigger a command.\n" +
                    "• Password/PIN fields are redacted locally as [REDACTED] and Skydive refuses to type into them.\n" +
                    "• Sensitive actions (payments, deletes, sending messages, security settings) pause for your approval.\n" +
                    "• In Local Only mode, zero screen data leaves your device. With a BYO API key, only the redacted text snapshot is sent to your chosen provider.",
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.TextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = disclosureAccepted,
                    onCheckedChange = onAcceptDisclosure,
                )
                Text(
                    text = "I understand how Skydive reads and acts on my screen",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkydiveColors.TextPrimary,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        PermissionCard(
            icon = Icons.Rounded.AccessibilityNew,
            title = "Accessibility Service",
            description = "Needed to inspect the screen, highlight elements, tap, type, scroll, and press Back/Home.",
            granted = accessibilityReady,
            buttonLabel = if (accessibilityReady) "Enabled" else "Open Settings",
            enabled = disclosureAccepted || accessibilityReady,
            onClick = onOpenAccessibilitySettings,
        )
        Spacer(Modifier.height(10.dp))
        PermissionCard(
            icon = Icons.Rounded.BubbleChart,
            title = "Display Over Other Apps",
            description = "Needed for the floating assistant bubble, on-screen circle highlights, Stop pill, and confirmation cards.",
            granted = overlayReady,
            buttonLabel = if (overlayReady) "Enabled" else "Allow Overlay",
            enabled = true,
            onClick = onOpenOverlaySettings,
        )
        Spacer(Modifier.height(10.dp))
        PermissionCard(
            icon = Icons.Rounded.Mic,
            title = "Microphone",
            description = "Needed for voice commands in English, Hindi, and Hinglish.",
            granted = micReady,
            buttonLabel = if (micReady) "Granted" else "Grant Mic",
            enabled = true,
            onClick = onRequestMic,
        )
        Spacer(Modifier.height(10.dp))
        PermissionCard(
            icon = Icons.Rounded.Notifications,
            title = "Notifications (Android 13+)",
            description = "Shows the persistent Stop Task / Close Bubble controls while the floating bubble runs.",
            granted = notificationsReady,
            buttonLabel = if (notificationsReady) "Granted" else "Allow",
            enabled = true,
            onClick = onRequestNotifications,
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SkydiveColors.Surface)
            .border(
                1.dp,
                if (granted) SkydiveColors.Emerald.copy(alpha = 0.5f) else SkydiveColors.Border,
                RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = if (granted) SkydiveColors.Emerald else SkydiveColors.SkyAccent,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = SkydiveColors.TextPrimary,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = SkydiveColors.TextSecondary,
            )
        }
        if (granted) {
            OutlinedButton(onClick = onClick) {
                Text(buttonLabel)
            }
        } else {
            Button(
                onClick = onClick,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SkydiveColors.SkyAccent,
                    contentColor = SkydiveColors.Background,
                ),
            ) {
                Text(buttonLabel)
            }
        }
    }
}
