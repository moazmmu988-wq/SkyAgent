package com.skyagent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The models on offer: size, licence and what each one is for, then one button
 * that downloads it. The file picker above stays for a GGUF already on the phone.
 */
@Composable
fun ModelPicker(store: ModelStore) {
    val statuses by store.statuses.collectAsState()
    val online by store.online.collectAsState()
    val speechOnline by store.speechOnline.collectAsState()
    val free = remember(statuses) { store.freeBytes() }
    val freeRam = remember(statuses) { store.freeRam() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "The network has exactly two uses, each with its own switch: fetching a model file, and " +
                "online speech recognition when the phone's own Arabic recognition misses. The model " +
                "itself runs on this phone.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Switch(checked = online, onCheckedChange = { store.setOnline(it) })
            Text(
                if (online) "Model downloader on: huggingface.co, model files only"
                else "Model downloader off",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Switch(checked = speechOnline, onCheckedChange = { store.setSpeechOnline(it) })
            Text(
                if (speechOnline) "Online speech on: used only when the phone's own Arabic recognition misses"
                else "Online speech off: recognition stays on the phone",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        for (option in ModelCatalog.options) {
            val status = statuses[option.id] ?: ModelStore.Status(ModelStore.State.ABSENT)
            HorizontalDivider()
            Text("${option.title} · ${option.tag}", style = MaterialTheme.typography.titleSmall)
            Text(
                "Storage ${ModelStore.gb(option.sizeBytes)} · " +
                    "needs about ${ModelStore.gb(option.ramBytes)} of free memory · ${option.license}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(option.note, style = MaterialTheme.typography.bodySmall)
            if (freeRam > 0 && freeRam < option.ramBytes) {
                Text(
                    "This phone has ${ModelStore.gb(freeRam)} free right now, so this one will " +
                        "probably refuse to load. It can still be downloaded.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            when (status.state) {
                ModelStore.State.READY -> {
                    Text("Ready on this phone", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { store.delete(option) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Delete (frees ${ModelStore.gb(option.sizeBytes)})") }
                }
                ModelStore.State.DOWNLOADING -> {
                    LinearProgressIndicator(progress = { status.fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${ModelStore.gb(status.bytes)} of ${ModelStore.gb(status.total)}" +
                            " · ${(status.fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { store.cancel() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Pause")
                    }
                }
                ModelStore.State.VERIFYING -> {
                    LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
                    Text("Checking the file against its published hash…", style = MaterialTheme.typography.bodySmall)
                }
                ModelStore.State.FAILED -> {
                    Text(status.message, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { store.download(option) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Try again")
                    }
                }
                ModelStore.State.ABSENT -> {
                    val resume = status.bytes > 0
                    Text(
                        "Downloading this leaves ${ModelStore.gb(free - option.sizeBytes)} free " +
                            "of the ${ModelStore.gb(free)} on this phone. Needs about " +
                            "${ModelStore.gb(maxOf(2L shl 30, option.sizeBytes + (300L shl 20)))} free to start.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { store.download(option) },
                        enabled = online,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                !online -> "Switch the downloader on to download this"
                                resume -> "Resume (${ModelStore.gb(status.bytes)} already here)"
                                else -> "Download ${ModelStore.gb(option.sizeBytes)}"
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider()
        Text("Model check", style = MaterialTheme.typography.titleSmall)
        val check by ModelSelfTest.result.collectAsState()
        val checking by ModelSelfTest.running.collectAsState()
        Text(
            "Asks the loaded model one question with a made-up screen and shows what it " +
                "answered and how sure it was. If a goal misbehaves, this says whether the " +
                "model is answering at all.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { ModelSelfTest.run() },
            enabled = LlmEngine.ready && !checking,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (checking) "Asking…" else "Answer one prompt") }
        if (check.isNotEmpty()) Text(check, style = MaterialTheme.typography.bodySmall)
        Text(
            "Models come from huggingface.co, and online speech recognition is the only " +
                "other network use. The model itself runs on this phone.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
