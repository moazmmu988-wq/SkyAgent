package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatesTest {

    private val elements = listOf(
        Element(1, "FrameLayout", res = "content"),
        Element(2, "TextView", text = "Clock"),
        Element(3, "Button", desc = "See all", flags = setOf("click")),
        Element(4, "EditText", hint = "Search", flags = setOf("edit")),
        Element(5, "ScrollView", flags = setOf("scroll")),
    )

    /** A candidate is its op and its target; its wording is checked on its own. */
    private fun has(actions: List<Action>, op: String, id: Int) =
        actions.any { it.op == op && it.id == id }

    @Test
    fun `offers tap for clickable and type for editable`() {
        val actions = Candidates.build(elements, "open the clock")
        assertTrue(has(actions, "tap", 3))
        assertTrue(has(actions, "type", 4))
        assertFalse(has(actions, "tap", 2)) // a label is not a target
        assertEquals("See all", actions.first { it.op == "tap" && it.id == 3 }.name)
    }

    @Test
    fun `always offers the ways out`() {
        val actions = Candidates.build(elements, "anything")
        for (op in listOf("back", "home", "wait", "done", "handoff")) {
            assertTrue("missing $op", actions.contains(Action(op)))
        }
        assertTrue(actions.contains(Action("scroll", dir = "down")))
        assertTrue(actions.contains(Action("scroll", dir = "up")))
    }

    @Test
    fun `an app named in the goal becomes an action`() {
        val apps = listOf("Clock", "Camera", "Phone", "Settings")
        assertEquals(listOf("Clock"), Candidates.appsFor("افتح الساعة في Clock", apps))
        assertEquals(emptyList<String>(), Candidates.appsFor("open it", apps))
        val actions = Candidates.build(elements, "open Clock", Candidates.appsFor("open Clock", apps))
        assertTrue(actions.contains(Action("open_app", app = "Clock")))
    }

    @Test
    fun `targets are capped but the fixed verbs survive`() {
        val many = (1..200).map { Element(it, "Button", text = "b$it", flags = setOf("click")) }
        val actions = Candidates.build(many, "go", maxTargets = 10)
        assertEquals(10 + 5, actions.size)
        assertTrue(actions.contains(Action("done")))
    }

    @Test
    fun `action text is the exact compact json the model scores`() {
        assertEquals("{\"op\":\"tap\",\"id\":3}", Action("tap", id = 3).text)
        assertEquals("{\"op\":\"scroll\",\"dir\":\"down\"}", Action("scroll", dir = "down").text)
        assertEquals("{\"op\":\"open_app\",\"app\":\"Clock\"}", Action("open_app", app = "Clock").text)
        assertEquals("{\"op\":\"done\"}", Action("done").text)
    }

    @Test
    fun `typing text comes from the goal when the goal carries it`() {
        assertEquals("chocolate cake", GoalText.forField("search for \"chocolate cake\" in YouTube", "Search"))
        assertEquals("weather in cairo", GoalText.forField("search for weather in cairo", "Search"))
        assertEquals(null, GoalText.forField("open the clock", "Search"))
    }
}
