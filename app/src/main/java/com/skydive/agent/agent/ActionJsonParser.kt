package com.skydive.agent.agent

import org.json.JSONArray
import org.json.JSONObject

data class LlmTurnResponse(
    val thought: String,
    val say: String,
    val actions: List<AgentAction>,
    val isDone: Boolean,
)

/**
 * Parses structured JSON responses from Gemini or OpenAI-compatible providers
 * into validated, typed [AgentAction] objects.
 */
object ActionJsonParser {

    fun parse(rawText: String): LlmTurnResponse {
        val jsonSlice = extractJsonObject(rawText)
            ?: return LlmTurnResponse(
                thought = "Model returned non-JSON text",
                say = rawText.trim().take(240),
                actions = listOf(AgentAction.Done(rawText.trim().take(240))),
                isDone = true,
            )

        val root = JSONObject(jsonSlice)
        val thought = root.optString("thought", "").trim()
        val say = root.optString("say", "").trim()
        val doneFlag = root.optBoolean("done", false)
        val actionsJson = root.optJSONArray("actions") ?: JSONArray()
        val actions = mutableListOf<AgentAction>()

        for (i in 0 until actionsJson.length()) {
            val obj = actionsJson.optJSONObject(i) ?: continue
            parseAction(obj)?.let { actions.add(it) }
        }

        val hasDoneAction = actions.any { it is AgentAction.Done || it is AgentAction.AskUser }
        return LlmTurnResponse(
            thought = thought,
            say = say,
            actions = actions,
            isDone = doneFlag || hasDoneAction || actions.isEmpty(),
        )
    }

    private fun parseAction(obj: JSONObject): AgentAction? {
        return when (obj.optString("type").trim().lowercase()) {
            "open_app" -> {
                val app = obj.optString("app").trim()
                if (app.isEmpty()) null else AgentAction.OpenApp(app, obj.optString("package").takeIf { it.isNotBlank() })
            }
            "set_timer" -> {
                val secs = obj.optInt("seconds", 0)
                if (secs <= 0) null else AgentAction.SetTimer(secs, obj.optString("title", "Skydive Timer"))
            }
            "set_alarm" -> {
                val hour = obj.optInt("hour", -1)
                val minute = obj.optInt("minute", 0)
                if (hour !in 0..23 || minute !in 0..59) null else AgentAction.SetAlarm(hour, minute, obj.optString("title", "Skydive Alarm"))
            }
            "flashlight" -> {
                val enabled = if (obj.has("enabled") && !obj.isNull("enabled")) obj.optBoolean("enabled") else null
                AgentAction.ToggleFlashlight(enabled)
            }
            "open_settings" -> {
                val secName = obj.optString("section", "MAIN").trim().uppercase()
                val section = runCatching { SettingsSection.valueOf(secName) }.getOrDefault(SettingsSection.MAIN)
                AgentAction.OpenSettings(section)
            }
            "dial" -> obj.optString("number").trim().takeIf { it.isNotEmpty() }?.let { AgentAction.DialNumber(it) }
            "draft_sms" -> AgentAction.DraftSms(obj.optString("to"), obj.optString("body"))
            "draft_email" -> AgentAction.DraftEmail(obj.optString("to"), obj.optString("subject"), obj.optString("body"))
            "search_web" -> obj.optString("query").trim().takeIf { it.isNotEmpty() }?.let { AgentAction.SearchWeb(it) }
            "copy_text" -> obj.optString("text").takeIf { it.isNotEmpty() }?.let { AgentAction.CopyText(it) }
            "read_battery" -> AgentAction.ReadBattery(includeTemp = true)
            "read_time" -> AgentAction.ReadDateTime()
            "read_screen" -> AgentAction.ReadScreen()
            "tap" -> {
                val nodeId = if (obj.has("node_id") && !obj.isNull("node_id")) obj.optInt("node_id") else null
                val targetText = obj.optString("text").takeIf { it.isNotBlank() }
                val x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x") else null
                val y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y") else null
                if (nodeId == null && targetText == null && (x == null || y == null)) null
                else AgentAction.TapNode(nodeId = nodeId, targetText = targetText, x = x, y = y)
            }
            "long_press" -> {
                val nodeId = if (obj.has("node_id") && !obj.isNull("node_id")) obj.optInt("node_id") else null
                val targetText = obj.optString("text").takeIf { it.isNotBlank() }
                val x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x") else null
                val y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y") else null
                if (nodeId == null && targetText == null && (x == null || y == null)) null
                else AgentAction.LongPressNode(nodeId = nodeId, targetText = targetText, x = x, y = y)
            }
            "type" -> {
                val text = obj.optString("text")
                if (text.isEmpty()) null else AgentAction.TypeText(
                    nodeId = if (obj.has("node_id") && !obj.isNull("node_id")) obj.optInt("node_id") else null,
                    targetText = obj.optString("target").takeIf { it.isNotBlank() },
                    text = text,
                    clearFirst = obj.optBoolean("clear_first", false),
                )
            }
            "scroll" -> {
                val dir = runCatching { ScrollDirection.valueOf(obj.optString("direction", "DOWN").uppercase()) }
                    .getOrDefault(ScrollDirection.DOWN)
                AgentAction.Scroll(dir)
            }
            "back" -> AgentAction.PressBack
            "home" -> AgentAction.PressHome
            "recents" -> AgentAction.OpenRecents
            "notifications" -> AgentAction.OpenNotifications
            "highlight" -> {
                val note = obj.optString("note", obj.optString("text", "Here")).trim()
                val nodeId = if (obj.has("node_id") && !obj.isNull("node_id")) obj.optInt("node_id") else null
                val targetText = obj.optString("text").takeIf { it.isNotBlank() }
                val color = obj.optString("color", "#38BDF8").ifBlank { "#38BDF8" }
                AgentAction.HighlightElement(nodeId = nodeId, targetText = targetText, note = note, colorHex = color)
            }
            "speak" -> obj.optString("message").takeIf { it.isNotBlank() }?.let { AgentAction.Speak(it) }
            "ask_user" -> obj.optString("question").takeIf { it.isNotBlank() }?.let { AgentAction.AskUser(it) }
            "wait" -> AgentAction.WaitMs(obj.optLong("ms", 800L).coerceIn(100L, 5000L))
            "done" -> AgentAction.Done(obj.optString("summary", "Done.").ifBlank { "Done." })
            else -> null
        }
    }

    internal fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        if (start == -1) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until trimmed.length) {
            val ch = trimmed[i]
            if (escape) {
                escape = false
                continue
            }
            if (ch == '\\' && inString) {
                escape = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return trimmed.substring(start, i + 1)
                }
            }
        }
        return null
    }
}
