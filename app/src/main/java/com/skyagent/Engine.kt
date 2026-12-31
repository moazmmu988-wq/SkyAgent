package com.skyagent

/**
 * What the agent needs from a language model: scores for a fixed list of
 * candidate replies, and plain text for anything else. The controller talks to
 * this and never to a concrete engine, so swapping llama.cpp for something else
 * changes nothing above it.
 */
interface Engine {
    val ready: Boolean
    val modelName: String

    /** Log P(candidate | prompt) for every candidate, in the order given. */
    /** The score of each candidate, or null when the engine could not read the prompt at all. */
    fun score(prompt: String, candidates: List<String>): DoubleArray?

    fun generate(prompt: String, maxTokens: Int = 256): String

    fun close()
}
