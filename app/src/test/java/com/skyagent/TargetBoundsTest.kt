package com.skyagent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A press is only allowed where there is something to press. */
class TargetBoundsTest {

    private fun ok(l: Int, t: Int, r: Int, b: Int) =
        AgentAccessibilityService.pressable(l, t, r, b, 1080, 2400)

    @Test
    fun `an empty rect is refused`() {
        assertFalse(ok(0, 0, 0, 0)) // the bug: middle of nothing is (0,0)
        assertFalse(ok(500, 900, 500, 900))
        assertFalse(ok(500, 900, 400, 800)) // inside out
    }

    @Test
    fun `a rect off the screen is refused`() {
        assertFalse(ok(-200, 100, -50, 160))
        assertFalse(ok(1200, 100, 1400, 160))
        assertFalse(ok(100, 2500, 300, 2600))
    }

    @Test
    fun `a real rect is allowed`() {
        assertTrue(ok(40, 200, 1040, 320))
        assertTrue(ok(0, 0, 100, 100)) // top-left corner element, still real
    }
}
