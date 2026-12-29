package com.skydive.agent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skydive.agent.agent.ActionLogEntry
import com.skydive.agent.agent.LogOutcome
import com.skydive.agent.agent.RiskLevel
import com.skydive.agent.ui.theme.SkydiveColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LogFilter(val label: String) {
    ALL("All"),
    EXECUTED("Ran"),
    SENSITIVE("Confirm/Block"),
    FAILED("Issues"),
}

@Composable
fun ActivityLogScreen(
    entries: List<ActionLogEntry>,
    onClear: () -> Unit,
) {
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filtered = remember(entries, filter) {
        when (filter) {
            LogFilter.ALL -> entries
            LogFilter.EXECUTED -> entries.filter { it.outcome == LogOutcome.EXECUTED || it.outcome == LogOutcome.CONFIRMED }
            LogFilter.SENSITIVE -> entries.filter { it.risk != RiskLevel.SAFE || it.outcome == LogOutcome.BLOCKED || it.outcome == LogOutcome.CANCELLED }
            LogFilter.FAILED -> entries.filter { it.outcome == LogOutcome.FAILED }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkydiveColors.Background)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Activity Log",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = SkydiveColors.TextPrimary,
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogFilter.values().forEach { item ->
                val selected = filter == item
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) SkydiveColors.SkyAccent else SkydiveColors.Surface)
                        .border(1.dp, if (selected) SkydiveColors.SkyAccent else SkydiveColors.Border, RoundedCornerShape(999.dp))
                        .clickable { filter = item }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) SkydiveColors.Background else SkydiveColors.TextPrimary,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No actions logged yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SkydiveColors.TextSecondary,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { entry ->
                    val badgeColor = when (entry.outcome) {
                        LogOutcome.EXECUTED, LogOutcome.CONFIRMED -> SkydiveColors.Emerald
                        LogOutcome.PENDING_CONFIRM -> SkydiveColors.Amber
                        LogOutcome.BLOCKED, LogOutcome.FAILED -> SkydiveColors.Coral
                        LogOutcome.CANCELLED -> SkydiveColors.TextSecondary
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SkydiveColors.Surface)
                            .border(1.dp, SkydiveColors.Border, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = entry.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = SkydiveColors.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = timeFmt.format(Date(entry.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = SkydiveColors.TextSecondary,
                            )
                        }
                        if (entry.detail.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = entry.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = SkydiveColors.TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Tag(entry.source.name, SkydiveColors.Indigo)
                            Tag(entry.outcome.name, badgeColor)
                            if (entry.risk != RiskLevel.SAFE) {
                                Tag(entry.risk.name, SkydiveColors.Amber)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun Tag(text: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}
