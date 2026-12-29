package com.skydive.agent

import com.skydive.agent.agent.NodeBounds
import com.skydive.agent.agent.ScreenNode
import com.skydive.agent.agent.ScreenSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSnapshotTest {

    @Test
    fun redactsPasswordFieldsAndPreventsMatchingThem() {
        assertEquals("[REDACTED]", ScreenSnapshot.redactText("hunter2", isPassword = true))
        val snapshot = ScreenSnapshot(
            packageName = "com.example.login",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                ScreenNode(1, "hunter2", "Password field", "pw", "EditText", NodeBounds(0, 0, 500, 100), true, false, true, false, null, isPassword = true),
                ScreenNode(2, "Sign In", "", "btn_login", "Button", NodeBounds(0, 150, 500, 260), true, false, false, false, null, isPassword = false),
            ),
        )

        assertTrue(snapshot.hasPasswordField())
        val prompt = snapshot.toPromptText()
        assertFalse(prompt.contains("hunter2"))
        assertTrue(prompt.contains("[REDACTED]"))
        assertNull(snapshot.findBestMatch("hunter2"))
        assertEquals(2, snapshot.findBestMatch("sign in")?.id)
    }
}
