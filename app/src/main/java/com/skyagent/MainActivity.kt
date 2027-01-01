package com.skyagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The screen is the reference's, not Material's: every colour comes from [Theme], so the
 * accent is the orange-red and the page is bone (or near-black), never a Material tint.
 * The whole page is laid out right to left because the app speaks Arabic.
 */
private fun skyScheme(dark: Boolean) = if (dark) darkColorScheme(
    primary = Color(Theme.LIVE),
    onPrimary = Color(Theme.NIGHT),
    primaryContainer = Color(Theme.RAISED),
    onPrimaryContainer = Color(Theme.BONE),
    secondary = Color(Theme.HOT),
    onSecondary = Color(Theme.NIGHT),
    background = Color(Theme.SCREEN_DARK),
    onBackground = Color(Theme.BONE),
    surface = Color(Theme.SCREEN_DARK),
    onSurface = Color(Theme.BONE),
    surfaceVariant = Color(Theme.SLAB),
    onSurfaceVariant = Color(Theme.SOFT),
    outline = Color(Theme.PANEL_RING),
) else lightColorScheme(
    primary = Color(Theme.LIVE),
    onPrimary = Color(Theme.NIGHT),
    primaryContainer = Color(Theme.ROW_LIGHT),
    onPrimaryContainer = Color(Theme.INK),
    secondary = Color(Theme.HOT),
    onSecondary = Color(Theme.NIGHT),
    background = Color(Theme.SCREEN_LIGHT),
    onBackground = Color(Theme.INK),
    surface = Color(Theme.SCREEN_LIGHT),
    onSurface = Color(Theme.INK),
    surfaceVariant = Color(Theme.ROW_LIGHT),
    onSurfaceVariant = Color(Theme.INK),
    outline = Color(Theme.ASH),
)

class MainActivity : ComponentActivity() {
    private var resumes by mutableIntStateOf(0)
    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) LlmEngine.load(applicationContext, uri)
    }
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumes++ }
    private val askMic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumes++ }

    override fun onResume() {
        super.onResume()
        resumes++ // re-check permissions after returning from Settings
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = ModelStore(applicationContext)
        setContent {
            LaunchedEffect(Unit) { store.refresh() }
            MaterialTheme(colorScheme = skyScheme(isSystemInDarkTheme())) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        key(resumes) { Home(store) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Home(store: ModelStore) {
        val status by LlmEngine.status.collectAsState()
        val accessibility = AgentAccessibilityService.instance != null
        val overlay = Settings.canDrawOverlays(this)
        val notifications = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CloudKey()
            Text(stringResource(R.string.model_title), style = MaterialTheme.typography.titleLarge)
            Text(status)
            Button({ pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.import_model))
            }
            ModelPicker(store)
            OutlinedButton({ LlmEngine.load(applicationContext) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.load_saved))
            }
            Text(stringResource(R.string.permissions_title), style = MaterialTheme.typography.titleLarge)
            Step(R.string.perm_accessibility, accessibility) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            Step(R.string.perm_overlay, overlay) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
            Step(R.string.perm_notifications, notifications) {
                if (Build.VERSION.SDK_INT >= 33) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            Step(R.string.perm_mic, mic) { askMic.launch(Manifest.permission.RECORD_AUDIO) }
            Text(stringResource(R.string.voice_notes), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { startForegroundService(Intent(this@MainActivity, OverlayService::class.java)) },
                enabled = accessibility && overlay && LlmEngine.ready,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.start_overlay)) }
        }
    }

    /**
     * The key screen, in their shape: four words at the top, one headline, the provider rows,
     * one primary pill and a plain text button under it, and the honest footnote on the same
     * screen. Theirs is the shape; the words are Egyptian, and the two providers we cannot
     * serve yet are greyed rather than offered.
     *
     * Right to left: the first tab (ابدأ) sits on the right, so the reader meets the journey
     * in the order it happens, and each row puts the provider name on the right.
     */
    @Composable
    private fun CloudKey() {
        var typed by remember { mutableStateOf("") }
        var asking by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(ApiKeyStore.has(this)) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text("ابدأ", style = MaterialTheme.typography.labelLarge)
                Text("السماح", style = MaterialTheme.typography.labelLarge)
                Text("الكلام", style = MaterialTheme.typography.labelLarge)
                Text("المفتاح", style = MaterialTheme.typography.labelLarge)
            }
            Text(
                "عقل من جوجل،\nمجاني بحد يومي.\nبياخد دقيقة.",
                style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 34.sp),
                textAlign = TextAlign.Start,
            )
            Text(
                stringResource(R.string.key_how),
                style = MaterialTheme.typography.bodyMedium,
            )
            ProviderRow("Gemini", "مجاني، من جوجل", live = true)
            ProviderRow("OpenRouter", "لسه مش متاح", live = false)
            ProviderRow("ChatGPT", "لسه مش متاح", live = false)
            Button(
                onClick = {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("افتح صفحة جوجل") }
            if (saved) {
                Text("المفتاح محفوظ", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { ApiKeyStore.clear(this@MainActivity); saved = false }, modifier = Modifier.fillMaxWidth()) {
                    Text("امسح المفتاح")
                }
            } else if (!asking) {
                OutlinedButton(onClick = { asking = true }, modifier = Modifier.fillMaxWidth()) { Text("الصق المفتاح") }
            } else {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("المفتاح") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (typed.isNotBlank()) {
                            ApiKeyStore.save(this@MainActivity, typed)
                            typed = ""
                            asking = false
                            saved = true
                        }
                    },
                    enabled = typed.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("احفظ") }
            }
            Text(
                "المفتاح محفوظ مشفّر على تليفونك، ومش بيتبعت لحد غير جوجل. في الخطة المجانية " +
                    "جوجل ممكن تستخدم الكلام إنها تحسّن خدماتها.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    /** One provider row: the live one is bone, the ones we cannot serve yet are greyed. */
    @Composable
    private fun ProviderRow(name: String, note: String, live: Boolean) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    Color(if (live) Theme.ROW_LIGHT else Theme.RAISED),
                    RoundedCornerShape(60.dp),
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                color = Color(if (live) Theme.INK else Theme.ASH),
            )
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(if (live) Theme.INK_MUTED else Theme.ASH),
            )
        }
    }

    @Composable
    private fun Step(label: Int, granted: Boolean, onClick: () -> Unit) {
        OutlinedButton(onClick, Modifier.fillMaxWidth(), enabled = !granted) {
            Text((if (granted) "✓ " else "") + stringResource(label))
        }
    }
}
