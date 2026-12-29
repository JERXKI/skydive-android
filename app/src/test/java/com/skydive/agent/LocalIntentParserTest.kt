package com.skydive.agent

import com.skydive.agent.agent.AgentAction
import com.skydive.agent.agent.LocalIntentParser
import com.skydive.agent.agent.ScrollDirection
import com.skydive.agent.agent.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalIntentParserTest {

    @Test
    fun parsesEnglishAndHinglishOpenApp() {
        val en = LocalIntentParser.parse("Open YouTube")
        assertTrue(en.matched)
        assertEquals(AgentAction.OpenApp("YouTube"), en.actions.single())

        val hinglish = LocalIntentParser.parse("Camera kholo")
        assertTrue(hinglish.matched)
        assertEquals(AgentAction.OpenApp("Camera"), hinglish.actions.single())

        val hindi = LocalIntentParser.parse("कैमरा खोलो")
        assertTrue(hindi.matched)
        assertEquals(AgentAction.OpenApp("camera"), hindi.actions.single())
    }

    @Test
    fun parsesTimersAndAlarmsIncludingHindiDigits() {
        val timer = LocalIntentParser.parse("Set a 5 minute timer")
        assertTrue(timer.matched)
        assertEquals(300, (timer.actions.single() as AgentAction.SetTimer).seconds)

        val hinglishTimer = LocalIntentParser.parse("2 min 30 sec ka timer lagao")
        assertTrue(hinglishTimer.matched)
        assertEquals(150, (hinglishTimer.actions.single() as AgentAction.SetTimer).seconds)

        val hindiTimer = LocalIntentParser.parse("५ मिनट टाइमर")
        assertTrue(hindiTimer.matched)
        assertEquals(300, (hindiTimer.actions.single() as AgentAction.SetTimer).seconds)

        val alarm = LocalIntentParser.parse("shaam 7:30 baje alarm lagao")
        assertTrue(alarm.matched)
        val alarmAction = alarm.actions.single() as AgentAction.SetAlarm
        assertEquals(19, alarmAction.hour)
        assertEquals(30, alarmAction.minute)
    }

    @Test
    fun parsesFlashlightInEnglishAndHinglish() {
        val on = LocalIntentParser.parse("Torch jalao")
        assertEquals(AgentAction.ToggleFlashlight(true), on.actions.single())

        val off = LocalIntentParser.parse("torch band karo")
        assertEquals(AgentAction.ToggleFlashlight(false), off.actions.single())
    }

    @Test
    fun parsesSettingsAndNavigation() {
        val wifi = LocalIntentParser.parse("Open WiFi settings")
        assertEquals(AgentAction.OpenSettings(SettingsSection.WIFI), wifi.actions.single())

        val scroll = LocalIntentParser.parse("neeche scroll karo")
        assertEquals(AgentAction.Scroll(ScrollDirection.DOWN), scroll.actions.single())

        val back = LocalIntentParser.parse("piche jao")
        assertEquals(AgentAction.PressBack, back.actions.single())
    }

    @Test
    fun parsesHighlightTapAndDrafts() {
        val hl = LocalIntentParser.parse("Show me where Dark Mode is")
        assertTrue(hl.matched)
        assertTrue(hl.actions.single() is AgentAction.HighlightElement)
        assertEquals("Dark Mode", (hl.actions.single() as AgentAction.HighlightElement).targetText)

        val tap = LocalIntentParser.parse("Save par click karo")
        assertEquals("Save", (tap.actions.single() as AgentAction.TapNode).targetText)

        val sms = LocalIntentParser.parse("Draft SMS to Rohan saying I am on my way")
        val smsAction = sms.actions.single() as AgentAction.DraftSms
        assertEquals("Rohan", smsAction.recipient)
        assertEquals("I am on my way", smsAction.body)
    }

    @Test
    fun leavesComplexMultiStepCommandsForLlm() {
        val complex = LocalIntentParser.parse("Open YouTube and search for lo-fi study beats")
        assertFalse(complex.matched)
    }
}
