package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenDigestTest {

    private fun screen(vararg labels: String) =
        labels.mapIndexed { i, label -> Element(i + 1, "TextView", text = label) }

    @Test
    fun `every target survives the cap, then screen order fills it`() {
        val elements = (1..100).map { Element(it, "Button", text = "b$it", flags = setOf("click")) }
        val shown = ScreenDigest.cap(elements, targets = setOf(90, 95), max = 10)
        assertEquals(10, shown.size)
        assertTrue(shown.any { it.id == 90 })
        assertTrue(shown.any { it.id == 95 })
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 90, 95), shown.map { it.id })
    }

    @Test
    fun `a small screen is shown whole`() {
        val elements = screen("a", "b")
        assertEquals(elements, ScreenDigest.cap(elements, emptySet(), max = 80))
    }

    @Test
    fun `an unchanged screen measures zero`() {
        val a = screen("one", "two")
        assertEquals(0.0, ScreenDigest.distance(a, a), 1e-9)
        assertFalse(StepVerifier.landed(a, screen("one", "two")))
    }

    @Test
    fun `a different screen is a change`() {
        val before = screen("one", "two")
        val after = screen("three", "four")
        assertEquals(1.0, ScreenDigest.distance(before, after), 1e-9)
        assertTrue(StepVerifier.landed(before, after))
    }

    @Test
    fun `flipping a checkbox counts as the step landing even though the labels match`() {
        val before = listOf(Element(1, "CheckBox", text = "Wi-Fi", flags = setOf("check")))
        val after = listOf(Element(1, "CheckBox", text = "Wi-Fi", flags = setOf("check", "checked")))
        assertEquals(0.0, ScreenDigest.distance(before, after), 1e-9) // the prompt still sees "unchanged"
        assertTrue(StepVerifier.landed(before, after))                 // the verifier sees the flip
    }

    @Test
    fun `the screen line says how much moved`() {
        assertEquals(
            "Screen: first screen of the task · 2 elements",
            ScreenDigest.changeLine(null, screen("a", "b"), first = true),
        )
        assertEquals(
            "Screen: unchanged since the last action · 2 elements",
            ScreenDigest.changeLine(screen("a", "b"), screen("a", "b"), first = false),
        )
        assertTrue(
            ScreenDigest.changeLine(screen("a", "b"), screen("c", "d"), first = false)
                .startsWith("Screen: changed since the last action"),
        )
    }

    @Test
    fun `a spinner is noticed`() {
        assertTrue(ScreenDigest.loading(listOf(Element(1, "ProgressBar"))))
        assertTrue(ScreenDigest.loading(listOf(Element(1, "TextView", text = "Please wait"))))
        assertFalse(ScreenDigest.loading(screen("Ready")))
    }
}
