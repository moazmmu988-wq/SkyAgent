package com.skyagent

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * The voice: short Arabic lines out, a spoken goal in.
 *
 * Recognition prefers the on-device Arabic model, because that is the only path
 * that works with the app's network switch closed. When the phone has no pack, or
 * the on-device attempt misses, it falls back to online recognition - and only
 * when the network switch is on, which is the same switch the model downloader
 * uses. [heardBy] always says which path produced the last phrase, so the app can
 * show it rather than guess.
 *
 * Voice never confirms anything: a sensitive step still needs the Allow button.
 */
object Voice {
    /** Which path heard the last phrase, in words the screen shows. */
    val heardBy = MutableStateFlow("")
    val speaking = MutableStateFlow(false)
    val listening = MutableStateFlow(false)

    /** The last phrase recognised, for the goal box. */
    var onHeard: ((String) -> Unit)? = null

    private const val MAX_SPOKEN = 90

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var arabic = false
    private var recognizer: SpeechRecognizer? = null
    private var offline = true
    private var app: Context? = null

    private fun prefs(context: Context) = context.getSharedPreferences("skyagent", Context.MODE_PRIVATE)

    /**
     * Online recognition has its own switch, separate from the model downloader:
     * the downloader shuts itself after a model lands, but speech must not stop
     * working because of that. Default on - he uses it with the network on.
     */
    private fun networkAllowed(context: Context) = prefs(context).getBoolean("speech_online_on", true)

    fun start(context: Context) {
        if (tts != null) return
        app = context.applicationContext
        tts = TextToSpeech(app) { status ->
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) {
                heardBy.value = "No voice on this phone to speak with"
                return@TextToSpeech
            }
            arabic = usable(engine.setLanguage(Locale("ar", "EG")))
            if (!arabic) arabic = usable(engine.setLanguage(Locale("ar")))
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { speaking.value = true }
                override fun onDone(utteranceId: String?) { speaking.value = false }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { speaking.value = false }
            })
            ttsReady = true
        }
    }

    private fun usable(result: Int) =
        result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED

    /** Says one short line. Speaking stops listening, so the phone never hears itself. */
    fun speak(line: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        val text = shorten(line)
        if (text.isEmpty()) return
        stopListening()
        speaking.value = true
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "skyagent")
    }

    fun stopSpeaking() {
        tts?.stop()
        speaking.value = false
    }

    /** Starts listening. Tapping this is what interrupts speech: his voice wins. */
    fun listen(context: Context) {
        stopSpeaking()
        val ctx = context.applicationContext
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            heardBy.value = "This phone has no speech recognition"
            return
        }
        val onDevice = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        heardBy.value = if (onDevice) "Listening on the phone…" else "Listening online…"
        startListening(ctx, preferOffline = onDevice)
    }

    private fun startListening(ctx: Context, preferOffline: Boolean) {
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(ctx).also {
            it.setRecognitionListener(listener(ctx))
            recognizer = it
        }
        offline = preferOffline
        listening.value = true
        rec.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            }
        )
    }

    fun stopListening() {
        recognizer?.cancel()
        listening.value = false
    }

    private fun listener(ctx: Context) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() { stopSpeaking() }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() { listening.value = false }

        override fun onError(error: Int) {
            listening.value = false
            val missed = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            val offlineFailed = offline
            if (offlineFailed && networkAllowed(ctx) &&
                (missed || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_SERVER)
            ) {
                heardBy.value = "On-device missed it, trying online…"
                startListening(ctx, preferOffline = false)
                return
            }
            heardBy.value = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is off"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "No network for online recognition"
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that"
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "No Arabic speech pack, and online speech is off"
                else -> "Couldn't hear that"
            }
        }

        override fun onResults(results: Bundle?) {
            listening.value = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty().trim()
            heardBy.value = if (offline) "Heard on the phone" else "Heard online"
            if (text.isNotEmpty()) onHeard?.invoke(text)
        }

        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    /** One short line: no ticks, no step numbers, no paragraphs. */
    private fun shorten(line: String): String {
        val flat = line.replace("✓", "").replace("✗", "")
            .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (flat.length <= MAX_SPOKEN) return flat
        val cut = flat.take(MAX_SPOKEN)
        return cut.substringBeforeLast(' ', cut).trim() + "…"
    }

    fun shutdown() {
        stopListening()
        stopSpeaking()
        recognizer?.destroy()
        recognizer = null
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
