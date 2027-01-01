package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The request the app actually sends. Written out in full, because the body is the thing
 * that gets reviewed and a body assembled by hand in a review is not the body that ships.
 */
class DecisionPromptTest {

    private val settings = listOf(
        Element(1, "LinearLayout", text = "Network & internet Mobile, Wi-Fi, hotspot", flags = setOf("click")),
        Element(2, "LinearLayout", text = "Connected devices Bluetooth, pairing", flags = setOf("click")),
        Element(3, "LinearLayout", text = "Apps Assistant, recent apps, default apps", flags = setOf("click")),
        Element(4, "LinearLayout", text = "Notifications Notification history, conversations", flags = setOf("click")),
        Element(5, "LinearLayout", text = "Battery 100%", flags = setOf("click")),
        Element(6, "LinearLayout", text = "Storage 46% used - 4.33 GB free", flags = setOf("click")),
        Element(7, "LinearLayout", text = "Sound & vibration Volume, haptics, Do Not Disturb", flags = setOf("click")),
        Element(8, "ImageView", text = "Profile picture, double tap to open Google Account", flags = setOf("click")),
    )

    private val candidates = Candidates.build(settings, "open battery settings")

    @Test
    fun `the catch-all is numbered last, so alphabetical sorting keeps it last`() {
        val keys = DecisionPrompt.criteria(settings, candidates).keys.toList()
        assertEquals("e00", keys.first())
        assertEquals("e%02d".format(keys.size - 1), keys.last())
        assertEquals(DecisionPrompt.CATCH_ALL, DecisionPrompt.criteria(settings, candidates).values.last())
    }

    @Test
    fun `the input names the goal and every element the screen shows`() {
        val input = DecisionPrompt.input("open battery settings", "Settings", "com.android.settings", settings)
        assertTrue(input.startsWith("Task: the user asked the phone assistant to open battery settings."))
        assertTrue(input.contains("5. Battery 100%"))
        assertTrue(input.endsWith("wait, done, handoff."))
        assertTrue(input.contains("the front app is Settings (com.android.settings)"))
    }

    @Test
    fun `an Arabic goal is carried through as it was written`() {
        val body = DecisionPrompt.body("افتح إعدادات البطارية", "Settings", "com.android.settings", settings, candidates)
        assertTrue(body.contains("افتح إعدادات البطارية"))
        assertTrue(body.contains("The goal may be written in Arabic or in English"))
    }

    @Test
    fun `the body is one choice question over the offered options`() {
        val body = DecisionPrompt.body("open battery settings", "Settings", "com.android.settings", settings, candidates)
        assertTrue(body.startsWith("{\"model\":\"gemini-decision-2\",\"input\":"))
        assertTrue(body.contains("\"questions\":{\"next_action\":{\"type\":\"choice\",\"instructions\":"))
        assertTrue(body.contains("\"e15\":\"" + DecisionPrompt.CATCH_ALL + "\""))
        assertTrue(body.endsWith("}}}}"))
    }
}
