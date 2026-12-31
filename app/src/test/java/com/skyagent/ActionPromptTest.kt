package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The prompt has to be the exact text the selector was calibrated on: the
 * threshold means nothing if the wording drifts. The expected string below was
 * produced by andy_select.py's render_prompt(version=2) from the same fixture,
 * so this test fails the moment our port stops matching it.
 */
class ActionPromptTest {

    private val elements = listOf(
        Element(1, "FrameLayout", res = "content", depth = 0, left = 0, top = 0, right = 1080, bottom = 2400),
        Element(2, "TextView", text = "Clock", depth = 1, left = 42, top = 1780, right = 894, bottom = 1864),
        Element(3, "Button", desc = "See all", flags = setOf("click"), depth = 1, left = 894, top = 1775, right = 1038, bottom = 1864),
        Element(4, "EditText", hint = "Search", flags = setOf("edit", "focused"), depth = 2, left = 0, top = 100, right = 1080, bottom = 220),
        Element(5, "ImageView", desc = "Tab \"Home\" 1 of 3", flags = setOf("click", "selected"), depth = 1, left = 0, top = 2190, right = 360, bottom = 2337),
        Element(6, "TextView", text = "بحث سريع", depth = 2, left = 40, top = 400, right = 600, bottom = 460),
    )

    private val candidates = listOf(
        Action("tap", id = 3),
        Action("tap", id = 5),
        Action("type", id = 4),
        Action("scroll", dir = "up"),
        Action("scroll", dir = "down"),
        Action("open_app", app = "Clock"),
        Action("back"),
        Action("home"),
        Action("wait"),
        Action("done"),
        Action("handoff"),
    )

    @Test
    fun `renders the calibrated prompt exactly`() {
        val prompt = ActionPrompt.render(
            goal = "Open the Clock app and start a 10 minute timer",
            app = "com.android.launcher3",
            history = listOf("opened app Clock", "tap 3 0.72 changed the screen"),
            elements = elements,
            candidates = candidates,
            version = 2,
            previous = elements.take(4),
            first = false,
        )
        assertEquals(EXPECTED, prompt)
    }

    @Test
    fun `first screen says so`() {
        val prompt = ActionPrompt.render("g", "app", emptyList(), elements, candidates, 2, null, true)
        assertEquals(true, prompt.contains("Screen: first screen of the task"))
        assertEquals(true, prompt.contains("Previous actions: none"))
    }

    @Test
    fun `a label with quotes and Arabic survives quoting`() {
        val line = ActionPrompt.elementLine(elements[4], "@16,94")
        assertEquals(true, line.contains("\"Tab \\\"Home\\\" 1 of 3\""))
        assertEquals(true, ActionPrompt.elementLine(elements[5], null).contains("بحث سريع"))
    }

    @Test
    fun `long labels are clipped to sixty characters`() {
        val long = Element(9, "TextView", text = "x".repeat(200))
        val line = ActionPrompt.elementLine(long, null)
        val label = line.substringAfter('"').substringBefore('"')
        assertEquals(60, label.length)
        assertEquals(true, label.endsWith("…"))
    }

    private companion object {
        val EXPECTED = """<|im_start|>system
You control an Android phone for the user. Choose the single next action that best advances the user's goal on the current screen.
Reply with exactly one JSON object copied from the allowed actions, and nothing else.
Actions: tap an element, type into a text field (the text itself is filled in later), scroll the screen up/down/left/right, go back, go home, open an app, wait for loading, done when the goal is complete, or handoff to ask the user when you cannot proceed.
Example reply format: {"op":"tap","id":0}<|im_end|>
<|im_start|>user
Goal: Open the Clock app and start a 10 minute timer
Current app: com.android.launcher3
Previous actions:
1. opened app Clock
2. tap 3 0.72 changed the screen
Screen: changed since the last action · 6 elements
Screen elements (@x,y = centre, % of screen width,height):
[1] FrameLayout #content @50,50
  [2] TextView "Clock" @43,75
  [3] Button "See all" @89,75 (click)
    [4] EditText "Search" @50,6 (edit,focused)
  [5] ImageView "Tab \"Home\" 1 of 3" @16,94 (click,selected)
    [6] TextView "بحث سريع" @29,17
Allowed actions:
{"op":"tap","id":3}
{"op":"tap","id":5}
{"op":"type","id":4}
{"op":"scroll","dir":"up"}
{"op":"scroll","dir":"down"}
{"op":"open_app","app":"Clock"}
{"op":"back"}
{"op":"home"}
{"op":"wait"}
{"op":"done"}
{"op":"handoff"}<|im_end|>
<|im_start|>assistant
<think>

</think>""" + "\n\n"
    }
}
