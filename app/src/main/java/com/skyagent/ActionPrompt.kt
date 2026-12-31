package com.skyagent

/**
 * The prompt the selector was trained and calibrated on - a port of
 * render_prompt(version=2) from andy_select.py, kept character for character,
 * because the model's threshold was fitted against exactly this text.
 */
object ActionPrompt {
    const val END = "<|im_end|>"

    val SYSTEM = buildString {
        append("You control an Android phone for the user. Choose the single next action that best advances ")
        append("the user's goal on the current screen.\n")
        append("Reply with exactly one JSON object copied from the allowed actions, and nothing else.\n")
        append("Actions: tap an element, type into a text field (the text itself is filled in later), scroll the ")
        append("screen up/down/left/right, go back, go home, open an app, wait for loading, done when the goal is ")
        append("complete, or handoff to ask the user when you cannot proceed.\n")
        append("Example reply format: {\"op\":\"tap\",\"id\":0}")
    }

    private val FLAGS = listOf("click", "edit", "scroll", "check", "checked", "selected", "focused")

    fun clip(text: String, max: Int = 60): String {
        val flat = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return if (flat.length <= max) flat else flat.substring(0, max - 1) + "…"
    }

    /** Centre of the element as a percentage of the screen, clamped to 0-99. */
    fun where(element: Element, screenWidth: Int, screenHeight: Int): String? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        if (element.width <= 0 && element.height <= 0) return null
        val x = (50 * (element.left + element.right) / screenWidth).coerceIn(0, 99)
        val y = (50 * (element.top + element.bottom) / screenHeight).coerceIn(0, 99)
        return "@$x,$y"
    }

    fun elementLine(element: Element, where: String?): String {
        val parts = mutableListOf("[${element.id}]", element.cls.ifBlank { "View" })
        val label = element.label
        if (label.isNotEmpty()) parts.add(Json.quote(clip(label)))
        if (element.res.isNotEmpty()) parts.add("#${element.res}")
        if (where != null) parts.add(where)
        val flags = element.flags.filter { it in FLAGS }
        if (flags.isNotEmpty()) parts.add("(" + flags.joinToString(",") + ")")
        return "  ".repeat(element.depth.coerceIn(0, 6)) + parts.joinToString(" ")
    }

    fun render(
        goal: String,
        app: String,
        history: List<String>,
        elements: List<Element>,
        candidates: List<Action>,
        version: Int = 2,
        previous: List<Element>? = null,
        first: Boolean = false,
    ): String {
        val lines = mutableListOf(
            "Goal: $goal",
            "Current app: ${app.ifBlank { "unknown" }}",
            if (history.isEmpty()) "Previous actions: none" else "Previous actions:",
        )
        history.takeLast(6).forEachIndexed { i, step -> lines.add("${i + 1}. $step") }

        val shown = if (version == 1) {
            elements.take(ScreenDigest.MAX_ELEMENTS)
        } else {
            ScreenDigest.cap(elements, candidates.mapNotNull { it.id }.toSet())
        }

        if (version == 1) {
            lines.add("Screen elements:")
            lines.addAll(shown.map { elementLine(it, null) })
        } else {
            val width = elements.maxOfOrNull { it.right } ?: 0
            val height = elements.maxOfOrNull { it.bottom } ?: 0
            lines.add(ScreenDigest.changeLine(previous, elements, first))
            lines.add("Screen elements (@x,y = centre, % of screen width,height):")
            lines.addAll(shown.map { elementLine(it, where(it, width, height)) })
        }
        if (elements.size > shown.size) {
            lines.add("... ${elements.size - shown.size} more elements not shown")
        }

        lines.add("Allowed actions:")
        lines.addAll(candidates.map { it.text })

        val user = lines.joinToString("\n")
        return "<|im_start|>system\n$SYSTEM$END\n<|im_start|>user\n$user$END\n" +
            "<|im_start|>assistant\n<think>\n\n</think>\n\n"
    }
}
