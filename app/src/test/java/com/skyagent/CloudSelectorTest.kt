package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSelectorTest {

    private val candidates = listOf(
        Action("tap", id = 5, name = "Battery"),
        Action("scroll", dir = "down"),
        Action("back"),
        Action("handoff"),
    )
    private val keys = CloudSelector.keys(candidates)

    private fun picked(key: String, confidence: Double) =
        DecisionsClient.Outcome.Picked(key, confidence, mapOf(key to confidence))

    @Test
    fun `an option maps back to the action that was offered`() {
        val out = CloudSelector.decide(picked("e00", 0.99), keys)
        assertTrue(out is CloudSelector.Result.Act)
        assertEquals(Action("tap", id = 5, name = "Battery"), (out as CloudSelector.Result.Act).action)
    }

    @Test
    fun `a confident winner above the gate is acted on`() {
        assertEquals(0.99, (CloudSelector.decide(picked("e00", 0.99), keys) as CloudSelector.Result.Act).confidence, 0.0)
    }

    @Test
    fun `a winner under the gate becomes a question, not an action`() {
        val out = CloudSelector.decide(picked("e00", 0.51), keys)
        assertTrue(out is CloudSelector.Result.Ask)
        assertEquals("e00 action", "tap", ((out as CloudSelector.Result.Ask).best?.op ?: ""))
    }

    @Test
    fun `the catch-all is the last key and maps to handoff`() {
        assertEquals("e04", keys.keys.last())
        assertEquals("handoff", keys["e04"]!!.op)
    }

    @Test
    fun `the catch-all can win, and then it is a hand-back however sure the service is`() {
        // Real call, goal "اشحن الموبايل": the catch-all won at 0.5597 with Battery behind it.
        val out = CloudSelector.decide(picked("e04", 0.5597), keys)
        assertTrue(out is CloudSelector.Result.Act)
        assertEquals("handoff", (out as CloudSelector.Result.Act).action.op)
    }

    @Test
    fun `a confident catch-all is still a hand-back, never an action on a row`() {
        val out = CloudSelector.decide(picked("e04", 0.98), keys)
        assertEquals("handoff", (out as CloudSelector.Result.Act).action.op)
    }

    @Test
    fun `a refusal is unavailable rather than a decision`() {
        val out = CloudSelector.decide(DecisionsClient.Outcome.Failed("no network", retryable = true), keys)
        assertTrue(out is CloudSelector.Result.Unavailable)
        assertTrue((out as CloudSelector.Result.Unavailable).retryable)
    }
}
