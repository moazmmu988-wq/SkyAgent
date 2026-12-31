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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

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
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { key(resumes) { Home(store) } }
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

    @Composable
    private fun Step(label: Int, granted: Boolean, onClick: () -> Unit) {
        OutlinedButton(onClick, Modifier.fillMaxWidth(), enabled = !granted) {
            Text((if (granted) "✓ " else "") + stringResource(label))
        }
    }
}
