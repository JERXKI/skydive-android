package com.skydive.agent.agent

enum class ConfirmationVoiceIntent {
    ALLOW,
    CANCEL,
    UNKNOWN,
}

/**
 * Pure-Kotlin helpers for hands-free voice stop words and confirmation replies
 * in English, Romanized Hinglish, and Hindi (Devanagari).
 */
object VoiceCommandHelpers {

    private val stopPhrases = setOf(
        "stop",
        "stop listening",
        "stop skydive",
        "quiet",
        "silence",
        "exit",
        "ruko",
        "ruk jao",
        "bas",
        "bas karo",
        "chup",
        "chup ho jao",
        "band karo",
        "listen band karo",
        "रुको",
        "बस",
        "बंद करो",
        "चुप",
    )

    private val cancelWords = setOf(
        "cancel",
        "no",
        "nope",
        "reject",
        "abort",
        "stop",
        "don't",
        "dont",
        "nahi",
        "na",
        "mat karo",
        "rehne do",
        "ruko",
        "नहीं",
        "कैंसल",
        "रद्द",
        "मत करो",
        "रुको",
    )

    private val strictAllowPhrases = setOf(
        "confirm",
        "yes confirm",
        "allow",
        "allow once",
        "yes allow",
        "approve",
        "proceed",
        "go ahead",
        "haan confirm",
        "haan allow",
        "haan kar do",
        "kar do",
        "kardo",
        "हाँ कर दो",
        "कर दो",
        "अनुमति",
    )

    fun isStopCommand(text: String): Boolean {
        val cleaned = normalize(text)
        return cleaned in stopPhrases ||
            cleaned.startsWith("stop listening") ||
            cleaned.startsWith("ruko skydive")
    }

    fun parseConfirmation(text: String, requireExplicitPhrase: Boolean): ConfirmationVoiceIntent {
        val cleaned = normalize(text)
        if (cleaned.isEmpty()) return ConfirmationVoiceIntent.UNKNOWN
        if (cleaned in cancelWords || cancelWords.any { cleaned.startsWith("$it ") || cleaned.endsWith(" $it") }) {
            return ConfirmationVoiceIntent.CANCEL
        }
        if (cleaned in strictAllowPhrases || strictAllowPhrases.any { cleaned.contains(it) }) {
            return ConfirmationVoiceIntent.ALLOW
        }
        if (!requireExplicitPhrase && cleaned in setOf("yes", "yeah", "ok", "okay", "haan", "ha", "हाँ", "हां")) {
            return ConfirmationVoiceIntent.ALLOW
        }
        return ConfirmationVoiceIntent.UNKNOWN
    }

    private fun normalize(text: String): String =
        text.trim()
            .lowercase()
            .replace(Regex("[.,!?।\"']"), "")
            .replace(Regex("\\s+"), " ")
}
