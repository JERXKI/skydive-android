package com.skydive.agent

import com.skydive.agent.agent.ActionJsonParser
import com.skydive.agent.agent.AgentAction
import com.skydive.agent.agent.ScrollDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionJsonParserTest {

    @Test
    fun parsesFencedJsonWithMultipleActions() {
        val raw = """
            ```json
            {
              "thought": "Need to scroll down then highlight Dark mode",
              "say": "Scrolling to Dark mode",
              "actions": [
                {"type": "scroll", "direction": "DOWN"},
                {"type": "highlight", "node_id": 14, "text": "Dark theme", "note": "Tap here"}
              ],
              "done": false
            }
            ```
        """.trimIndent()

        val parsed = ActionJsonParser.parse(raw)
        assertFalse(parsed.isDone)
        assertEquals(2, parsed.actions.size)
        assertEquals(AgentAction.Scroll(ScrollDirection.DOWN), parsed.actions[0])
        assertTrue(parsed.actions[1] is AgentAction.HighlightElement)
    }

    @Test
    fun ignoresUnknownActionTypesAndHandlesPlainTextGracefully() {
        val unknown = """{"thought":"x","say":"ok","actions":[{"type":"self_destruct"},{"type":"done","summary":"All set"}],"done":true}"""
        val parsed = ActionJsonParser.parse(unknown)
        assertTrue(parsed.isDone)
        assertEquals(1, parsed.actions.size)
        assertEquals(AgentAction.Done("All set"), parsed.actions.single())

        val plain = ActionJsonParser.parse("Sorry, I cannot do that.")
        assertTrue(plain.isDone)
        assertEquals("Sorry, I cannot do that.", plain.say)
    }
}
