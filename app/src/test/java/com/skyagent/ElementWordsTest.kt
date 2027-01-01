package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The shape that broke it: a Settings row whose label lives in a child TextView.
 * A test built on a plain-text button passes either way, which is why this one is
 * built on the row.
 */
class ElementWordsTest {

    @Test
    fun `a row whose words live in a child is named by the child`() {
        assertEquals("Display", ElementWords.label(listOf(""), listOf("Display"), "dashboard_display"))
    }

    @Test
    fun `a row keeps its own words when it has them`() {
        assertEquals("Continue", ElementWords.label(listOf("Continue"), listOf("ignored"), "btn"))
    }

    @Test
    fun `a row with no words at all falls back to the resource id`() {
        assertEquals("dashboard_display", ElementWords.label(emptyList(), listOf("", "  "), "dashboard_display"))
    }

    @Test
    fun `a row that says the same thing twice says it once`() {
        assertEquals("Gmail", ElementWords.label(emptyList(), listOf("Gmail", "Gmail"), "icon"))
    }

    @Test
    fun `the words inside a row are joined, not dropped`() {
        assertEquals("Display Dark theme", ElementWords.label(listOf(""), listOf("Display", "Dark theme"), "x"))
    }
}
