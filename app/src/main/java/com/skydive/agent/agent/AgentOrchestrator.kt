package com.skydive.agent.agent

import android.content.Context
import com.skydive.agent.data.AppSettings
import com.skydive.agent.data.SettingsRepository
import com.skydive.agent.executor.AndroidActionExecutor
import com.skydive.agent.service.ServiceRegistry
import com.skydive.agent.voice.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Central state machine coordinating local intent parsing, optional BYO LLM multi-step
 * planning, risk gating with user confirmations, Accessibility/Intent execution,
 * visual highlights, voice output, and instant cancellation.
 */
class AgentOrchestrator(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val voiceController: VoiceController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val executor = AndroidActionExecutor(context)
    private val llmClient = LlmClient()
    private val logIdCounter = AtomicLong(1L)

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var highlightClearJob: Job? = null
    private var sessionTimerJob: Job? = null
    private var relistenJob: Job? = null
    private var pendingDecision: CompletableDeferred<Boolean>? = null
    private var consecutiveSilentRetries: Int = 0
    private var suppressAutoListenOnce: Boolean = false

    init {
        scope.launch {
            voiceController.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isSpeaking = speaking) }
            }
        }
    }

    fun submitCommand(rawCommand: String) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return

        if (VoiceCommandHelpers.isStopCommand(command)) {
            suppressAutoListenOnce = true
            stopImmediately(silent = false)
            return
        }

        // Handle spoken reply while awaiting confirmation.
        if (pendingDecision != null) {
            val pending = _uiState.value.pendingConfirmation
            val highStakes = pending?.risk?.reason?.let {
                it.contains("payment", true) || it.contains("delete", true) || it.contains("security", true)
            } ?: true
            when (VoiceCommandHelpers.parseConfirmation(command, requireExplicitPhrase = highStakes)) {
                ConfirmationVoiceIntent.ALLOW -> {
                    confirmPendingAction()
                    return
                }
                ConfirmationVoiceIntent.CANCEL -> {
                    cancelPendingAction()
                    return
                }
                ConfirmationVoiceIntent.UNKNOWN -> {
                    // Fall through and inform the user politely instead of starting a new action.
                    _uiState.update {
                        it.copy(statusText = "Say \"yes allow\" or \"cancel\" (or tap a button).")
                    }
                    return
                }
            }
        }

        consecutiveSilentRetries = 0
        suppressAutoListenOnce = false
        stopImmediately(silent = true)

        activeJob = scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            _uiState.update {
                it.copy(
                    phase = AgentPhase.THINKING,
                    lastUserCommand = command,
                    partialTranscript = "",
                    statusText = "Thinking…",
                    currentStep = 0,
                    maxSteps = settings.maxSteps,
                    pendingConfirmation = null,
                )
            }
            try {
                runCommandLoop(command, settings)
                maybeAutoRelisten(settings)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        phase = AgentPhase.IDLE,
                        statusText = "Stopped.",
                        pendingConfirmation = null,
                    )
                }
            } catch (t: Throwable) {
                val msg = t.message?.take(220) ?: "Something went wrong."
                appendLog("Error", msg, ActionSource.LOCAL, RiskLevel.SAFE, LogOutcome.FAILED)
                _uiState.update {
                    it.copy(
                        phase = AgentPhase.ERROR,
                        statusText = msg,
                        lastReply = msg,
                        pendingConfirmation = null,
                    )
                }
            }
        }
    }

    private suspend fun runCommandLoop(command: String, settings: AppSettings) {
        // 1. Fast offline intent engine runs first for zero-latency common tasks.
        val local = LocalIntentParser.parse(command)
        if (local.matched) {
            if (local.reply.isNotBlank()) {
                respond(local.reply, settings)
            }
            val outcomes = mutableListOf<String>()
            for ((index, action) in local.actions.withIndex()) {
                _uiState.update { it.copy(currentStep = index + 1, maxSteps = local.actions.size) }
                val res = executeGatedAction(action, ActionSource.LOCAL, settings)
                outcomes.add(res)
            }
            val summary = outcomes.lastOrNull().orEmpty().ifBlank { local.reply }
            respond(summary, settings)
            _uiState.update {
                it.copy(
                    phase = AgentPhase.COMPLETED,
                    statusText = summary,
                    lastReply = summary,
                )
            }
            return
        }

        // 2. Fallback to configured BYO LLM provider for multi-step or open-ended screen tasks.
        val apiKey = settingsRepository.readApiKey()
        val config = settings.toLlmConfig(apiKey)
        if (!config.isReady) {
            val hint = "That command needs an AI model. Open Settings to add a Gemini or OpenAI-compatible API key, or try a fast local command like \"Camera kholo\", \"5 min timer\", \"Torch jalao\", or \"Scroll down\"."
            respond(hint, settings)
            _uiState.update {
                it.copy(
                    phase = AgentPhase.IDLE,
                    statusText = "Local mode — add an API key in Settings for full screen reasoning.",
                    lastReply = hint,
                )
            }
            return
        }

        val stepHistory = mutableListOf<String>()
        var lastSay = ""
        for (step in 1..settings.maxSteps) {
            _uiState.update {
                it.copy(
                    phase = AgentPhase.THINKING,
                    statusText = "Observing screen (step $step/${settings.maxSteps})…",
                    currentStep = step,
                    maxSteps = settings.maxSteps,
                )
            }
            val snapshot = ServiceRegistry.current()?.captureSnapshot()
            val turn = llmClient.nextStep(
                config = config,
                goal = command,
                snapshot = snapshot,
                history = stepHistory,
                languageHint = settings.languageMode.promptHint,
            )

            if (turn.say.isNotBlank()) {
                lastSay = turn.say
                respond(turn.say, settings)
            }

            if (turn.actions.isEmpty()) {
                break
            }

            var stopLoop = turn.isDone
            for (action in turn.actions) {
                when (action) {
                    is AgentAction.Done -> {
                        lastSay = action.summary
                        appendLog(action.label, turn.thought, ActionSource.LLM, RiskLevel.SAFE, LogOutcome.EXECUTED)
                        stopLoop = true
                    }
                    is AgentAction.AskUser -> {
                        lastSay = action.question
                        appendLog(action.label, "Waiting for user reply", ActionSource.LLM, RiskLevel.SAFE, LogOutcome.EXECUTED)
                        respond(action.question, settings)
                        _uiState.update {
                            it.copy(
                                phase = AgentPhase.IDLE,
                                statusText = action.question,
                                lastReply = action.question,
                            )
                        }
                        return
                    }
                    is AgentAction.Speak -> {
                        lastSay = action.message
                        respond(action.message, settings)
                        stepHistory.add("Spoke: ${action.message}")
                    }
                    else -> {
                        val result = executeGatedAction(action, ActionSource.LLM, settings)
                        stepHistory.add("${action.label} -> $result")
                        if (result.startsWith("Cancelled")) {
                            _uiState.update {
                                it.copy(
                                    phase = AgentPhase.IDLE,
                                    statusText = "Stopped after cancellation.",
                                    lastReply = "Cancelled ${action.label}.",
                                )
                            }
                            return
                        }
                    }
                }
            }

            if (stopLoop) break
            delay(450L)
        }

        val finalText = lastSay.ifBlank { "Finished task." }
        _uiState.update {
            it.copy(
                phase = AgentPhase.COMPLETED,
                statusText = finalText,
                lastReply = finalText,
            )
        }
    }

    private suspend fun executeGatedAction(
        action: AgentAction,
        source: ActionSource,
        settings: AppSettings,
    ): String {
        val accessibility = ServiceRegistry.current()
        val snapshot = if (needsSnapshot(action)) accessibility?.captureSnapshot() else null

        val risk = ActionRiskClassifier.assess(
            action = action,
            source = source,
            snapshot = snapshot,
            confirmEveryUiAction = settings.confirmEveryUiAction,
        )

        if (risk.level == RiskLevel.BLOCKED) {
            appendLog(action.label, risk.reason, source, risk.level, LogOutcome.BLOCKED)
            return "Blocked: ${risk.reason}"
        }

        val userConfirmed: Boolean
        if (risk.level == RiskLevel.CONFIRM_REQUIRED) {
            appendLog(action.label, risk.reason, source, risk.level, LogOutcome.PENDING_CONFIRM)
            highlightIfApplicable(action, snapshot, "#F59E0B")
            userConfirmed = awaitConfirmation(action, risk, source)
            if (!userConfirmed) {
                appendLog(action.label, "Cancelled by user", source, risk.level, LogOutcome.CANCELLED)
                return "Cancelled ${action.label}."
            }
            appendLog(action.label, "Approved by user", source, risk.level, LogOutcome.CONFIRMED)
        } else {
            userConfirmed = false
        }

        _uiState.update {
            it.copy(
                phase = AgentPhase.EXECUTING,
                statusText = action.label,
                pendingConfirmation = null,
            )
        }

        val outcomeMsg = performAction(action, snapshot)
        if (!userConfirmed) {
            appendLog(
                action.label,
                outcomeMsg,
                source,
                risk.level,
                if (outcomeMsg.startsWith("Failed") || outcomeMsg.startsWith("Accessibility")) LogOutcome.FAILED else LogOutcome.EXECUTED,
            )
        }
        return outcomeMsg
    }

    private suspend fun performAction(action: AgentAction, snapshot: ScreenSnapshot?): String {
        val accessibility = ServiceRegistry.current()
        return when (action) {
            is AgentAction.HighlightElement -> {
                val node = action.nodeId?.let { snapshot?.findById(it) }
                    ?: action.targetText?.let { snapshot?.findBestMatch(it) }
                val bounds = action.bounds ?: node?.bounds
                if (bounds == null || bounds.isEmpty) {
                    if (accessibility == null) {
                        "Accessibility service is off — enable it to highlight screen elements."
                    } else {
                        "Could not find \"${action.targetText ?: action.note}\" on screen."
                    }
                } else {
                    showHighlight(bounds, action.note, action.colorHex)
                    "Highlighted \"${action.note}\"."
                }
            }

            is AgentAction.ReadScreen -> {
                if (accessibility == null) {
                    "Accessibility service is off — enable it so Skydive can read your screen."
                } else {
                    (snapshot ?: accessibility.captureSnapshot())?.summarizeForUser()
                        ?: "No readable screen window found."
                }
            }

            is AgentAction.TapNode -> {
                if (accessibility == null) {
                    return "Accessibility service is off — enable it to tap screen elements."
                }
                val node = action.nodeId?.let { snapshot?.findById(it) }
                    ?: action.targetText?.let { snapshot?.findBestMatch(it) }
                if (node != null && !node.bounds.isEmpty) {
                    showHighlight(node.bounds, node.displayText.ifBlank { "Tap" }, "#38BDF8")
                    delay(180L)
                }
                val ok = accessibility.clickTarget(node, action.x, action.y)
                if (ok) "Tapped ${node?.displayText?.take(28)?.ifBlank { action.label } ?: action.label}."
                else "Failed to find or tap ${action.targetText ?: action.label}."
            }

            is AgentAction.LongPressNode -> {
                if (accessibility == null) {
                    return "Accessibility service is off — enable it to long-press."
                }
                val node = action.nodeId?.let { snapshot?.findById(it) }
                    ?: action.targetText?.let { snapshot?.findBestMatch(it) }
                val ok = accessibility.longPressTarget(node, action.x, action.y)
                if (ok) "Long-pressed ${action.label}." else "Failed to long-press target."
            }

            is AgentAction.TypeText -> {
                if (accessibility == null) {
                    return "Accessibility service is off — enable it to type text."
                }
                val node = action.nodeId?.let { snapshot?.findById(it) }
                    ?: action.targetText?.let { snapshot?.findBestMatch(it) }
                val ok = accessibility.typeText(node, action.text, action.clearFirst)
                if (ok) "Typed text." else "Failed: focus an editable non-password field first."
            }

            is AgentAction.Scroll -> {
                if (accessibility == null) "Accessibility service is off — enable it to scroll."
                else if (accessibility.scroll(action.direction)) "Scrolled ${action.direction.name.lowercase()}."
                else "Failed to scroll."
            }

            AgentAction.PressBack -> if (accessibility?.performBack() == true) "Went back." else "Accessibility service is off."
            AgentAction.PressHome -> if (accessibility?.performHome() == true) "Went home." else "Accessibility service is off."
            AgentAction.OpenRecents -> if (accessibility?.performRecents() == true) "Opened recent apps." else "Accessibility service is off."
            AgentAction.OpenNotifications -> if (accessibility?.performNotifications() == true) "Opened notifications." else "Accessibility service is off."

            is AgentAction.WaitMs -> {
                delay(action.durationMs)
                "Waited ${action.durationMs}ms."
            }

            is AgentAction.Speak -> action.message
            is AgentAction.AskUser -> action.question
            is AgentAction.Done -> action.summary

            else -> {
                val res = executor.executeSystemAction(action)
                if (res.success) res.message else "Failed: ${res.message}"
            }
        }
    }

    private fun needsSnapshot(action: AgentAction): Boolean = when (action) {
        is AgentAction.TapNode,
        is AgentAction.LongPressNode,
        is AgentAction.TypeText,
        is AgentAction.HighlightElement,
        is AgentAction.ReadScreen,
        is AgentAction.CopyText,
        is AgentAction.SearchWeb,
        -> true
        else -> false
    }

    private fun highlightIfApplicable(action: AgentAction, snapshot: ScreenSnapshot?, colorHex: String) {
        val bounds = when (action) {
            is AgentAction.TapNode -> (action.nodeId?.let { snapshot?.findById(it) }
                ?: action.targetText?.let { snapshot?.findBestMatch(it) })?.bounds
            is AgentAction.LongPressNode -> (action.nodeId?.let { snapshot?.findById(it) }
                ?: action.targetText?.let { snapshot?.findBestMatch(it) })?.bounds
            else -> null
        }
        if (bounds != null && !bounds.isEmpty) {
            showHighlight(bounds, "Confirm: ${action.label.take(26)}", colorHex)
        }
    }

    private suspend fun awaitConfirmation(
        action: AgentAction,
        risk: RiskAssessment,
        source: ActionSource,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingDecision = deferred
        _uiState.update {
            it.copy(
                phase = AgentPhase.AWAITING_CONFIRMATION,
                statusText = "Review required: ${action.label}",
                pendingConfirmation = PendingConfirmation(action, risk, source),
            )
        }
        val settings = settingsRepository.settingsFlow.first()
        if (settings.speakReplies) {
            val highStakes = risk.reason.contains("payment", true) || risk.reason.contains("delete", true)
            val prompt = if (highStakes) {
                "Please confirm: ${action.label}. Say yes allow to proceed, or cancel."
            } else {
                "Please confirm: ${action.label}. Say allow or cancel."
            }
            voiceController.speak(prompt, settings.languageMode)
        }
        // In continuous hands-free mode, listen for a spoken Allow/Cancel response after TTS finishes.
        if (settings.continuousVoice) {
            relistenJob?.cancel()
            relistenJob = scope.launch {
                waitUntilQuiet()
                if (pendingDecision === deferred && deferred.isActive) {
                    listenForConfirmation(deferred, risk)
                }
            }
        }
        return try {
            deferred.await()
        } finally {
            relistenJob?.cancel()
            pendingDecision = null
        }
    }

    private fun listenForConfirmation(deferred: CompletableDeferred<Boolean>, risk: RiskAssessment) {
        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val highStakes = risk.reason.contains("payment", true) ||
                risk.reason.contains("delete", true) ||
                risk.reason.contains("security", true)
            voiceController.startListening(
                languageMode = settings.languageMode,
                onPartial = { partial ->
                    _uiState.update { it.copy(partialTranscript = partial) }
                },
                onFinal = { text ->
                    if (!deferred.isActive) return@startListening
                    when (VoiceCommandHelpers.parseConfirmation(text, requireExplicitPhrase = highStakes)) {
                        ConfirmationVoiceIntent.ALLOW -> deferred.complete(true)
                        ConfirmationVoiceIntent.CANCEL -> deferred.complete(false)
                        ConfirmationVoiceIntent.UNKNOWN -> {
                            _uiState.update {
                                it.copy(statusText = "Say \"yes allow\" or \"cancel\" (or tap a button).")
                            }
                        }
                    }
                },
                onError = {
                    // User can still tap Allow Once / Cancel on screen or overlay.
                },
            )
        }
    }

    private fun maybeAutoRelisten(settings: AppSettings) {
        if (!settings.continuousVoice || suppressAutoListenOnce) return
        relistenJob?.cancel()
        relistenJob = scope.launch {
            waitUntilQuiet()
            if (!suppressAutoListenOnce && _uiState.value.phase != AgentPhase.AWAITING_CONFIRMATION) {
                startVoiceCommand(fromAutoLoop = true)
            }
        }
    }

    private suspend fun waitUntilQuiet(maxWaitMs: Long = 10_000L) {
        delay(250L)
        var elapsed = 0L
        while (voiceController.isSpeaking.value && elapsed < maxWaitMs) {
            delay(150L)
            elapsed += 150L
        }
        delay(350L)
    }

    fun confirmPendingAction() {
        pendingDecision?.complete(true)
    }

    fun cancelPendingAction() {
        pendingDecision?.complete(false)
        clearHighlight()
    }

    fun startVoiceCommand(fromAutoLoop: Boolean = false) {
        if (!fromAutoLoop) {
            consecutiveSilentRetries = 0
            suppressAutoListenOnce = false
            stopImmediately(silent = true)
        }
        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            _uiState.update {
                it.copy(
                    phase = AgentPhase.LISTENING,
                    statusText = if (settings.continuousVoice) {
                        "Hands-free listening… (say \"ruko\" / \"stop\" to pause)"
                    } else {
                        "Listening… (${settings.languageMode.displayName})"
                    },
                    partialTranscript = "",
                )
            }
            voiceController.startListening(
                languageMode = settings.languageMode,
                onPartial = { partial ->
                    _uiState.update { it.copy(partialTranscript = partial) }
                },
                onFinal = { text ->
                    consecutiveSilentRetries = 0
                    _uiState.update { it.copy(partialTranscript = text) }
                    submitCommand(text)
                },
                onError = { msg ->
                    val isSilence = msg.contains("No speech", true) || msg.contains("Didn't catch", true)
                    if (settings.continuousVoice && !suppressAutoListenOnce && isSilence && consecutiveSilentRetries < 4) {
                        consecutiveSilentRetries++
                        relistenJob?.cancel()
                        relistenJob = scope.launch {
                            delay(650L)
                            if (!suppressAutoListenOnce) startVoiceCommand(fromAutoLoop = true)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                phase = AgentPhase.IDLE,
                                statusText = msg,
                                partialTranscript = "",
                            )
                        }
                    }
                },
            )
        }
    }

    fun stopImmediately(silent: Boolean = false) {
        if (!silent) suppressAutoListenOnce = true
        relistenJob?.cancel()
        relistenJob = null
        activeJob?.cancel()
        activeJob = null
        pendingDecision?.complete(false)
        pendingDecision = null
        voiceController.stopListening()
        voiceController.stopSpeaking()
        clearHighlight()
        if (!silent) {
            appendLog("Stopped", "User interrupted active task", ActionSource.LOCAL, RiskLevel.SAFE, LogOutcome.CANCELLED)
            _uiState.update {
                it.copy(
                    phase = AgentPhase.IDLE,
                    statusText = "Stopped.",
                    pendingConfirmation = null,
                    partialTranscript = "",
                )
            }
        }
    }

    fun showHighlight(bounds: NodeBounds, note: String, colorHex: String = "#38BDF8") {
        highlightClearJob?.cancel()
        val annotation = HighlightAnnotation(bounds, note, colorHex)
        _uiState.update { it.copy(activeHighlight = annotation) }
        highlightClearJob = scope.launch {
            delay(4500L)
            _uiState.update { state ->
                if (state.activeHighlight === annotation) state.copy(activeHighlight = null) else state
            }
        }
    }

    fun clearHighlight() {
        highlightClearJob?.cancel()
        highlightClearJob = null
        _uiState.update { it.copy(activeHighlight = null) }
    }

    fun setOverlayRunning(running: Boolean, sessionMinutes: Int = 5) {
        sessionTimerJob?.cancel()
        if (!running) {
            _uiState.update { it.copy(overlayRunning = false, sessionRemainingSec = 0) }
            return
        }
        val total = (sessionMinutes.coerceIn(1, 15)) * 60
        _uiState.update { it.copy(overlayRunning = true, sessionRemainingSec = total) }
        sessionTimerJob = scope.launch {
            var remaining = total
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _uiState.update { it.copy(sessionRemainingSec = remaining) }
            }
            // Auto-expire session cleanly just like a safety-bounded screen control session.
            _uiState.update { it.copy(overlayRunning = false, sessionRemainingSec = 0) }
        }
    }

    fun clearLog() {
        _uiState.update { it.copy(log = emptyList()) }
    }

    private fun respond(text: String, settings: AppSettings) {
        _uiState.update { it.copy(lastReply = text) }
        if (settings.speakReplies) {
            voiceController.speak(text, settings.languageMode)
        }
    }

    private fun appendLog(
        summary: String,
        detail: String,
        source: ActionSource,
        risk: RiskLevel,
        outcome: LogOutcome,
    ) {
        val entry = ActionLogEntry(
            id = logIdCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            summary = summary,
            detail = detail,
            source = source,
            risk = risk,
            outcome = outcome,
        )
        _uiState.update { it.copy(log = (listOf(entry) + it.log).take(80)) }
    }
}
