package com.skydive.agent.agent

enum class AgentPhase {
    IDLE,
    LISTENING,
    THINKING,
    AWAITING_CONFIRMATION,
    EXECUTING,
    COMPLETED,
    ERROR,
}

enum class LogOutcome {
    EXECUTED,
    PENDING_CONFIRM,
    CONFIRMED,
    CANCELLED,
    BLOCKED,
    FAILED,
}

data class ActionLogEntry(
    val id: Long,
    val timestampMs: Long,
    val summary: String,
    val detail: String,
    val source: ActionSource,
    val risk: RiskLevel,
    val outcome: LogOutcome,
)

data class PendingConfirmation(
    val action: AgentAction,
    val risk: RiskAssessment,
    val source: ActionSource,
)

data class HighlightAnnotation(
    val bounds: NodeBounds,
    val note: String,
    val colorHex: String = "#38BDF8",
    val expiresAtMs: Long = System.currentTimeMillis() + 4500L,
)

data class AgentUiState(
    val phase: AgentPhase = AgentPhase.IDLE,
    val statusText: String = "Ready — tap the orb or type a command",
    val lastUserCommand: String = "",
    val lastReply: String = "",
    val partialTranscript: String = "",
    val isSpeaking: Boolean = false,
    val overlayRunning: Boolean = false,
    val sessionRemainingSec: Int = 0,
    val currentStep: Int = 0,
    val maxSteps: Int = 8,
    val pendingConfirmation: PendingConfirmation? = null,
    val activeHighlight: HighlightAnnotation? = null,
    val log: List<ActionLogEntry> = emptyList(),
) {
    val isBusy: Boolean
        get() = phase == AgentPhase.THINKING || phase == AgentPhase.EXECUTING || phase == AgentPhase.AWAITING_CONFIRMATION
}
