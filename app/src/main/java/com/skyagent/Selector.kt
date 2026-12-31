package com.skyagent

import kotlin.math.exp

/**
 * Turning the model's scores into one action, or into a question.
 *
 * Every candidate is scored by log-likelihood; a temperature turns those into
 * probabilities; the top one is taken only if it clears the threshold the model
 * was calibrated at. Below it the step is not guessed - it goes to the user.
 */
object Selector {

    data class Calibration(
        val version: Int,
        val temperature: Double,
        val threshold: Double,
        /** False when the file is not one the threshold was fitted for. */
        val calibrated: Boolean,
    )

    data class Decision(
        val best: Action,
        val confidence: Double,
        val probabilities: DoubleArray,
        /** Null when the top action is below the threshold: ask instead of acting. */
        val action: Action?,
    )

    private val KNOWN = mapOf(
        "andy-select-v2-2b-q4_k_m.gguf" to Calibration(2, 0.9070068176689573, 0.44940582353426284, true),
        "andy-select-2b-q4_k_m.gguf" to Calibration(1, 0.9070068176689573, 0.41951515063042094, true),
        "andy-select-2b-bf16.gguf" to Calibration(1, 0.8801721937675523, 0.43299906971336455, true),
    )

    /** Prompt 2 is the default; an unknown file is scored on it with the v2 numbers, and said to be uncalibrated. */
    val DEFAULT = Calibration(2, 0.9070068176689573, 0.44940582353426284, false)

    fun calibration(modelName: String): Calibration {
        val name = modelName.substringAfterLast('/').lowercase()
        return KNOWN[name] ?: KNOWN.entries.firstOrNull { name.contains(it.key) }?.value ?: DEFAULT
    }

    fun probabilities(scores: DoubleArray, temperature: Double): DoubleArray {
        if (scores.isEmpty()) return DoubleArray(0)
        val scaled = DoubleArray(scores.size) { scores[it] / temperature }
        val best = scaled.max()
        var total = 0.0
        val out = DoubleArray(scaled.size)
        for (i in scaled.indices) {
            out[i] = exp(scaled[i] - best)
            total += out[i]
        }
        if (total <= 0.0) return DoubleArray(scaled.size) { 1.0 / scaled.size }
        for (i in out.indices) out[i] /= total
        return out
    }

    fun decide(scores: DoubleArray, candidates: List<Action>, calibration: Calibration): Decision {
        require(scores.size == candidates.size) {
            "Scored ${scores.size} of ${candidates.size} candidates"
        }
        val probs = probabilities(scores, calibration.temperature)
        var best = 0
        for (i in probs.indices) if (probs[i] > probs[best]) best = i
        val confidence = probs[best]
        return Decision(
            best = candidates[best],
            confidence = confidence,
            probabilities = probs,
            action = if (confidence >= calibration.threshold) candidates[best] else null,
        )
    }
}
