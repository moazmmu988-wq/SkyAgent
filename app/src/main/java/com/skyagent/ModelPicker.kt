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
            "الشبكة ليها استعمالين بالظبط، وكل واحد ليه مفتاح لوحده: تنزيل ملف موديل، والتعرّف " +
                "الأونلاين على الكلام لما تعرّف التليفون نفسه يغلط. الموديل نفسه بيشتغل على التليفون ده.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                if (online) "تنزيل الموديلات شغّال: " + iso("huggingface.co") + "، ملفات الموديل بس"
                else "تنزيل الموديلات مقفول",
                style = MaterialTheme.typography.bodySmall,
            )
            SkyToggle(checked = online, onChange = { store.setOnline(it) })
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                if (speechOnline) "التعرّف الأونلاين شغّال: بيشتغل بس لما تعرّف التليفون يغلط"
                else "التعرّف الأونلاين مقفول: التعرّف بيفضل على التليفون",
                style = MaterialTheme.typography.bodySmall,
            )
            SkyToggle(checked = speechOnline, onChange = { store.setSpeechOnline(it) })
        }
        for (option in ModelCatalog.options) {
            val status = statuses[option.id] ?: ModelStore.Status(ModelStore.State.ABSENT)
            HorizontalDivider()
            Text(iso(option.title) + " · " + option.tag, style = MaterialTheme.typography.titleSmall)
            Text(
                "مساحة ${iso(ModelStore.gb(option.sizeBytes))} · " +
                    "محتاج حوالي ${iso(ModelStore.gb(option.ramBytes))} رام فاضية · ${iso(option.license)}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(option.note, style = MaterialTheme.typography.bodySmall)
            if (freeRam > 0 && freeRam < option.ramBytes) {
                Text(
                    "التليفون فيه ${iso(ModelStore.gb(freeRam))} فاضية دلوقتي، فالأغلب ده مش هيتحمّل. " +
                        "بس ينفع تنزّله.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            when (status.state) {
                ModelStore.State.READY -> {
                    Text("جاهز على التليفون ده", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { store.delete(option) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("امسح (بيفضي ${ModelStore.gb(option.sizeBytes)})") }
                }
                ModelStore.State.DOWNLOADING -> {
                    LinearProgressIndicator(progress = { status.fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        iso("${ModelStore.gb(status.bytes)} / ${ModelStore.gb(status.total)}") +
                            " · " + iso("${(status.fraction * 100).toInt()}%"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { store.cancel() }, modifier = Modifier.fillMaxWidth()) {
                        Text("وقّف مؤقتًا")
                    }
                }
                ModelStore.State.VERIFYING -> {
                    LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
                    Text("بيتأكد من الملف على البصمة المنشورة…", style = MaterialTheme.typography.bodySmall)
                }
                ModelStore.State.FAILED -> {
                    Text(status.message, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { store.download(option) }, modifier = Modifier.fillMaxWidth()) {
                        Text("جرّب تاني")
                    }
                }
                ModelStore.State.ABSENT -> {
                    val resume = status.bytes > 0
                    Text(
                        "لو نزّلته هيبقى فاضي ${iso(ModelStore.gb(free - option.sizeBytes))} " +
                            "من ${iso(ModelStore.gb(free))} على التليفون. محتاج حوالي " +
                            "${iso(ModelStore.gb(maxOf(2L shl 30, option.sizeBytes + (300L shl 20))))} فاضية عشان يبدأ.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { store.download(option) },
                        enabled = online,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                !online -> "افتح تنزيل الموديلات عشان تنزّله"
                                resume -> "كمّل (" + iso(ModelStore.gb(status.bytes)) + " موجود خلاص)"
                                else -> "نزّل " + iso(ModelStore.gb(option.sizeBytes))
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider()
        Text("اختبار الموديل", style = MaterialTheme.typography.titleSmall)
        val check by ModelSelfTest.result.collectAsState()
        val checking by ModelSelfTest.running.collectAsState()
        Text(
            "بيسأل الموديل المحمّل سؤال واحد بشاشة متخيّلة وبيوريك ردّه وإد إيه كان واثق. " +
                "لو هدف مش ماشي صح، ده بيقولك إذا كان الموديل بيرد أصلًا ولا لأ.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { ModelSelfTest.run() },
            enabled = LlmEngine.ready && !checking,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (checking) "بيسأل…" else "جاوب على سؤال") }
        if (check.isNotEmpty()) Text(check, style = MaterialTheme.typography.bodySmall)
        Text(
            "الموديلات بتيجي من huggingface.co، والتعرّف الأونلاين على الكلام هو الاستعمال " +
                "التاني الوحيد للشبكة. الموديل نفسه بيشتغل على التليفون ده.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
