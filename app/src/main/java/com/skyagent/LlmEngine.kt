package com.skyagent

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The model the app is holding, and how it gets loaded. This keeps the surface
 * the screens already use (status, ready, load) and hands the actual work to
 * whichever [Engine] is loaded - today always llama.cpp.
 */
object LlmEngine : Engine {
    val status = MutableStateFlow("مفيش موديل محمّل")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var impl: Engine? = null

    override val ready: Boolean get() = impl?.ready == true
    override val modelName: String get() = impl?.modelName.orEmpty()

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
                status.value = "فشل: ${e.message}"
            }
        }
    }

    private fun copy(context: Context, uri: Uri, dir: File) {
        val picked = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        require(picked.endsWith(".gguf")) { "Pick a .gguf model file" }
        release()
        dir.deleteRecursively()
        dir.mkdirs()
        status.value = "بينسخ $picked…"
        val part = File(dir, "$picked.part")
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            part.outputStream().use { input.copyTo(it) }
        }
        check(part.renameTo(File(dir, picked))) { "Could not save the model" }
    }

    @Synchronized
    private fun release() {
        impl?.close()
        impl = null
    }

    @Synchronized
    private fun open(context: Context, file: File) {
        release()
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        // Refuse before the load, with both numbers, instead of being killed mid-load.
        val needs = file.length() + (512L shl 20)
        // The one message a phone at its limit shows, so it is in his language, with both
        // numbers: what the model needs and what the phone has.
        require(memory.availMem > needs) {
            "الموديل ده محتاج حوالي " + iso(gb(needs)) + " رام فاضية والتليفون فيه " +
                iso(gb(memory.availMem)) + ". اقفل شوية تطبيقات، أو استخدم نسخة " +
                iso("Q4_K_M") + "."
        }
        status.value = "بيحمّل ${file.name}…"
        impl = LlamaEngine(file)
        val calibration = Selector.calibration(file.name)
        status.value = buildString {
            append("جاهز: ${file.name}")
            if (!calibration.calibrated) append(" (مش معايَر، توقّع خطوات مش متأكدة)")
        }
    }

    @Synchronized
    override fun score(prompt: String, candidates: List<String>): DoubleArray? =
        checkNotNull(impl) { "حمّل موديل الأول" }.score(prompt, candidates)

    @Synchronized
    override fun generate(prompt: String, maxTokens: Int): String =
        checkNotNull(impl) { "حمّل موديل الأول" }.generate(prompt, maxTokens)

    @Synchronized
    override fun close() = release()

    private fun gb(bytes: Long) = String.format("%.1f GB", bytes / 1e9)
}
