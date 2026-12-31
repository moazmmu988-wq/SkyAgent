package com.skyagent

import android.accessibilityservice.AccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The loop: read the screen, offer the actions that make sense on it, let the
 * model pick one with a confidence, check the phone actually changed, repeat.
 *
 * Nothing here writes free-form text from the model and nothing is reported as
 * done unless the step that was supposed to finish it changed the screen.
 */
object AgentController {
    private const val MAX_STEPS = 15
    private const val VERIFY_TIMEOUT_MS = 3_000L
    private const val VERIFY_POLL_MS = 250L

    /** Which engine answers. The app uses the loaded model; tests swap in a scripted one. */
    var engine: Engine = LlmEngine

    private val sensitive = listOf(
        "send", "pay", "delete", "remove", "buy", "purchase", "transfer", "confirm",
        "إرسال", "ارسال", "أرسل", "ارسل", "دفع", "ادفع", "حذف", "احذف", "شراء", "تحويل", "تأكيد"
    )

    val log = MutableStateFlow("Ready")
    val pending = MutableStateFlow<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null

    fun start(goal: String) {
        if (goal.isBlank()) return
        stop()
        // Probe only: drives the cursor with the model out of the loop, so the drawing can be
        // proved on its own. "debugtap X Y" moves the pointer there and presses it.
        Regex("^debugtap\\s+(-?\\d+)\\s+(-?\\d+)$").find(goal.trim())?.let { m ->
            val x = m.groupValues[1].toFloat()
            val y = m.groupValues[2].toFloat()
            job = scope.launch {
                try {
                    say("Debug tap at $x,$y")
                    val service = AgentAccessibilityService.instance ?: error("Accessibility service is off")
                    service.cursorTo(x, y)
                } catch (e: Exception) {
                    say("Error: ${e.message}")
                }
            }
            return
        }
        // Probe only: the executor with the model out of the loop. Each command names an
        // element, not a coordinate, so what is being tested is capture, locate and the
        // press guard - not the scorer.
        Regex("^(?:debugtap\\s+)?(aim|gone|empty)[:\\s]\\s*(.+)$").find(goal.trim())?.let { m ->
            val mode = m.groupValues[1]
            val needle = m.groupValues[2].trim()
            job = scope.launch {
                try {
                    val service = AgentAccessibilityService.instance ?: error("Accessibility service is off")
                    var id = service.findId(needle)
                    var tries = 0
                    // A row can be below the fold; the probe scrolls for it rather than guess where.
                    while (id == null && tries < 4) {
                        service.scroll(down = true)
                        delay(900)
                        id = service.findId(needle)
                        tries += 1
                        probe("$mode: scrolled ${tries}x looking for \"$needle\"")
                    }
                    if (id == null) {
                        probe("$mode: nothing on screen says \"$needle\"; I see: " + service.screenLines())
                        return@launch
                    }
                    val t = service.capture(id)
                    if (t == null) {
                        probe("$mode: could not capture \"$needle\"")
                        return@launch
                    }
                    probe("$mode: captured \"${t.label}\" res=${t.res} bounds=${t.left},${t.top},${t.right},${t.bottom}")
                    service.centre(t)?.let { service.pointAt(it) }
                    when (mode) {
                        "aim" -> probe("aim: " + service.pressTarget(t))
                        "gone" -> {
                            // Walk away from the screen the target was captured on, then press.
                            service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                            delay(1200)
                            probe("gone: " + service.pressTarget(t))
                        }
                        "empty" -> {
                            val nothing = t.copy(left = 0, top = 0, right = 0, bottom = 0)
                            probe("empty: " + service.pressTarget(nothing))
                        }
                    }
                } catch (e: Exception) {
                    probe("failed: ${e.message}")
                }
            }
            return
        }
        job = scope.launch {
            try {
                loop(goal.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Error: ${e.message}", speak = true)
            } finally {
                AgentAccessibilityService.instance?.hideCursor()
            }
        }
    }

    /** Kill switch: cancels the loop, so nothing else is executed. */
    fun stop() {
        Voice.stopSpeaking()
        Voice.stopListening()
        if (job?.isActive == true) say("Stopped")
        job?.cancel()
        answer?.cancel()
        AgentAccessibilityService.instance?.hideCursor()
        pending.value = null
    }

    fun reply(allow: Boolean) {
        answer?.complete(allow)
    }

    /** Probe only: says it in the panel and in logcat, because a hidden panel cannot be photographed. */
    private fun probe(line: String) {
        say(line)
        android.util.Log.i("SkyAgentProbe", line)
    }

    private fun say(line: String, speak: Boolean = false) {
        log.value = (log.value.lines() + line).takeLast(4).joinToString("\n")
        if (speak) Voice.speak(line)
    }

    private suspend fun loop(goal: String) {
        val calibration = Selector.calibration(engine.modelName)
        val history = ArrayDeque<String>()
        var previous: List<Element>? = null
        var lastLanded = true
        say("Goal: $goal", speak = true)
        delay(600) // let the keyboard close

        for (step in 1..MAX_STEPS) {
            val service = AgentAccessibilityService.instance ?: error("Accessibility service is off")
            val elements = service.elements()
            if (elements.isEmpty()) {
                say("Step $step: nothing readable on screen")
                delay(900)
                continue
            }

            val candidates = Candidates.build(
                elements,
                goal,
                Candidates.appsFor(goal, service.launchableApps()),
            )
            val shown = elements
            val prompt = ActionPrompt.render(
                goal = goal,
                app = service.currentApp(),
                history = history.toList(),
                elements = shown,
                candidates = candidates,
                version = calibration.version,
                previous = previous,
                first = step == 1,
            )

            say("Step $step: thinking…")
            val raw = withContext(Dispatchers.Default) {
                engine.score(prompt, candidates.map { it.text })
            }
            val scores = raw?.takeIf { ScoreCheck.usable(it, candidates.size) }
            if (scores == null) {
                // The engine refused the prompt. Saying "not sure" here would be a lie: it never
                // read the screen, and a 1/N confidence is not a decision.
                say("I couldn't read this screen. Stopping", speak = true)
                android.util.Log.i("SkyAgentPick", "step=$step engine=refused prompt_chars=${prompt.length}")
                return
            }
            val decision = Selector.decide(scores, candidates, calibration)
            android.util.Log.i(
                "SkyAgentPick",
                "step=$step candidates=" +
                    candidates.mapIndexed { i, a ->
                        val label = shown.firstOrNull { it.id == a.id }?.label?.take(40) ?: "-"
                        "$i:${a.text}=\"$label\""
                    }.joinToString(" | ") +
                    " scores=" + scores.joinToString(",") { String.format("%.3f", it) } +
                    (if (decision.action != null) " chosen=" + decision.action.text
                     else " top=" + decision.best.text + " (vetoed)") +
                    " chosenScore=" + String.format("%.3f", scores[candidates.indexOf(decision.best)]) +
                    " confidence=" + String.format("%.3f", decision.confidence),
            )
            // Probe only: the exact prompt the model was given, in chunks a logcat line can hold.
            prompt.chunked(800).forEachIndexed { i, part ->
                android.util.Log.i("SkyAgentPrompt", "p$i|$part")
            }
            val action = decision.action ?: run {
                val percent = (decision.confidence * 100).roundToInt()
                val pick = decision.best
                if (!confirm("Not sure ($percent%): ${describe(pick, service)}?")) {
                    say("Handed back to you", speak = true)
                    return
                }
                pick
            }

            when (action.op) {
                "done" -> {
                    say(if (lastLanded) "Done" else "Stopped: the last step didn't take effect", speak = true)
                    return
                }
                "handoff" -> {
                    say("Handed back to you", speak = true)
                    return
                }
                "wait" -> {
                    say("Step $step: waiting")
                    delay(1_500)
                    previous = elements
                    continue
                }
            }

            // The decision names an element by its number in the last read, and the screen
            // can move between the decision and the press. Capture the element itself now,
            // re-find it by identity just before pressing, and refuse if it is not there.
            var target: AgentAccessibilityService.Target? = null
            if (action.op == "tap" || action.op == "type") {
                val id = action.id ?: -1
                val captured = service.capture(id)
                if (captured == null) {
                    say("Step $step: that element is gone before I could press it", speak = true)
                    previous = elements
                    continue
                }
                target = captured
                val spot = service.centre(captured)
                if (spot == null) {
                    say("Step $step: that element has no size to press", speak = true)
                    previous = elements
                    continue
                }
                service.pointAt(spot) // show the target before asking or pressing
                val label = service.labelOf(captured)
                if (label != null && sensitive.any { label.contains(it, ignoreCase = true) } &&
                    !confirm("${action.op} \"${label.take(60)}\"")
                ) {
                    say("Denied. Agent stopped", speak = true)
                    return
                }
                service.tapEffect()
            }

            val aimed = target
            val ok = when (action.op) {
                "tap" -> aimed != null && service.clickTarget(aimed)
                "type" -> {
                    val text = GoalText.forField(goal, aimed?.let { service.labelOf(it) }.orEmpty())
                    if (text == null) {
                        say("I need the text to type. Stopping", speak = true)
                        return
                    }
                    aimed != null && service.typeTarget(aimed, text)
                }
                "scroll" -> service.scroll(action.dir != "up")
                "back" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                "home" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                "open_app" -> service.openApp(action.app.orEmpty())
                else -> false
            }

            val after = if (ok) waitForChange(service, elements) else null
            lastLanded = after != null
            val percent = (decision.confidence * 100).roundToInt()
            history.add("${action.text} $percent% " + (if (after != null) "changed the screen" else "changed nothing"))
            while (history.size > 6) history.removeFirst()
            say(
                "Step $step: ${describe(action, service)} $percent% " +
                    if (after != null) "✓" else "✗ no change"
            )
            previous = after ?: elements
            delay(300)
        }
        say("Stopped after $MAX_STEPS steps", speak = true)
    }

    /** Waits for the screen to stop looking like the one we acted on. */
    private suspend fun waitForChange(
        service: AgentAccessibilityService,
        before: List<Element>,
    ): List<Element>? {
        val deadline = System.currentTimeMillis() + VERIFY_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            delay(VERIFY_POLL_MS)
            val now = service.elements()
            if (StepVerifier.landed(before, now)) return now
        }
        return null
    }

    private fun describe(action: Action, service: AgentAccessibilityService): String = when (action.op) {
        "tap", "type" -> {
            val label = service.label(action.id ?: -1).orEmpty().trim()
            if (label.isEmpty()) "${action.op} #${action.id}" else "${action.op} \"${label.take(40)}\""
        }
        "open_app" -> "open ${action.app}"
        "scroll" -> "scroll ${action.dir}"
        else -> action.op
    }

    private suspend fun confirm(what: String): Boolean {
        val reply = CompletableDeferred<Boolean>()
        answer = reply
        pending.value = what
        Voice.speak("تأكيد: $what")
        return try {
            reply.await()
        } finally {
            pending.value = null
        }
    }
}
