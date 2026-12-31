package com.skyagent

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Walks the app on an emulator and saves a PNG of every screen the user meets.
 * Not shipped behaviour: it only drives the interface that is already there.
 * Diagnostics go to notes.txt next to the PNGs, because the instrumentation
 * stdout does not always reach the CI log.
 */
@RunWith(AndroidJUnit4::class)
class FramesTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instr)
    private val target get() = instr.targetContext
    private val out by lazy { File(target.getExternalFilesDir(null), "frames").apply { mkdirs() } }

    private fun pause(ms: Long) = SystemClock.sleep(ms)

    private fun note(line: String) {
        println("FRAME $line")
        File(out, "notes.txt").appendText(line + "\n")
    }

    /** A slow emulator likes to throw "isn't responding" dialogs over everything. */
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

    @Test
    fun photographInterface() {
        note("device ${device.productName} api ${android.os.Build.VERSION.SDK_INT}")
        note("accessibility instance at start: ${AgentAccessibilityService.instance != null}")

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        pause(4000)
        clearDialogs()
        shot("01-home.png")

        // The floating control panel. Started here, with the activity in front, because a
        // foreground service cannot be started from the background on Android 12+.
        val started = runCatching {
            scenario.onActivity { it.startForegroundService(Intent(it, OverlayService::class.java)) }
        }.onFailure { note("overlay start threw: $it") }.isSuccess
        note("overlay start called=$started")
        pause(3000)
        if (overlayField() == null) {
            note("no panel after in-process start; trying shell")
            note("shell: " + device.executeShellCommand("am start-foreground-service -n com.skyagent/.OverlayService").take(300))
            pause(3000)
        }
        note("panel visible: ${overlayField() != null}")

        // The model import button opens the system file picker.
        if (tapText("Import .task", "Import a .gguf", "Import")) {
            val picker = device.wait(Until.hasObject(By.pkg("com.android.documentsui")), 8000)
            note("file picker opened: $picker")
            if (!picker) {
                device.findObject(By.textContains("Import"))?.let { it.click(); pause(2500) }
                note("picker after retry: " + device.hasObject(By.pkg("com.android.documentsui")))
            }
            shot("02-model-import.png")
            device.pressBack()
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

        // The floating control panel, over another app.
        device.executeShellCommand("am start -a android.settings.SETTINGS")
        pause(3500)
        clearDialogs()
        runCatching { overlayField()?.text = "افتح الساعة" }
            .onFailure { note("goal text failed: $it") }
        pause(1200)
        shot("05-overlay.png")

        // The pointer the agent draws over the app it is working in.
        var service = AgentAccessibilityService.instance
        var waited = 0L
        while (service == null && waited < 25000) {
            pause(1000)
            waited += 1000
            service = AgentAccessibilityService.instance
        }
        note("accessibility instance: ${service != null} after ${waited}ms")
        if (service == null) {
            note("bound=" + device.executeShellCommand("dumpsys accessibility | grep -i 'Bound services' | head -2").trim())
            note("bouncing accessibility_enabled")
            device.executeShellCommand("settings put secure accessibility_enabled 0")
            pause(2000)
            device.executeShellCommand("settings put secure accessibility_enabled 1")
            waited = 0L
            while (service == null && waited < 20000) {
                pause(1000)
                waited += 1000
                service = AgentAccessibilityService.instance
            }
            note("accessibility instance after bounce: ${service != null} after ${waited}ms")
        }
        if (service == null) {
            note("enabled=" + device.executeShellCommand("settings get secure enabled_accessibility_services").trim())
            note("dumpsys=" + device.executeShellCommand("dumpsys accessibility | grep -iE 'Bound services|Enabled services' | head -4").trim())
        } else {
            val live = service
            // elements() fills the service's node list on this build; older builds used readScreen.
            val elements = runCatching { live.elements() }
                .recoverCatching {
                    live.javaClass.getMethod("readScreen", Int::class.javaPrimitiveType)
                        .invoke(live, 1500)
                    emptyList<Any>()
                }
                .onFailure { note("screen read failed: $it") }
                .getOrNull()
            note("elements on screen: ${elements?.size}")
            runBlocking { withContext(Dispatchers.Main) { live.point(0) } }
            pause(400)
            shot("06-cursor.png")
            val tap = CoroutineScope(Dispatchers.Main).launch { live.tapEffect() }
            pause(100)
            shot("07-cursor-tap.png")
            runBlocking { tap.join() }
            runBlocking { withContext(Dispatchers.Main) { live.hideCursor() } }
        }
        scenario.close()
    }
}
