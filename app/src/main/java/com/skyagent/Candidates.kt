package com.skyagent

/** One allowed next action. [text] is the exact string the model scores. */
data class Action(
    val op: String,
    val id: Int? = null,
    val dir: String? = null,
    val app: String? = null,
    /** The element's own words, so a tap candidate names what it taps. */
    val name: String? = null,
) {
    /** Compact JSON with the key order the model was trained on: op, id, dir, app. */
    val text: String
        get() = buildString {
            append("{\"op\":").append(Json.quote(op))
            if (id != null) append(",\"id\":").append(id)
            if (name != null) append(",\"text\":").append(Json.quote(name))
            if (dir != null) append(",\"dir\":").append(Json.quote(dir))
            if (app != null) append(",\"app\":").append(Json.quote(app))
            append('}')
        }
}

/**
 * The closed set of actions for this screen. The model can only ever answer with
 * one of these strings, so a malformed reply is impossible by construction: what
 * it is choosing is which of these, not what to write.
 */
object Candidates {
    /** How many targets to offer at once. Every extra candidate costs a scored continuation. */
    const val MAX_TARGETS = 48

    private val ALWAYS = listOf(
        Action("back"),
        Action("home"),
        Action("wait"),
        Action("done"),
        Action("handoff"),
    )

    fun build(
        elements: List<Element>,
        goal: String,
        apps: List<String> = emptyList(),
        maxTargets: Int = MAX_TARGETS,
    ): List<Action> {
        val targets = mutableListOf<Action>()
        for (e in elements) {
            if (e.clickable) targets.add(Action("tap", id = e.id, name = ActionPrompt.clip(e.label)))
            if (e.editable) targets.add(Action("type", id = e.id, name = ActionPrompt.clip(e.label)))
        }
        targets.add(Action("scroll", dir = "up"))
        targets.add(Action("scroll", dir = "down"))
        for (app in apps) {
            if (targets.size >= maxTargets) break
            targets.add(Action("open_app", app = app))
        }
        if (targets.size > maxTargets) targets.subList(maxTargets, targets.size).clear()
        return targets + ALWAYS
    }

    /** Apps whose own name appears in the goal, so "open the clock" offers the clock and not all 60 apps. */
    fun appsFor(goal: String, installed: List<String>, limit: Int = 4): List<String> =
        installed.distinct()
            .filter { it.length >= 3 && goal.contains(it, ignoreCase = true) }
            .take(limit)
}

/** The text a `type` action should put in a field, when the goal itself carries it. */
object GoalText {
    private val QUOTED = Regex("[\"“«]([^\"”»]{1,120})[\"”»]")
    private val AFTER = Regex(
        "(?:search for|look up|search|type|write|enter|ابحث عن|اكتب|أكتب|ادخل|أدخل)\\s+(.{1,80})",
        RegexOption.IGNORE_CASE,
    )

    fun forField(goal: String, fieldLabel: String): String? {
        QUOTED.find(goal)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val after = AFTER.find(goal)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // "search for the weather in cairo" - keep it, but drop a trailing field name if it repeats one.
        val cleaned = after.split(" into ", " in the ", " في ").first().trim()
        return cleaned.takeIf { it.isNotEmpty() && !it.equals(fieldLabel, ignoreCase = true) }
    }
}
