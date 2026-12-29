package com.skydive.agent.agent

/**
 * Pure-Kotlin bounding box in screen pixels so snapshots and overlays
 * stay decoupled from Android framework types and remain JVM-testable.
 */
data class NodeBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val isEmpty: Boolean get() = width == 0 || height == 0
}

enum class ScrollDirection {
    UP, DOWN, LEFT, RIGHT
}

enum class SettingsSection {
    WIFI,
    BLUETOOTH,
    BATTERY,
    DISPLAY,
    SOUND,
    ACCESSIBILITY,
    APPS,
    LOCATION,
    MAIN,
}

enum class ActionSource {
    LOCAL,
    LLM,
}

enum class RiskLevel {
    SAFE,
    CONFIRM_REQUIRED,
    BLOCKED,
}

data class RiskAssessment(
    val level: RiskLevel,
    val reason: String,
    val summary: String,
)

/**
 * Typed actions Skydive can execute either directly via Android intents
 * or through SkydiveAccessibilityService.
 */
sealed class AgentAction {
    abstract val label: String

    data class OpenApp(
        val appQuery: String,
        val packageName: String? = null,
    ) : AgentAction() {
        override val label: String = "Open $appQuery"
    }

    data class SetTimer(
        val seconds: Int,
        val title: String = "Skydive Timer",
    ) : AgentAction() {
        override val label: String = "Set ${formatDuration(seconds)} timer"
    }

    data class SetAlarm(
        val hour: Int,
        val minute: Int,
        val title: String = "Skydive Alarm",
    ) : AgentAction() {
        override val label: String = "Set alarm for %02d:%02d".format(hour, minute)
    }

    data class ToggleFlashlight(
        val enabled: Boolean? = null,
    ) : AgentAction() {
        override val label: String = when (enabled) {
            true -> "Turn flashlight on"
            false -> "Turn flashlight off"
            null -> "Toggle flashlight"
        }
    }

    data class OpenSettings(
        val section: SettingsSection,
    ) : AgentAction() {
        override val label: String = "Open ${section.name.lowercase().replaceFirstChar { it.uppercase() }} settings"
    }

    data class DialNumber(
        val phoneNumber: String,
    ) : AgentAction() {
        override val label: String = "Open dialer for $phoneNumber"
    }

    data class DraftSms(
        val recipient: String,
        val body: String,
    ) : AgentAction() {
        override val label: String = if (recipient.isNotBlank()) "Draft SMS to $recipient" else "Draft SMS"
    }

    data class DraftEmail(
        val recipient: String,
        val subject: String,
        val body: String,
    ) : AgentAction() {
        override val label: String = if (recipient.isNotBlank()) "Draft email to $recipient" else "Draft email"
    }

    data class SearchWeb(
        val query: String,
    ) : AgentAction() {
        override val label: String = "Search web for \"$query\""
    }

    data class CopyText(
        val text: String,
    ) : AgentAction() {
        override val label: String = "Copy text to clipboard"
    }

    data class ReadBattery(
        val includeTemp: Boolean = false,
    ) : AgentAction() {
        override val label: String = "Check battery status"
    }

    data class ReadDateTime(
        val mode: String = "both",
    ) : AgentAction() {
        override val label: String = "Check current time and date"
    }

    data class ReadScreen(
        val query: String? = null,
    ) : AgentAction() {
        override val label: String = "Read visible screen"
    }

    data class TapNode(
        val nodeId: Int? = null,
        val targetText: String? = null,
        val x: Int? = null,
        val y: Int? = null,
        override val label: String = "Tap ${targetText ?: nodeId?.let { "element #$it" } ?: "($x, $y)"}",
    ) : AgentAction()

    data class LongPressNode(
        val nodeId: Int? = null,
        val targetText: String? = null,
        val x: Int? = null,
        val y: Int? = null,
        override val label: String = "Long-press ${targetText ?: nodeId?.let { "element #$it" } ?: "($x, $y)"}",
    ) : AgentAction()

    data class TypeText(
        val nodeId: Int? = null,
        val targetText: String? = null,
        val text: String,
        val clearFirst: Boolean = false,
    ) : AgentAction() {
        override val label: String = "Type \"${text.take(36)}\""
    }

    data class Scroll(
        val direction: ScrollDirection,
    ) : AgentAction() {
        override val label: String = "Scroll ${direction.name.lowercase()}"
    }

    data object PressBack : AgentAction() {
        override val label: String = "Go back"
    }

    data object PressHome : AgentAction() {
        override val label: String = "Go home"
    }

    data object OpenRecents : AgentAction() {
        override val label: String = "Open recent apps"
    }

    data object OpenNotifications : AgentAction() {
        override val label: String = "Open notifications"
    }

    data class HighlightElement(
        val nodeId: Int? = null,
        val targetText: String? = null,
        val bounds: NodeBounds? = null,
        val note: String,
        val colorHex: String = "#38BDF8",
    ) : AgentAction() {
        override val label: String = "Highlight \"$note\""
    }

    data class Speak(
        val message: String,
    ) : AgentAction() {
        override val label: String = "Speak response"
    }

    data class AskUser(
        val question: String,
    ) : AgentAction() {
        override val label: String = "Ask: $question"
    }

    data class WaitMs(
        val durationMs: Long,
    ) : AgentAction() {
        override val label: String = "Wait ${durationMs}ms"
    }

    data class Done(
        val summary: String,
    ) : AgentAction() {
        override val label: String = summary
    }
}

private fun formatDuration(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(1)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return buildList {
        if (h > 0) add("${h}h")
        if (m > 0) add("${m}m")
        if (s > 0 || isEmpty()) add("${s}s")
    }.joinToString(" ")
}
