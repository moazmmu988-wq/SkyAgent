package com.skyagent

/**
 * One thing on the screen, in the shape the action selector's prompt expects:
 * a number to target, a class, a label, an optional resource id, flags and where
 * it sits. Nothing here is Android-specific, so the digest can be tested off the
 * phone.
 */
data class Element(
    val id: Int,
    val cls: String,
    val text: String = "",
    val desc: String = "",
    val hint: String = "",
    val res: String = "",
    val flags: Set<String> = emptySet(),
    val depth: Int = 0,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    val label: String get() = text.ifBlank { desc }.ifBlank { hint }

    val clickable: Boolean get() = "click" in flags
    val editable: Boolean get() = "edit" in flags

    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * The screen as the prompt sees it: a bounded list that never drops a target an
 * allowed action points at, plus what changed since the last step.
 */
object ScreenDigest {
    /** How many elements the prompt may show at once. */
    const val MAX_ELEMENTS = 80

    /** Keeps every element an action targets, then fills in screen order. */
    fun cap(elements: List<Element>, targets: Set<Int>, max: Int = MAX_ELEMENTS): List<Element> {
        if (elements.size <= max) return elements
        val keep = LinkedHashSet<Int>()
        for (e in elements) if (e.id in targets) keep.add(e.id)
        for (e in elements) {
            if (keep.size >= max) break
            keep.add(e.id)
        }
        return elements.filter { it.id in keep }
    }

    /** What the prompt's "Screen:" line is computed from: class, label and resource id. */
    fun shape(elements: List<Element>): Map<Triple<String, String, String>, Int> =
        elements.groupingBy { Triple(it.cls, it.label.take(40), it.res) }.eachCount()

    /** What "did the step land" is computed from: the shape plus the flags that a tap can flip. */
    fun state(elements: List<Element>): Map<Triple<String, String, String>, Int> =
        elements.groupingBy { Triple(it.cls, it.label.take(40) + it.flags.sorted().joinToString(","), it.res) }
            .eachCount()

    /** 1 - overlap, the same distance andy_select.py's screen line uses. */
    fun distance(before: List<Element>, after: List<Element>): Double {
        val a = shape(before)
        val b = shape(after)
        var shared = 0
        for ((key, count) in a) shared += minOf(count, b[key] ?: 0)
        var union = 0
        for (key in a.keys + b.keys) union += maxOf(a[key] ?: 0, b[key] ?: 0)
        if (union == 0) return 0.0
        return 1.0 - shared.toDouble() / union.toDouble()
    }

    /** The prompt's screen line. */
    fun changeLine(previous: List<Element>?, current: List<Element>, first: Boolean): String {
        val change = when {
            first -> "first screen of the task"
            previous == null -> "change since the last action unknown"
            else -> {
                val d = distance(previous, current)
                (if (d == 0.0) "unchanged" else if (d < 0.3) "slightly changed" else "changed") +
                    " since the last action"
            }
        }
        return "Screen: $change · ${current.size} elements" +
            (if (loading(current)) " · loading indicator visible" else "")
    }

    fun loading(elements: List<Element>): Boolean = elements.any { e ->
        val label = e.label.lowercase()
        val res = e.res.lowercase()
        e.cls == "ProgressBar" || "progress" in res || "loading" in res ||
            "loading" in label || "please wait" in label
    }
}
