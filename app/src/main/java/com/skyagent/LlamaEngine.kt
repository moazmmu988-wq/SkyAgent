package com.skyagent

import java.io.File

/**
 * llama.cpp behind [Engine]: a GGUF file, run in this process on the CPU.
 *
 * The model is not downloaded and not bundled; it is the file the user imported,
 * which is why nothing here assumes a particular name. Scoring is the only
 * interesting call: it evaluates the prompt once and restores that state for
 * every candidate, so the cost of a decision is one prompt plus a handful of
 * short continuations.
 */
class LlamaEngine(
    private val file: File,
    threads: Int = defaultThreads(),
    contextTokens: Int = CONTEXT_TOKENS,
) : Engine {

    private var handle: Long = nativeLoad(file.absolutePath, contextTokens, threads)

    override val ready: Boolean get() = handle != 0L
    override val modelName: String get() = file.name

    init {
        check(handle != 0L) { lastError().ifBlank { "Could not load ${file.name}" } }
    }

    @Synchronized
    override fun score(prompt: String, candidates: List<String>): DoubleArray? {
        check(ready) { "Load a model first" }
        require(candidates.isNotEmpty()) { "No candidates to score" }
        // null means the engine refused the prompt. Returning zeros here would turn a
        // refusal into a 1/N guess that the threshold vetoes, which looks like caution.
        val scores = nativeScore(handle, prompt, candidates.toTypedArray()) ?: return null
        check(scores.size == candidates.size) {
            lastError().ifBlank { "Scoring returned ${scores.size} of ${candidates.size} scores" }
        }
        return scores
    }

    @Synchronized
    override fun generate(prompt: String, maxTokens: Int): String {
        check(ready) { "Load a model first" }
        return nativeGenerate(handle, prompt, maxTokens)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            nativeFree(handle)
            handle = 0L
        }
    }

    fun tokenCount(text: String): Int = if (ready) nativeTokenCount(handle, text) else 0

    companion object {
        /** Enough for the digest, the candidate list and six steps of history. */
        const val CONTEXT_TOKENS = 4096

        init {
            System.loadLibrary("skyagent")
            nativeBackendInit()
        }

        /** Two big cores and two little ones; more threads than that is slower on this class of phone. */
        fun defaultThreads(): Int =
            Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        fun version(): String = nativeVersion()

        fun lastError(): String = nativeLastError()

        @JvmStatic private external fun nativeBackendInit()
        @JvmStatic private external fun nativeLoad(path: String, contextTokens: Int, threads: Int): Long
        @JvmStatic private external fun nativeFree(handle: Long)
        @JvmStatic private external fun nativeScore(handle: Long, prompt: String, candidates: Array<String>): DoubleArray?
        @JvmStatic private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int): String
        @JvmStatic private external fun nativeTokenCount(handle: Long, text: String): Int
        @JvmStatic private external fun nativeLastError(): String
        @JvmStatic private external fun nativeVersion(): String
    }
}
