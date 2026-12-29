package com.skydive.agent.agent

/**
 * A single accessible UI node extracted from the foreground Android window.
 * Password node text is always redacted before leaving AccessibilityService.
 */
data class ScreenNode(
    val id: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val bounds: NodeBounds,
    val isClickable: Boolean,
    val isLongClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isChecked: Boolean?,
    val isPassword: Boolean,
) {
    val displayText: String
        get() = when {
            isPassword -> "[REDACTED]"
            text.isNotBlank() -> text.trim()
            contentDescription.isNotBlank() -> contentDescription.trim()
            else -> ""
        }

    val shortClass: String
        get() = className.substringAfterLast('.').ifBlank { "View" }

    fun matchesQuery(rawQuery: String): Boolean {
        if (isPassword) return false
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return false
        return displayText.lowercase().contains(q) ||
            contentDescription.lowercase().contains(q) ||
            viewId.substringAfterLast('/').lowercase().contains(q)
    }
}

data class ScreenSnapshot(
    val packageName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<ScreenNode>,
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun findById(id: Int): ScreenNode? = nodes.firstOrNull { it.id == id }

    fun findBestMatch(query: String): ScreenNode? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        // Prefer exact clickable matches, then exact any, then substring clickable, then substring any.
        val exact = nodes.filter { !it.isPassword && (it.displayText.equals(q, ignoreCase = true) || it.contentDescription.equals(q, ignoreCase = true)) }
        if (exact.isNotEmpty()) {
            return exact.firstOrNull { it.isClickable || it.isEditable } ?: exact.first()
        }
        val partial = nodes.filter { it.matchesQuery(q) }
        if (partial.isNotEmpty()) {
            return partial.firstOrNull { it.isClickable || it.isEditable }
                ?: partial.minByOrNull { it.displayText.length.takeIf { len -> len > 0 } ?: Int.MAX_VALUE }
        }
        return null
    }

    fun hasPasswordField(): Boolean = nodes.any { it.isPassword }

    fun toPromptText(maxChars: Int = 5500): String {
        val header = "Package: $packageName | Screen: ${screenWidth}x$screenHeight\n"
        val sb = StringBuilder(header)
        for (node in nodes) {
            val label = if (node.isPassword) "[REDACTED]" else node.displayText.replace("\n", " ").take(80)
            if (label.isEmpty() && !node.isEditable && !node.isScrollable) continue
            val flags = buildList {
                if (node.isClickable) add("click")
                if (node.isEditable) add("edit")
                if (node.isScrollable) add("scroll")
                if (node.isLongClickable) add("long")
                if (node.isPassword) add("password")
                if (node.isChecked != null) add(if (node.isChecked) "checked" else "unchecked")
            }.joinToString(",")
            val flagPart = if (flags.isNotEmpty()) " [$flags]" else ""
            val line = "[${node.id}] ${node.shortClass} \"$label\"$flagPart @(${node.bounds.left},${node.bounds.top},${node.bounds.right},${node.bounds.bottom})\n"
            if (sb.length + line.length > maxChars) {
                sb.append("... (truncated)\n")
                break
            }
            sb.append(line)
        }
        return sb.toString()
    }

    fun summarizeForUser(maxItems: Int = 10): String {
        val meaningful = nodes
            .filter { !it.isPassword && it.displayText.isNotBlank() }
            .map { it.displayText }
            .distinct()
            .take(maxItems)
        if (meaningful.isEmpty()) {
            return "I couldn't read visible text on $packageName."
        }
        return "On $packageName, I see: ${meaningful.joinToString(", ")}."
    }

    companion object {
        fun redactText(value: CharSequence?, isPassword: Boolean): String {
            if (isPassword) return "[REDACTED]"
            return value?.toString()?.trim().orEmpty()
        }
    }
}
