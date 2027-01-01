package com.skyagent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One prompt, one answer, timed. This is the smallest honest proof that the
 * engine works on this phone: it loads nothing new, reads no screen, and shows
 * which action the model picked and how sure it was. If a goal misbehaves later,
 * this tells you whether the model is answering at all.
 */
object ModelSelfTest {
    val result = MutableStateFlow("")
    val running = MutableStateFlow(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val elements = listOf(
        Element(1, "FrameLayout", res = "content", depth = 0, left = 0, top = 0, right = 1080, bottom = 2400),
        Element(2, "TextView", text = "Clock", flags = setOf("click"), depth = 1, left = 40, top = 700, right = 500, bottom = 780),
        Element(3, "TextView", text = "Camera", flags = setOf("click"), depth = 1, left = 40, top = 800, right = 500, bottom = 880),
        Element(4, "EditText", hint = "Search", flags = setOf("edit"), depth = 1, left = 0, top = 200, right = 1080, bottom = 320),
    )

    fun run() {
        if (running.value) return
        if (!LlmEngine.ready) {
            result.value = "Load a model first"
            return
        }
        running.value = true
        result.value = "Asking the model…"
        scope.launch {
            try {
                val candidates = Candidates.build(elements, "Open the clock")
                val prompt = ActionPrompt.render(
                    goal = "Open the clock",
                    app = "com.android.launcher3",
                    history = emptyList(),
                    elements = elements,
                    candidates = candidates,
                    version = Selector.calibration(LlmEngine.modelName).version,
                    previous = null,
                    first = true,
                )
                val started = System.currentTimeMillis()
                val scores = LlmEngine.score(prompt, candidates.map { it.text })
                    ?: error("the engine could not read this screen")
                val took = (System.currentTimeMillis() - started) / 1000.0
                val decision = Selector.decide(scores, candidates, Selector.calibration(LlmEngine.modelName))
                val percent = (decision.confidence * 100).roundToInt()
                val verdict = if (decision.action == null) "asked instead of guessing" else "would act"
                result.value = "Answered in ${"%.1f".format(took)} s: ${decision.best.text} " +
                    "at $percent% — $verdict"
            } catch (e: Throwable) {
                result.value = "Failed: ${e.message}"
            } finally {
                running.value = false
            }
        }
    }
}
