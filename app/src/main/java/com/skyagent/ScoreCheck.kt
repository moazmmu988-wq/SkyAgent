package com.skyagent

/** Whether what the engine handed back is a set of scores at all. */
object ScoreCheck {
    fun usable(scores: DoubleArray?, candidates: Int): Boolean =
        scores != null && candidates > 0 && scores.size == candidates
}
