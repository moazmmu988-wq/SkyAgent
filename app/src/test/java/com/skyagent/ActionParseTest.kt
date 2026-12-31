package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The model's reply is the one place where a bad sentence becomes a wrong tap,
 * so this is what the controller must make of it before it touches the screen.
 */
class ActionParseTest {
    private val verbs = setOf("click", "type", "scroll", "back", "home", "done")

    @Test
    fun cleanReplyIsTheAction() {
        val action = parseAction("""{"action":"click","id":3}""")
        assertNotNull(action)
        assertEquals("click", action!!.optString("action"))
        assertEquals(3, action.optInt("id", -1))
    }

    @Test
    fun replyWrappedInChatterStillParses() {
        val raw = "Sure! The next step is:\n```json\n{\"action\":\"type\",\"id\":7,\"text\":\"hello\"}\n```\nDone."
        val action = parseAction(raw)
        assertNotNull(action)
        assertEquals("type", action!!.optString("action"))
        assertEquals(7, action.optInt("id", -1))
        assertEquals("hello", action.optString("text"))
    }

    @Test
    fun nestedBracesInTextDoNotBreakTheAction() {
        val raw = """{"action":"type","id":2,"text":"use {curly} braces"}"""
        val action = parseAction(raw)
        assertNotNull(action)
        assertEquals("type", action!!.optString("action"))
        assertEquals(2, action.optInt("id", -1))
    }

    @Test
    fun unknownVerbParsesAndIsNotOneTheControllerRuns() {
        val action = parseAction("""{"action":"fly","id":1}""")
        assertNotNull(action)
        assertEquals("fly", action!!.optString("action"))
        // AgentController's when has no branch for it, so it performs nothing.
        assertTrue(action.optString("action") !in verbs)
    }

    @Test
    fun proseWithNoActionIsUnreadable() {
        assertNull(parseAction("I cannot do that."))
        assertNull(parseAction("""{"id":4,"text":"no verb"}"""))
        assertNull(parseAction(""))
    }
}
