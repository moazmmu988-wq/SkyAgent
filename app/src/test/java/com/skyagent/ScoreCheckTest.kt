package com.skyagent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The silent path this guards: a failed decode used to come back as a zero-filled array
 * of the right length, which passed every size check and became a 1/N confidence. The
 * app then vetoed and said "Not sure (6%)" about a screen it had never read.
 */
class ScoreCheckTest {

    @Test
    fun `a refusal is not a set of scores`() {
        assertFalse(ScoreCheck.usable(null, 9))
    }

    @Test
    fun `scores for the wrong number of candidates are not usable`() {
        assertFalse(ScoreCheck.usable(doubleArrayOf(), 9))
        assertFalse(ScoreCheck.usable(doubleArrayOf(0.0, 0.0), 9))
    }

    @Test
    fun `one score per candidate is usable, even when they are all zero`() {
        assertTrue(ScoreCheck.usable(DoubleArray(9), 9))
    }
}
