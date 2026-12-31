package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorTest {

    private val candidates = listOf(
        Action("tap", id = 3),
        Action("tap", id = 5),
        Action("scroll", dir = "down"),
        Action("done"),
    )

    @Test
    fun `the known model file gets its fitted numbers`() {
        val cal = Selector.calibration("andy-select-v2-2b-Q4_K_M.gguf")
        assertEquals(2, cal.version)
        assertEquals(0.9070068176689573, cal.temperature, 1e-12)
        assertEquals(0.44940582353426284, cal.threshold, 1e-12)
        assertTrue(cal.calibrated)
    }

    @Test
    fun `an unknown file is scored but said to be uncalibrated`() {
        val cal = Selector.calibration("my-own-model.gguf")
        assertEquals(2, cal.version)
        assertTrue(!cal.calibrated)
    }

    @Test
    fun `probabilities are a distribution`() {
        val probs = Selector.probabilities(doubleArrayOf(-1.0, -2.0, -3.0, -4.0), 0.9070068176689573)
        assertEquals(1.0, probs.sum(), 1e-9)
        assertTrue(probs[0] > probs[1] && probs[1] > probs[2])
    }

    @Test
    fun `a clear winner is acted on`() {
        val decision = Selector.decide(doubleArrayOf(-0.5, -8.0, -9.0, -10.0), candidates, Selector.DEFAULT)
        assertNotNull(decision.action)
        assertEquals(Action("tap", id = 3), decision.action)
        assertTrue(decision.confidence > 0.9)
    }

    @Test
    fun `a close call between three actions is handed to the user`() {
        // Three plausible actions: the top holds 0.36 of the mass, under the threshold of 0.4494.
        val decision = Selector.decide(doubleArrayOf(-2.9, -3.0, -3.0, -9.0), candidates, Selector.DEFAULT)
        assertNull(decision.action)
        assertEquals(Action("tap", id = 3), decision.best)
        assertTrue(decision.confidence < 0.44940582353426284)
        assertTrue(decision.confidence > 0.34)
    }

    @Test
    fun `two candidates can never fall under the threshold`() {
        // With two options the top always holds at least half the mass, so a
        // two-way decision always acts; the threshold only defers real choices.
        val two = listOf(Action("tap", id = 3), Action("tap", id = 5))
        val decision = Selector.decide(doubleArrayOf(-3.0, -3.0001), two, Selector.DEFAULT)
        assertNotNull(decision.action)
        assertTrue(decision.confidence >= 0.5)
    }

    @Test
    fun `a three way tie is handed to the user even though there is a top action`() {
        val decision = Selector.decide(doubleArrayOf(-1.0, -1.0, -1.0, -9.0), candidates, Selector.DEFAULT)
        assertNull(decision.action)
        assertEquals(Action("tap", id = 3), decision.best)
        assertTrue(decision.confidence < 0.34)
    }
}
