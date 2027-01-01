package com.skyagent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Decisions API behind the selector. One POST, one answer, and every way it can go
 * wrong named rather than guessed at: a refusal, a bad key, a rate limit, no network, or
 * an answer that names an option we never sent.
 */
class DecisionsClient(private val apiKey: () -> String?) {

    sealed interface Outcome {
        data class Picked(
            val key: String,
            val confidence: Double,
            val probabilities: Map<String, Double>,
        ) : Outcome

        /** [retryable] is true when the same request may work later without the user doing anything. */
        data class Failed(val reason: String, val retryable: Boolean = false) : Outcome
    }

    suspend fun decide(body: String, offered: Set<String>): Outcome = withContext(Dispatchers.IO) {
        val key = apiKey()
        if (key.isNullOrBlank()) return@withContext Outcome.Failed("no API key is saved on this phone")
        val conn = try {
            (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", key)
            }
        } catch (e: Exception) {
            return@withContext Outcome.Failed("no network: ${e.message}", retryable = true)
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code in 200..299 -> parse(text, offered)
                code == 400 -> Outcome.Failed("the service refused the request (safety block)")
                code == 401 || code == 403 -> Outcome.Failed("the API key was rejected")
                code == 429 -> Outcome.Failed("the service is rate limiting this key", retryable = true)
                code >= 500 -> Outcome.Failed("the service answered $code", retryable = true)
                else -> Outcome.Failed("the service answered $code")
            }
        } catch (e: Exception) {
            Outcome.Failed("the request failed: ${e.message}", retryable = true)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/decisions"
        const val QUESTION = "next_action"

        /**
         * Reads the answer and refuses to trust it: the choice has to be one of the options
         * we offered, and a reply we cannot read is a failure rather than an empty answer.
         */
        fun parse(text: String, offered: Set<String>): Outcome {
            val root = try {
                Json.parse(text) as? Map<*, *>
            } catch (e: Exception) {
                null
            } ?: return Outcome.Failed("the service answered something that is not JSON")
            val answers = root["answers"] as? Map<*, *>
                ?: return Outcome.Failed("the answer carried no answers")
            val answer = answers[QUESTION] as? Map<*, *>
                ?: return Outcome.Failed("the answer carried no $QUESTION")
            val choice = answer["choice"] as? String
                ?: return Outcome.Failed("the answer carried no choice")
            val confidence = (answer["confidence"] as? Double)
                ?: return Outcome.Failed("the answer carried no confidence")
            val probabilities = LinkedHashMap<String, Double>()
            (answer["probabilities"] as? Map<*, *>)?.forEach { (k, v) ->
                if (k is String && v is Double) probabilities[k] = v
            }
            if (choice !in offered) {
                return Outcome.Failed("the service chose \"$choice\", which is not an option we sent")
            }
            return Outcome.Picked(choice, confidence, probabilities)
        }
    }
}
