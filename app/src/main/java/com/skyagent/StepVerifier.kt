package com.skyagent

/**
 * Did the step actually do something? An action that changed nothing cannot be
 * counted as progress, and a run whose last step changed nothing is not done.
 */
object StepVerifier {
    /** True when the screen is not the one we acted on: something moved. */
    fun landed(before: List<Element>, after: List<Element>): Boolean =
        ScreenDigest.state(before) != ScreenDigest.state(after)

    /** A loading spinner still turning means "wait", not "failed". */
    fun stillLoading(elements: List<Element>): Boolean = ScreenDigest.loading(elements)
}
