package com.skydive.agent

import com.skydive.agent.agent.ConfirmationVoiceIntent
import com.skydive.agent.agent.VoiceCommandHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandHelpersTest {

    @Test
    fun detectsEnglishAndHinglishStopPhrases() {
        assertTrue(VoiceCommandHelpers.isStopCommand("Stop listening"))
        assertTrue(VoiceCommandHelpers.isStopCommand("ruko"))
        assertTrue(VoiceCommandHelpers.isStopCommand("bas karo!"))
        assertTrue(VoiceCommandHelpers.isStopCommand("बंद करो"))
        assertFalse(VoiceCommandHelpers.isStopCommand("Open camera"))
    }

    @Test
    fun parsesVoiceConfirmationSafely() {
        // Explicit phrase required on high-stakes prompts (payments/deletes).
        assertEquals(ConfirmationVoiceIntent.UNKNOWN, VoiceCommandHelpers.parseConfirmation("yes", requireExplicitPhrase = true))
        assertEquals(ConfirmationVoiceIntent.ALLOW, VoiceCommandHelpers.parseConfirmation("yes allow", requireExplicitPhrase = true))
        assertEquals(ConfirmationVoiceIntent.ALLOW, VoiceCommandHelpers.parseConfirmation("haan kar do", requireExplicitPhrase = true))
        assertEquals(ConfirmationVoiceIntent.CANCEL, VoiceCommandHelpers.parseConfirmation("nahi cancel", requireExplicitPhrase = true))

        // Relaxed confirmation allows simple yes/haan.
        assertEquals(ConfirmationVoiceIntent.ALLOW, VoiceCommandHelpers.parseConfirmation("haan", requireExplicitPhrase = false))
    }
}
