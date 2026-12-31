package com.skyagent

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads a suggested model into private storage: resumes a dropped transfer,
 * refuses to start when it would not fit, and checks the file against the
 * publisher's hash before it is allowed to count as ready.
 */
class ModelStore(private val context: Context) {
    enum class State { ABSENT, DOWNLOADING, VERIFYING, READY, FAILED }

    data class Status(
        val state: State,
        val bytes: Long = 0,
        val total: Long = 0,
        val message: String = "",
    ) {
        val fraction: Float get() = if (total > 0) (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    }

    val statuses = MutableStateFlow<Map<String, Status>>(emptyMap())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var running: String? = null

    private val dir: File get() = File(context.filesDir, "model")

    fun file(option: ModelOption): File = File(dir, option.fileName)

    private fun part(option: ModelOption): File = File(dir, option.fileName + ".part")

    /** Picks up whatever is already on disk. */
    fun refresh() {
        val now = mutableMapOf<String, Status>()
        for (option in ModelCatalog.options) {
            val done = file(option)
            now[option.id] = when {
                done.exists() && done.length() == option.sizeBytes -> Status(State.READY, done.length(), option.sizeBytes)
                done.exists() -> Status(State.ABSENT, 0, option.sizeBytes, "Saved file is the wrong size; download again")
                else -> Status(State.ABSENT, part(option).length(), option.sizeBytes)
            }
        }
        statuses.value = statuses.value.filterValues { it.state == State.DOWNLOADING || it.state == State.VERIFYING } + now
    }

    fun freeBytes(): Long = runCatching {
        val stat = StatFs(dir.also { it.mkdirs() }.absolutePath)
        stat.availableBytes
    }.getOrDefault(0L)

    fun download(option: ModelOption) {
        if (running != null) return
        running = option.id
        job = scope.launch {
            try {
                fetch(option)
            } catch (e: Throwable) {
                publish(option, Status(State.FAILED, part(option).length(), option.sizeBytes, e.message ?: "Download failed"))
            } finally {
                running = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        running = null
        val id = statuses.value.entries.firstOrNull { it.value.state == State.DOWNLOADING }?.key
        if (id != null) ModelCatalog.byId(id)?.let {
            publish(it, Status(State.ABSENT, part(it).length(), it.sizeBytes, "Paused"))
        }
    }

    fun delete(option: ModelOption) {
        if (running == option.id) return
        file(option).delete()
        part(option).delete()
        publish(option, Status(State.ABSENT, 0, option.sizeBytes))
    }

    private fun publish(option: ModelOption, status: Status) {
        statuses.value = statuses.value + (option.id to status)
    }

    private suspend fun fetch(option: ModelOption) {
        dir.mkdirs()
        val part = part(option)
        var have = part.length()
        if (have > option.sizeBytes) {
            part.delete()
            have = 0
        }

        val needed = option.sizeBytes - have
        val free = freeBytes()
        val headroom = 300L shl 20
        if (free < needed + headroom) {
            throw IllegalStateException(
                "Needs ${gb(needed + headroom)} free, this phone has ${gb(free)}. " +
                    "Free up space or pick the smaller model."
            )
        }

        publish(option, Status(State.DOWNLOADING, have, option.sizeBytes))

        val connection = (URL(option.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        connection.connect()

        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK && code != 206) {
            connection.disconnect()
            throw IllegalStateException("The download server answered $code")
        }
        if (code == HttpURLConnection.HTTP_OK && have > 0) {
            // The server ignored the resume request: start the file again.
            part.delete()
            have = 0
        }

        val total = if (connection.contentLengthLong > 0) have + connection.contentLengthLong else option.sizeBytes
        connection.inputStream.use { input ->
            RandomAccessFile(part, "rw").use { out ->
                out.seek(have)
                val buffer = ByteArray(256 * 1024)
                var written = have
                var lastReport = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    written += read
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 400) {
                        publish(option, Status(State.DOWNLOADING, written, total))
                        lastReport = now
                    }
                }
                publish(option, Status(State.DOWNLOADING, written, total))
            }
        }
        connection.disconnect()

        publish(option, Status(State.VERIFYING, option.sizeBytes, option.sizeBytes))
        val digest = sha256(part)
        if (!digest.equals(option.sha256, ignoreCase = true)) {
            part.delete()
            throw IllegalStateException("The file did not match its published checksum; deleted it")
        }
        val target = file(option)
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "Could not move the model into place" }
        publish(option, Status(State.READY, option.sizeBytes, option.sizeBytes))
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun gb(bytes: Long): String = String.format("%.2f GB", bytes / 1e9)
    }
}
