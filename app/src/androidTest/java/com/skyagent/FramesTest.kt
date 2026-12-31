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
 */
@RunWith(AndroidJUnit4::class)
class FramesTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instr)
    private val target get() = instr.targetContext
    private val out by lazy { File(target.getExternalFilesDir(null), "frames").apply { mkdirs() } }

    private fun pause(ms: Long) = SystemClock.sleep(ms)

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
        println("FRAME saved $name ${image.width}x${image.height}")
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
        println("FRAME no node matching ${texts.joinToString()}")
        return false
    }

    @Test
    fun photographInterface() {
        println("FRAME device ${device.productName} api ${android.os.Build.VERSION.SDK_INT}")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        pause(4000)
        clearDialogs()
        shot("01-home.png")

        // The model import button opens the system file picker.
        if (tapText("Import .task", "Import a .gguf", "Import")) {
            pause(2500)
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

        // The floating control panel, over another app. Started from the activity so the
        // app is genuinely in the foreground and the foreground service is allowed to start.
        val started = runCatching {
            scenario.onActivity { it.startForegroundService(Intent(it, OverlayService::class.java)) }
        }.onFailure { println("FRAME overlay start failed: $it") }.isSuccess
        pause(2500)
        device.executeShellCommand("am start -a android.settings.SETTINGS")
        pause(3500)
        clearDialogs()
        runCatching {
            device.findObject(By.pkg("com.skyagent").clazz("android.widget.EditText"))
                ?.text = "افتح الساعة"
        }.onFailure { println("FRAME goal text failed: $it") }
        pause(1200)
        shot("05-overlay.png")
        println("FRAME overlay service started=$started")

        // The pointer the agent draws over the app it is working in.
        var service = AgentAccessibilityService.instance
        var waited = 0L
        while (service == null && waited < 20000) {
            pause(1000)
            waited += 1000
            service = AgentAccessibilityService.instance
        }
        if (service == null) {
            println("FRAME accessibility service never connected")
            println("FRAME enabled=" + device.executeShellCommand("settings get secure enabled_accessibility_services"))
            println("FRAME dumpsys=" + device.executeShellCommand("dumpsys accessibility").take(3000))
        } else {
            runBlocking {
                withContext(Dispatchers.Main) { service!!.readScreen(1500) }
                withContext(Dispatchers.Main) { service!!.point(0) }
            }
            pause(400)
            shot("06-cursor.png")
            val live = service!!
            val tap = CoroutineScope(Dispatchers.Main).launch { live.tapEffect() }
            pause(100)
            shot("07-cursor-tap.png")
            runBlocking { tap.join() }
            runBlocking { withContext(Dispatchers.Main) { live.hideCursor() } }
        }
        scenario.close()
    }
}
