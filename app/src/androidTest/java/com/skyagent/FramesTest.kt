package com.skyagent

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Walks the app on an emulator and saves a PNG of every screen the user meets.
 * Not shipped behaviour: it only drives the interface that is already there.
 *
 * The accessibility service is switched on from inside this test, after
 * instrumentation owns the process. Enabling it from the harness instead kills the
 * app process under the binding, and Android then reports the service as crashed.
 */
@RunWith(AndroidJUnit4::class)
class FramesTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instr)
    private val target get() = instr.targetContext
    private val out by lazy { File(target.getExternalFilesDir(null), "frames").apply { mkdirs() } }
    private val component = "com.skyagent/com.skyagent.AgentAccessibilityService"

    private fun pause(ms: Long) = SystemClock.sleep(ms)

    private fun note(line: String) {
        println("FRAME $line")
        File(out, "notes.txt").appendText(line + "\n")
    }

    private fun clearDialogs() {
        repeat(3) {
            val wait = device.findObject(By.text("Wait")) ?: return
            wait.click()
            pause(1000)
        }
    }

    private fun shot(name: String) {
        clearDialogs()
        var bmp: Bitmap? = null
        for (i in 0 until 6) {
            bmp = instr.uiAutomation.takeScreenshot()
            if (bmp != null) break
            pause(400)
        }
        val image = bmp ?: throw IllegalStateException("no screenshot for $name")
        FileOutputStream(File(out, name)).use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        note("saved $name ${image.width}x${image.height}")
    }

    private fun tapText(vararg texts: String): Boolean {
        for (t in texts) {
            val node = device.wait(Until.findObject(By.textContains(t)), 4000)
            if (node != null) {
                node.click()
                pause(2000)
                return true
            }
        }
        note("no node matching ${texts.joinToString()}")
        return false
    }

    private fun overlayField() =
        device.findObject(By.pkg("com.skyagent").clazz("android.widget.EditText"))

    private fun documentsUiOpen() =
        device.hasObject(By.pkg("com.android.documentsui")) ||
            device.hasObject(By.pkg("com.google.android.documentsui"))

    @Test
    fun photographInterface() {
        note("device ${device.productName} api ${android.os.Build.VERSION.SDK_INT}")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        pause(4000)
        clearDialogs()

        // Switch the service on while instrumentation owns the process.
        // Go through a real 0 -> 1 transition: AccessibilityManagerService binds on the change.
        note("before=" + device.executeShellCommand("settings get secure accessibility_enabled").trim())
        device.executeShellCommand("settings put secure accessibility_enabled 0")
        device.executeShellCommand("settings put secure enabled_accessibility_services null")
        pause(2500)
        device.executeShellCommand("settings put secure enabled_accessibility_services $component")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        pause(2500)
        note("enabled=" + device.executeShellCommand("settings get secure accessibility_enabled").trim() +
            "/" + device.executeShellCommand("settings get secure enabled_accessibility_services").trim())

        shot("01-home.png")

        // The model import button opens the system file picker.
        if (tapText("Import .task", "Import a .gguf", "Import")) {
            pause(2000)
            var open = documentsUiOpen()
            if (!open) {
                device.findObject(By.textContains("Import"))?.let { it.click(); pause(2500) }
                open = documentsUiOpen()
            }
            note("file picker opened: $open")
            shot("02-model-import.png")
            if (open) device.pressBack()
            pause(1500)
        }

        // Permissions state as the app reports it.
        shot("03-permissions.png")

        // The system accessibility page where the service is switched on.
        device.executeShellCommand("am start -a android.settings.ACCESSIBILITY_SETTINGS")
        pause(3500)
        clearDialogs()
        if (!tapText("SkyAgent")) {
            tapText("Downloaded apps", "Installed apps", "Downloaded services")
            tapText("SkyAgent")
        }
        pause(2500)
        shot("04-accessibility-settings.png")
        device.pressBack(); pause(1000)
        device.pressBack(); pause(1500)

        // The floating control panel, started while the activity is in front.
        val started = runCatching {
            scenario.onActivity { it.startForegroundService(Intent(it, OverlayService::class.java)) }
        }.onFailure { note("overlay start threw: $it") }.isSuccess
        note("overlay start called=$started")
        pause(2500)
        note("panel visible: ${overlayField() != null}")
        device.executeShellCommand("am start -a android.settings.SETTINGS")
        pause(3500)
        clearDialogs()
        runCatching { overlayField()?.text = "افتح الساعة" }
        pause(1200)
        shot("05-overlay.png")

        // The pointer: does the service bind, draw over another app, and press?
        var service = AgentAccessibilityService.instance
        var waited = 0L
        while (service == null && waited < 30000) {
            pause(1000)
            waited += 1000
            service = AgentAccessibilityService.instance
        }
        note("accessibility instance=${service != null} waited=${waited}ms")
        note("bound=" + device.executeShellCommand(
            "dumpsys accessibility | grep -m1 -A1 'Bound services'"
        ).trim().replace("\n", " | "))
        if (service == null) {
            note("crashlog=" + device.executeShellCommand("logcat -b crash -d -t 40").trim().replace("\n", " / ").take(2500))
            return
        }
        val live = service
        val elements = live.elements()
        note("elements=${elements.size}")
        val row = elements.firstOrNull { it.clickable && it.label.contains("Network", true) }
            ?: elements.firstOrNull { it.clickable && it.label.isNotBlank() }
        note("target=${row?.id} label=${row?.label}")
        if (row != null) {
            runBlocking { withContext(Dispatchers.Main) { live.point(row.id) } }
            pause(400)
            shot("06-cursor.png")
            val pressed = runCatching { live.click(row.id) }.getOrDefault(false)
            note("pressed=$pressed")
            pause(2500)
            shot("07-pressed.png")
            note("screen after press=" + device.currentPackageName)
        }
        runBlocking { withContext(Dispatchers.Main) { live.hideCursor() } }
        scenario.close()
    }
}
