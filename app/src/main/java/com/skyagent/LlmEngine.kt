package com.skyagent

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

object LlmEngine {
    val status = MutableStateFlow("No model loaded")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var llm: LlmInference? = null
    private var name = ""
    var maxTokens = 1280
        private set
    val ready get() = llm != null

    /** With a uri: copies the model into private storage first. Without: loads the saved copy. */
    fun load(context: Context, uri: Uri? = null) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                val dir = File(context.filesDir, "model")
                if (uri != null) copy(context, uri, dir)
                val file = dir.listFiles()?.firstOrNull { !it.name.endsWith(".part") }
                    ?: error("Import a model first")
                open(context, file)
            } catch (e: Throwable) {
                status.value = "Failed: ${e.message}"
            }
        }
    }

    private fun copy(context: Context, uri: Uri, dir: File) {
        val picked = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        require(picked.endsWith(".task") || picked.endsWith(".bin")) { "Pick a .task or .bin file" }
        release()
        dir.deleteRecursively()
        dir.mkdirs()
        status.value = "Copying $picked…"
        val part = File(dir, "$picked.part")
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            part.outputStream().use { input.copyTo(it) }
        }
        check(part.renameTo(File(dir, picked))) { "Could not save the model" }
    }

    @Synchronized
    private fun release() {
        llm?.close()
        llm = null
    }

    @Synchronized
    private fun open(context: Context, file: File) {
        release()
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        require(memory.availMem > file.length() + (400L shl 20)) {
            "Only ${memory.availMem shr 20} MB RAM free. Close apps or use a smaller model"
        }
        status.value = "Loading ${file.name}…"
        name = file.name.lowercase()
        maxTokens = Regex("ekv(\\d+)").find(name)?.groupValues?.get(1)?.toInt() ?: 1280

        fun create(backend: LlmInference.Backend) = LlmInference.createFromOptions(
            context,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(file.absolutePath)
                .setMaxTokens(maxTokens)
                .setPreferredBackend(backend)
                .build()
        )

        var used = "GPU"
        llm = try {
            create(LlmInference.Backend.GPU)
        } catch (e: Exception) {
            used = "CPU"
            create(LlmInference.Backend.CPU)
        }
        status.value = "Ready on $used: ${file.name}"
    }

    @Synchronized
    fun generate(prompt: String): String {
        val engine = checkNotNull(llm) { "Load a model first" }
        val wrapped = when {
            "gemma" in name -> "<start_of_turn>user\n$prompt<end_of_turn>\n<start_of_turn>model\n"
            "qwen" in name -> "<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n"
            else -> prompt
        }
        val session = LlmInferenceSession.createFromOptions(
            engine,
            LlmInferenceSession.LlmInferenceSessionOptions.builder()
                .setTopK(1)
                .setTemperature(0.1f)
                .build()
        )
        return try {
            session.addQueryChunk(wrapped)
            session.generateResponse()
        } finally {
            session.close()
        }
    }
}
