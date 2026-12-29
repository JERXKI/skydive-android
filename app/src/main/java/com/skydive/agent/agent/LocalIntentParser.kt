package com.skydive.agent.agent

data class LocalParseResult(
    val actions: List<AgentAction>,
    val reply: String,
    val matched: Boolean,
) {
    companion object {
        val UNMATCHED = LocalParseResult(emptyList(), "", matched = false)
    }
}

/**
 * Fast, offline intent parser supporting English, Romanized Hinglish, and Hindi (Devanagari).
 * Handles common phone actions instantly with zero network latency or API key required.
 */
object LocalIntentParser {

    private val hindiDigits = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9',
    )

    private val appAliases = mapOf(
        "कैमरा" to "camera",
        "यूट्यूब" to "youtube",
        "व्हाट्सएप" to "whatsapp",
        "मैप्स" to "maps",
        "नक्शा" to "maps",
        "सेटिंग्स" to "settings",
        "सेटिंग" to "settings",
        "कैलकुलेटर" to "calculator",
        "गैलरी" to "gallery",
        "फोटो" to "photos",
        "घड़ी" to "clock",
        "ब्राउज़र" to "chrome",
        "म्यूजिक" to "music",
        "गाना" to "music",
        "स्पॉटिफाई" to "spotify",
        "फोन" to "phone",
        "कॉल" to "phone",
        "मैसेज" to "messages",
        "इंस्टाग्राम" to "instagram",
        "टेलीग्राम" to "telegram",
    )

    fun parse(rawInput: String): LocalParseResult {
        val normalized = normalizeDigits(rawInput.trim())
        if (normalized.isEmpty()) return LocalParseResult.UNMATCHED
        val lower = normalized.lowercase().replace(Regex("\\s+"), " ")

        // 1. Flashlight / Torch (English + Hinglish + Hindi)
        parseFlashlight(lower)?.let { return it }

        // 2. Timer
        parseTimer(lower)?.let { return it }

        // 3. Alarm
        parseAlarm(lower)?.let { return it }

        // 4. System status (battery / time / date)
        parseStatus(lower)?.let { return it }

        // 5. Navigation / Global gestures
        parseNavigation(lower)?.let { return it }

        // 6. Highlight / Guide user visually on screen
        parseHighlight(normalized, lower)?.let { return it }

        // 7. Tap / click element on screen
        parseTap(normalized, lower)?.let { return it }

        // 8. Type text
        parseTypeText(normalized, lower)?.let { return it }

        // 9. SMS / Email draft / Phone dial
        parseCommunication(normalized, lower)?.let { return it }

        // 10. Settings panels
        parseSettings(lower)?.let { return it }

        // 11. Web search
        parseWebSearch(normalized, lower)?.let { return it }

        // 12. Open app (last among open-verbs so "open wifi settings" routes to settings first)
        parseOpenApp(normalized, lower)?.let { return it }

        return LocalParseResult.UNMATCHED
    }

    private fun parseFlashlight(lower: String): LocalParseResult? {
        val mentionsLight = listOf("flashlight", "flash light", "torch", "टॉर्च", "फ्लैशलाइट")
            .any { lower.contains(it) }
        if (!mentionsLight) return null
        val turnOff = listOf("off", "band", "बंद", "disable", "stop").any { lower.contains(it) }
        val turnOn = listOf("on", "chalu", "chalao", "jalao", "जलाओ", "चालू", "enable", "start").any { lower.contains(it) }
        return when {
            turnOff && !turnOn -> LocalParseResult(
                actions = listOf(AgentAction.ToggleFlashlight(false)),
                reply = "Turning off the flashlight.",
                matched = true,
            )
            turnOn && !turnOff -> LocalParseResult(
                actions = listOf(AgentAction.ToggleFlashlight(true)),
                reply = "Turning on the flashlight.",
                matched = true,
            )
            else -> LocalParseResult(
                actions = listOf(AgentAction.ToggleFlashlight(null)),
                reply = "Toggling the flashlight.",
                matched = true,
            )
        }
    }

    private fun parseTimer(lower: String): LocalParseResult? {
        if (!lower.contains("timer") && !lower.contains("टाइमर")) return null
        val pattern = Regex("(\\d+)\\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m|seconds?|secs?|sec|s|घंटे|घंटा|मिनट|सेकंड)")
        val matches = pattern.findAll(lower).toList()
        if (matches.isEmpty()) return null
        var totalSeconds = 0
        for (match in matches) {
            val amount = match.groupValues[1].toIntOrNull() ?: continue
            val unit = match.groupValues[2]
            totalSeconds += when {
                unit.startsWith("h") || unit.startsWith("घं") -> amount * 3600
                unit.startsWith("m") || unit.startsWith("मि") -> amount * 60
                else -> amount
            }
        }
        if (totalSeconds <= 0) return null
        val labelMatch = Regex("(?:for|called|named|label)\\s+([a-zA-Z0-9\\s]{2,24})$").find(lower)
        val label = labelMatch?.groupValues?.get(1)?.trim()?.takeIf { !it.matches(Regex("\\d+.*")) }
            ?: "Skydive Timer"
        return LocalParseResult(
            actions = listOf(AgentAction.SetTimer(totalSeconds, label)),
            reply = "Setting a timer for ${formatTimerReply(totalSeconds)}.",
            matched = true,
        )
    }

    private fun parseAlarm(lower: String): LocalParseResult? {
        if (!lower.contains("alarm") && !lower.contains("अलार्म")) return null
        val timeRegex = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|baje|बजे)?")
        val match = timeRegex.find(lower) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val suffix = match.groupValues[3]
        if (minute !in 0..59) return null
        val isEvening = lower.contains("pm") || lower.contains("shaam") || lower.contains("raat") || lower.contains("शाम") || lower.contains("रात")
        val isMorning = lower.contains("am") || lower.contains("subah") || lower.contains("सुबह")
        when {
            suffix.startsWith("p") || (isEvening && hour in 1..11) -> {
                if (hour in 1..11) hour += 12
            }
            suffix.startsWith("a") || (isMorning && hour == 12) -> {
                if (hour == 12) hour = 0
            }
        }
        if (hour !in 0..23) return null
        return LocalParseResult(
            actions = listOf(AgentAction.SetAlarm(hour, minute)),
            reply = "Setting an alarm for %02d:%02d.".format(hour, minute),
            matched = true,
        )
    }

    private fun parseStatus(lower: String): LocalParseResult? {
        if (listOf("battery", "charge", "charging", "बैटरी", "चार्ज").any { lower.contains(it) } &&
            !lower.contains("settings") && !lower.contains("सेटिंग")
        ) {
            return LocalParseResult(
                actions = listOf(AgentAction.ReadBattery(includeTemp = true)),
                reply = "Checking your battery level.",
                matched = true,
            )
        }
        if (listOf("what time", "current time", "kitne baje", "samay", "time batao", "आज की तारीख", "what date", "today's date", "समय").any { lower.contains(it) }) {
            return LocalParseResult(
                actions = listOf(AgentAction.ReadDateTime()),
                reply = "Checking the current date and time.",
                matched = true,
            )
        }
        if (listOf("what's on my screen", "whats on my screen", "read screen", "read the screen", "screen padho", "स्क्रीन पढ़ो", "screen par kya hai").any { lower.contains(it) }) {
            return LocalParseResult(
                actions = listOf(AgentAction.ReadScreen()),
                reply = "Reading the visible screen.",
                matched = true,
            )
        }
        return null
    }

    private fun parseNavigation(lower: String): LocalParseResult? {
        return when {
            lower in setOf("back", "go back", "piche", "piche jao", "peeche jao", "वापस जाओ", "पीछे") ->
                LocalParseResult(listOf(AgentAction.PressBack), "Going back.", true)

            lower in setOf("home", "go home", "home screen", "होम", "home jao") ->
                LocalParseResult(listOf(AgentAction.PressHome), "Going to the home screen.", true)

            lower in setOf("recents", "recent apps", "open recents", "app switcher") ->
                LocalParseResult(listOf(AgentAction.OpenRecents), "Opening recent apps.", true)

            listOf("notification", "notifications dikhao", "open notifications", "नोटिफिकेशन").any { lower.contains(it) } ->
                LocalParseResult(listOf(AgentAction.OpenNotifications), "Opening notifications.", true)

            listOf("scroll down", "neeche scroll", "niche scroll", "scroll niche", "नीचे स्क्रॉल").any { lower.contains(it) } ->
                LocalParseResult(listOf(AgentAction.Scroll(ScrollDirection.DOWN)), "Scrolling down.", true)

            listOf("scroll up", "upar scroll", "scroll upar", "ऊपर स्क्रॉल").any { lower.contains(it) } ->
                LocalParseResult(listOf(AgentAction.Scroll(ScrollDirection.UP)), "Scrolling up.", true)

            listOf("scroll left", "baaye scroll", "बाएं स्क्रॉल").any { lower.contains(it) } ->
                LocalParseResult(listOf(AgentAction.Scroll(ScrollDirection.LEFT)), "Scrolling left.", true)

            listOf("scroll right", "daaye scroll", "दाएं स्क्रॉल").any { lower.contains(it) } ->
                LocalParseResult(listOf(AgentAction.Scroll(ScrollDirection.RIGHT)), "Scrolling right.", true)

            else -> null
        }
    }

    private fun parseHighlight(original: String, lower: String): LocalParseResult? {
        val patterns = listOf(
            Regex("^(?:highlight|circle|point to|show me where)\\s+(.+?)(?:\\s+is)?$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:kahan hai|dikhao|highlight karo)$", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            val m = p.find(original) ?: continue
            val target = cleanQuotes(m.groupValues[1])
            if (target.isNotBlank() && !lower.startsWith("show me notifications")) {
                return LocalParseResult(
                    actions = listOf(AgentAction.HighlightElement(targetText = target, note = target)),
                    reply = "Highlighting $target on your screen.",
                    matched = true,
                )
            }
        }
        return null
    }

    private fun parseTap(original: String, lower: String): LocalParseResult? {
        val patterns = listOf(
            Regex("^(?:tap|click|press|hit|select)\\s+(?:on\\s+|the\\s+)?(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:par click karo|pe click karo|par tap karo|pe tap karo|dabao|दबाओ)$", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            val m = p.find(original) ?: continue
            val target = cleanQuotes(m.groupValues[1])
            if (target.isNotBlank() && target.lowercase() !in setOf("back", "home")) {
                return LocalParseResult(
                    actions = listOf(AgentAction.TapNode(targetText = target, label = "Tap \"$target\"")),
                    reply = "Tapping $target.",
                    matched = true,
                )
            }
        }
        return null
    }

    private fun parseTypeText(original: String, lower: String): LocalParseResult? {
        if (!lower.startsWith("type ") && !lower.startsWith("enter ") && !lower.startsWith("likho ")) return null
        val content = original.replaceFirst(Regex("^(?:type|enter|likho)\\s+", RegexOption.IGNORE_CASE), "").trim()
        if (content.isBlank()) return null
        return LocalParseResult(
            actions = listOf(AgentAction.TypeText(text = cleanQuotes(content))),
            reply = "Typing your text.",
            matched = true,
        )
    }

    private fun parseCommunication(original: String, lower: String): LocalParseResult? {
        // Dial phone number
        val dialRegex = Regex("^(?:call|dial|phone)\\s+([+\\d][\\d\\s\\-()]{4,})$", RegexOption.IGNORE_CASE)
        dialRegex.find(original)?.let { m ->
            val number = m.groupValues[1].trim()
            return LocalParseResult(
                actions = listOf(AgentAction.DialNumber(number)),
                reply = "Opening the dialer with $number. Tap call to confirm.",
                matched = true,
            )
        }

        // Draft SMS
        val smsRegex = Regex("^(?:draft sms|text|sms|message)\\s+(?:to\\s+)?([^:]+?)(?:\\s+saying\\s+|:\\s*)(.+)$", RegexOption.IGNORE_CASE)
        smsRegex.find(original)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val body = cleanQuotes(m.groupValues[2])
            return LocalParseResult(
                actions = listOf(AgentAction.DraftSms(recipient, body)),
                reply = "Ready to draft an SMS to $recipient.",
                matched = true,
            )
        }

        // Draft Email
        val emailRegex = Regex("^(?:draft email|email|mail)\\s+(?:to\\s+)?([\\w.+\\-]+@[\\w.\\-]+)(?:\\s+(?:about|subject)\\s+([^:]+?))?(?:\\s+saying\\s+|:\\s*)(.+)$", RegexOption.IGNORE_CASE)
        emailRegex.find(original)?.let { m ->
            val to = m.groupValues[1].trim()
            val subject = m.groupValues[2].trim().ifBlank { "Message from Skydive" }
            val body = cleanQuotes(m.groupValues[3])
            return LocalParseResult(
                actions = listOf(AgentAction.DraftEmail(to, subject, body)),
                reply = "Ready to draft an email to $to.",
                matched = true,
            )
        }

        // Simple Hindi/Hinglish SMS draft cue
        if (lower.startsWith("sms draft")) {
            return LocalParseResult(
                actions = listOf(AgentAction.DraftSms("", "")),
                reply = "Opening an SMS draft.",
                matched = true,
            )
        }
        return null
    }

    private fun parseSettings(lower: String): LocalParseResult? {
        val mentionsSettingsOrWifi = listOf(
            "wifi", "wi-fi", "internet", "bluetooth", "dark mode",
            "display", "sound", "volume", "accessibility", "location",
            "gps", "battery settings", "settings", "सेटिंग", "वाईफाई",
        ).any { lower.contains(it) }
        if (!mentionsSettingsOrWifi) return null

        val section = when {
            lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("वाईफाई") || lower.contains("internet") -> SettingsSection.WIFI
            lower.contains("bluetooth") -> SettingsSection.BLUETOOTH
            lower.contains("battery") -> SettingsSection.BATTERY
            lower.contains("dark mode") || lower.contains("display") || lower.contains("brightness") -> SettingsSection.DISPLAY
            lower.contains("sound") || lower.contains("volume") -> SettingsSection.SOUND
            lower.contains("accessibility") -> SettingsSection.ACCESSIBILITY
            lower.contains("location") || lower.contains("gps") -> SettingsSection.LOCATION
            lower.contains("app settings") || lower.contains("manage apps") -> SettingsSection.APPS
            lower.contains("settings") || lower.contains("सेटिंग") -> SettingsSection.MAIN
            else -> return null
        }

        // Only handle if user is expressing an open/toggle/turn-on/where intent.
        val isActionVerb = listOf("open", "kholo", "khol", "show", "toggle", "turn", "enable", "disable", "on", "off", "chalu", "band", "खोलो", "सेटिंग", "where")
            .any { lower.contains(it) } || lower == "settings" || lower == "wifi"
        if (!isActionVerb) return null

        return LocalParseResult(
            actions = listOf(AgentAction.OpenSettings(section)),
            reply = "Opening ${section.name.lowercase()} settings.",
            matched = true,
        )
    }

    private fun parseWebSearch(original: String, lower: String): LocalParseResult? {
        val patterns = listOf(
            Regex("^(?:search(?: the web| google)? for|google|look up)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:search karo|google karo|सर्च करो)$", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            val m = p.find(original) ?: continue
            val query = cleanQuotes(m.groupValues[1])
            if (query.isNotBlank()) {
                return LocalParseResult(
                    actions = listOf(AgentAction.SearchWeb(query)),
                    reply = "Searching for $query.",
                    matched = true,
                )
            }
        }
        return null
    }

    private fun parseOpenApp(original: String, lower: String): LocalParseResult? {
        val patterns = listOf(
            Regex("^(?:open|launch|start)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:kholo|khol do|chalao|open karo|खोलो|खोल दो|चलाओ)$", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            val m = p.find(original) ?: continue
            val rawTarget = cleanQuotes(m.groupValues[1])
            val resolved = appAliases[rawTarget] ?: appAliases[rawTarget.lowercase()] ?: rawTarget
            if (resolved.isNotBlank() && resolved.split(" ").size <= 3 && !lower.contains(" and ")) {
                return LocalParseResult(
                    actions = listOf(AgentAction.OpenApp(resolved)),
                    reply = "Opening $resolved.",
                    matched = true,
                )
            }
        }
        return null
    }

    private fun normalizeDigits(input: String): String = buildString(input.length) {
        for (ch in input) {
            append(hindiDigits[ch] ?: ch)
        }
    }

    private fun cleanQuotes(input: String): String =
        input.trim().trim('"', '\'', '“', '”', '।', '.')

    private fun formatTimerReply(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildList {
            if (h > 0) add("$h hour${if (h == 1) "" else "s"}")
            if (m > 0) add("$m minute${if (m == 1) "" else "s"}")
            if (s > 0 || isEmpty()) add("$s second${if (s == 1) "" else "s"}")
        }.joinToString(" ")
    }
}
