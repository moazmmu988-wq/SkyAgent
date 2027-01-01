package com.skyagent

/**
 * The cloud decision behind the same shape the local selector already had: one allowed
 * action, or a question. What changes is only what decides.
 *
 * The confidence gate is the brake. On a goal with nothing on screen to satisfy it the
 * service still returns a winner, so "the catch-all did not win" is not evidence that the
 * answer is good; a confidence under the gate becomes a question to the user.
 */
object CloudSelector {

    const val GATE = 0.7

    sealed interface Result {
        /** Act on [action]; [confidence] is the service's calibrated number. */
        data class Act(val action: Action, val confidence: Double) : Result

        /** The service is not sure enough to act. [best] is what it would have picked. */
        data class Ask(val best: Action?, val confidence: Double, val reason: String) : Result

        /** The service could not be used at all: no key, no network, a refusal. */
        data class Unavailable(val reason: String, val retryable: Boolean) : Result
    }

    /** Turns a client outcome into a decision over the options that were offered. */
    fun decide(
        outcome: DecisionsClient.Outcome,
        keys: Map<String, Action>,
    ): Result = when (outcome) {
        is DecisionsClient.Outcome.Failed ->
            Result.Unavailable(outcome.reason, outcome.retryable)

        is DecisionsClient.Outcome.Picked -> {
            val action = keys[outcome.key]
            when {
                action == null -> Result.Unavailable("the service chose an option we did not offer", false)
                action.op == "handoff" || action.op == "done" || action.op == "wait" ->
                    // The model's own non-actions are decisions too: they carry no gate.
                    Result.Act(action, outcome.confidence)
                outcome.confidence >= GATE -> Result.Act(action, outcome.confidence)
                else -> Result.Ask(
                    action,
                    outcome.confidence,
                    "not sure (${(outcome.confidence * 100).toInt()}%)",
                )
            }
        }
    }

    /** The option keys in the order they are sent, so a reply can be mapped back. */
    fun keys(candidates: List<Action>): Map<String, Action> {
        val out = LinkedHashMap<String, Action>()
        candidates.forEachIndexed { i, a -> out["e%02d".format(i)] = a }
        out["e%02d".format(candidates.size)] = Action("handoff", app = null)
        return out
    }
}
