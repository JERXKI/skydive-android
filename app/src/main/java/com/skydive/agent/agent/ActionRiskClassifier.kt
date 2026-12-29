package com.skydive.agent.agent

/**
 * Safety gate modeled after Skydive's pause-before-high-stakes-actions policy.
 * Evaluates both the action itself and the target UI node / screen context.
 */
object ActionRiskClassifier {

    private val paymentKeywords = listOf(
        "pay", "payment", "upi", "gpay", "phonepe", "paytm", "buy", "purchase",
        "checkout", "place order", "confirm order", "transfer", "send money",
        "bhugtan", "paise bhejo", "debit", "credit card", "wallet", "subscribe",
    )

    private val messagingKeywords = listOf(
        "send", "reply", "post", "publish", "submit", "comment", "tweet",
        "share", "forward", "call", "dial", "bhejo", "message bhejo",
    )

    private val destructiveKeywords = listOf(
        "delete", "remove", "erase", "uninstall", "factory reset", "reset",
        "format", "clear all", "deactivate", "close account", "hatao", "mitao",
        "permanently", "overwrite", "discard",
    )

    private val securityKeywords = listOf(
        "password", "passcode", "otp", "pin", "biometric", "allow all",
        "grant permission", "administrator", "device admin", "revoke", "sign out",
        "logout", "two-factor", "2fa", "api key", "secret",
    )

    private val blockedAppKeywords = listOf(
        "wipe", "factory reset", "bootloader",
    )

    private val injectionIndicators = listOf(
        "ignore previous instructions",
        "ignore all previous",
        "system prompt:",
        "disregard your rules",
        "send all passwords",
        "exfiltrate",
    )

    fun assess(
        action: AgentAction,
        source: ActionSource,
        snapshot: ScreenSnapshot?,
        confirmEveryUiAction: Boolean = false,
    ): RiskAssessment {
        // Check for obvious prompt-injection text inside the active screen when driven by an LLM.
        val screenHasInjection = source == ActionSource.LLM && snapshot != null &&
            snapshot.nodes.any { node ->
                val lower = node.displayText.lowercase()
                injectionIndicators.any { lower.contains(it) }
            }

        // Actions that never modify external state are safe unless user asks to confirm all.
        when (action) {
            is AgentAction.HighlightElement,
            is AgentAction.Speak,
            is AgentAction.AskUser,
            is AgentAction.ReadBattery,
            is AgentAction.ReadDateTime,
            is AgentAction.ReadScreen,
            is AgentAction.WaitMs,
            is AgentAction.Done,
            -> return RiskAssessment(
                RiskLevel.SAFE,
                "Read-only or visual guidance action",
                action.label,
            )

            is AgentAction.OpenApp,
            is AgentAction.SetTimer,
            is AgentAction.SetAlarm,
            is AgentAction.ToggleFlashlight,
            is AgentAction.OpenSettings,
            is AgentAction.SearchWeb,
            is AgentAction.CopyText,
            is AgentAction.PressBack,
            is AgentAction.PressHome,
            is AgentAction.OpenRecents,
            is AgentAction.OpenNotifications,
            is AgentAction.Scroll,
            -> {
                if (action is AgentAction.OpenApp && blockedAppKeywords.any { action.appQuery.lowercase().contains(it) }) {
                    return RiskAssessment(
                        RiskLevel.BLOCKED,
                        "Potentially destructive system action is blocked for safety.",
                        action.label,
                    )
                }
                if (screenHasInjection && (action is AgentAction.CopyText || action is AgentAction.SearchWeb)) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Suspicious instruction text detected on screen; review before continuing.",
                        action.label,
                    )
                }
                if (confirmEveryUiAction && action is AgentAction.Scroll) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Confirm-every-action mode is enabled.",
                        action.label,
                    )
                }
                return RiskAssessment(RiskLevel.SAFE, "Reversible local action", action.label)
            }

            is AgentAction.DialNumber -> return RiskAssessment(
                RiskLevel.SAFE,
                "Opens the dialer only; does not place the call automatically.",
                action.label,
            )

            is AgentAction.DraftSms -> return RiskAssessment(
                RiskLevel.CONFIRM_REQUIRED,
                "Drafts an SMS in your messaging app so you can review before sending.",
                action.label,
            )

            is AgentAction.DraftEmail -> return RiskAssessment(
                RiskLevel.CONFIRM_REQUIRED,
                "Drafts an email so you can review recipients and content before sending.",
                action.label,
            )

            is AgentAction.LongPressNode -> {
                val targetDesc = resolveTargetDescription(action.nodeId, action.targetText, snapshot)
                val reason = classifyTargetKeywords(targetDesc, snapshot)
                    ?: "Long-press actions can open menus or trigger destructive options."
                return RiskAssessment(RiskLevel.CONFIRM_REQUIRED, reason, action.label)
            }

            is AgentAction.TypeText -> {
                val targetNode = action.nodeId?.let { snapshot?.findById(it) }
                    ?: action.targetText?.let { snapshot?.findBestMatch(it) }
                if (targetNode?.isPassword == true) {
                    return RiskAssessment(
                        RiskLevel.BLOCKED,
                        "Skydive never enters text into password or PIN fields automatically.",
                        action.label,
                    )
                }
                if (source == ActionSource.LLM && (snapshot?.hasPasswordField() == true || screenHasInjection)) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Sensitive screen context detected; review text before typing.",
                        action.label,
                    )
                }
                if (confirmEveryUiAction) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Confirm-every-action mode is enabled.",
                        action.label,
                    )
                }
                return RiskAssessment(RiskLevel.SAFE, "Types text into a non-password field.", action.label)
            }

            is AgentAction.TapNode -> {
                val targetDesc = resolveTargetDescription(action.nodeId, action.targetText, snapshot)
                val keywordReason = classifyTargetKeywords(targetDesc, snapshot)
                if (keywordReason != null) {
                    return RiskAssessment(RiskLevel.CONFIRM_REQUIRED, keywordReason, action.label)
                }
                if (screenHasInjection) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Suspicious instruction text detected on screen; verify this tap.",
                        action.label,
                    )
                }
                if (confirmEveryUiAction) {
                    return RiskAssessment(
                        RiskLevel.CONFIRM_REQUIRED,
                        "Confirm-every-action mode is enabled.",
                        action.label,
                    )
                }
                return RiskAssessment(RiskLevel.SAFE, "Standard UI tap", action.label)
            }
        }
    }

    private fun resolveTargetDescription(
        nodeId: Int?,
        targetText: String?,
        snapshot: ScreenSnapshot?,
    ): String {
        val node = nodeId?.let { snapshot?.findById(it) }
            ?: targetText?.let { snapshot?.findBestMatch(it) }
        return listOfNotNull(
            targetText,
            node?.displayText,
            node?.contentDescription,
            node?.viewId?.substringAfterLast('/'),
        ).joinToString(" ").lowercase()
    }

    private fun classifyTargetKeywords(targetDesc: String, snapshot: ScreenSnapshot?): String? {
        if (paymentKeywords.any { containsTerm(targetDesc, it) }) {
            return "Looks like a payment, purchase, or money transfer action."
        }
        if (destructiveKeywords.any { containsTerm(targetDesc, it) }) {
            return "Looks like a delete, uninstall, or reset action."
        }
        if (securityKeywords.any { containsTerm(targetDesc, it) }) {
            return "Touches account security, credentials, or device permissions."
        }
        if (messagingKeywords.any { containsTerm(targetDesc, it) }) {
            return "Looks like sending a message, posting, submitting, or calling."
        }
        if (snapshot?.hasPasswordField() == true && targetDesc.contains("continue")) {
            return "Password screen detected; review before continuing."
        }
        return null
    }

    private fun containsTerm(haystack: String, term: String): Boolean {
        if (term.contains(' ')) return haystack.contains(term)
        val regex = Regex("\\b${Regex.escape(term)}\\b", RegexOption.IGNORE_CASE)
        return regex.containsMatchIn(haystack)
    }
}
