package com.skyagent

/**
 * The request body for the Decisions API: one choice question over the options the app
 * allows on this screen, with the goal in the instructions because the model never sees
 * question keys.
 *
 * Keys are e00, e01, ... and the catch-all takes the last number on purpose: the API sorts
 * option keys alphabetically before scoring, so a name like "none_of_the_above" would sort
 * ahead of real options. A numbered key cannot.
 */
object DecisionPrompt {

    const val CATCH_ALL = "none of these moves the user toward the goal"

    /** What the model reads as the shared input: the goal, the app, and the screen as text. */
    fun input(goal: String, appLabel: String, appPackage: String, elements: List<Element>): String = buildString {
        append("Task: the user asked the phone assistant to ").append(goal.trim()).append(".\n")
        append("Screen: the front app is ")
        if (appLabel.isBlank()) append(appPackage.ifBlank { "unknown" })
        else append(appLabel).append(" (").append(appPackage.ifBlank { "unknown" }).append(")")
        append(". The elements on screen, top to bottom, each with the words it shows:\n")
        var n = 0
        for (e in elements) {
            val words = e.label.trim()
            if (words.isEmpty()) continue
            n += 1
            append(n).append(". ").append(words).append('\n')
        }
        if (n == 0) append("(nothing readable on this screen)\n")
        append("Also available as non-row actions on this screen: scroll up, scroll down, back, home, wait, done, handoff.")
    }

    fun instructions(goal: String): String =
        "The user's goal is: ${goal.trim()}. The goal may be written in Arabic or in English, and " +
            "the screen may be in either language: match on what the goal means, not on whether " +
            "its words appear on the screen. Which single option is the best next action to " +
            "advance that goal? Pick an element to tap or type into when one leads toward the " +
            "goal, a scroll when the goal is further down the screen, and the catch-all only " +
            "when no other option moves the user toward the goal."

    /** One criterion per option, keyed e00.. in the order the options are offered. */
    fun criteria(elements: List<Element>, candidates: List<Action>): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        var n = 0
        for (a in candidates) {
            val key = "e%02d".format(n)
            n += 1
            val words = when (a.op) {
                "tap", "type" -> {
                    val words = elements.firstOrNull { it.id == a.id }?.label?.trim().orEmpty()
                    if (words.isEmpty()) "${a.op} element" else words
                }
                "scroll" -> "scroll " + (a.dir ?: "down") + " - moves the list without opening anything."
                "back" -> "back - leaves the current screen."
                "home" -> "home - goes to the launcher home screen."
                "wait" -> "wait - do nothing and read the screen again shortly."
                "done" -> "done - the goal is already complete on this screen."
                "handoff" -> "handoff - give up and hand control back to the user."
                "open_app" -> "open the app " + (a.app ?: "")
                else -> a.op
            }
            out[key] = words
        }
        out["e%02d".format(n)] = CATCH_ALL
        return out
    }

    /** The whole body, ready to POST. */
    fun body(
        goal: String,
        appLabel: String,
        appPackage: String,
        elements: List<Element>,
        candidates: List<Action>,
    ): String {
        val criteria = criteria(elements, candidates)
        return buildString {
            append("{\"model\":\"gemini-decision-2\",\"input\":")
            append(Json.quote(input(goal, appLabel, appPackage, elements)))
            append(",\"questions\":{\"next_action\":{\"type\":\"choice\",\"instructions\":")
            append(Json.quote(instructions(goal)))
            append(",\"criteria\":{")
            append(criteria.entries.joinToString(",") { (k, v) -> Json.quote(k) + ":" + Json.quote(v) })
            append("}}}}")
        }
    }
}
