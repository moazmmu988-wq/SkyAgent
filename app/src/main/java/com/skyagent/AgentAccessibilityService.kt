package com.skyagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class AgentAccessibilityService : AccessibilityService() {
    companion object {
        var instance: AgentAccessibilityService? = null
            private set
    }

    private var nodes: Map<Int, AccessibilityNodeInfo> = emptyMap()
    private val cursor by lazy { CursorOverlay(this) }

    /** Moves the visible pointer onto element [id]. */
    suspend fun point(id: Int) {
        val n = node(id) ?: return
        val r = Rect().also { n.getBoundsInScreen(it) }
        cursor.moveTo(r.exactCenterX(), r.exactCenterY())
    }

    suspend fun tapEffect() = cursor.tap()

    /** Probe only: glide the pointer to a point and press it, with no model involved. */
    suspend fun cursorTo(x: Float, y: Float) {
        cursor.moveTo(x, y)
        kotlinx.coroutines.delay(300)
        cursor.tap()
    }

    fun hideCursor() = cursor.hide()

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        hideCursor()
        instance = null
        AgentController.stop()
        return super.onUnbind(intent)
    }

    /**
     * Every element on the front app's screen that an action could target or that
     * carries a label, numbered from 1 in screen order. Numbering restarts on every
     * read, so an id means nothing after the next call.
     */
    fun elements(): List<Element> {
        val found = LinkedHashMap<Int, AccessibilityNodeInfo>()
        val out = ArrayList<Element>()
        var count = 0

        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            val text = if (n.isPassword) "" else n.text?.toString().orEmpty()
            val desc = n.contentDescription?.toString().orEmpty()
            val hint = if (n.isEditable) n.hintText?.toString().orEmpty() else ""
            val clickable = n.isClickable
            val editable = n.isEditable
            val scrollable = n.isScrollable
            val useful = clickable || editable || scrollable || text.isNotEmpty() ||
                desc.isNotEmpty() || hint.isNotEmpty()

            if (n.isVisibleToUser && useful) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                if (r.width() > 0 && r.height() > 0) {
                    count += 1
                    val flags = buildSet {
                        if (clickable) add("click")
                        if (editable) add("edit")
                        if (scrollable) add("scroll")
                        if (n.isCheckable) add("check")
                        if (n.isChecked) add("checked")
                        if (n.isSelected) add("selected")
                        if (n.isFocused) add("focused")
                    }
                    out.add(
                        Element(
                            id = count,
                            cls = n.className?.toString().orEmpty().substringAfterLast('.'),
                            text = text.take(200),
                            desc = desc.take(200),
                            hint = hint.take(80),
                            res = n.viewIdResourceName?.substringAfter('/').orEmpty(),
                            flags = flags,
                            depth = depth,
                            left = r.left, top = r.top, right = r.right, bottom = r.bottom,
                        )
                    )
                    found[count] = n
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }

        target()?.let { walk(it, 0) }
        nodes = found
        return out
    }

    /** The package of the app the user is looking at. */
    fun currentApp(): String = target()?.packageName?.toString().orEmpty()

    /** Launcher entries, so a goal that names an app can offer opening it. */
    fun launchableApps(): List<String> = apps

    private val apps: List<String> by lazy {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { runCatching { it.loadLabel(pm)?.toString() }.getOrNull() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun openApp(label: String): Boolean {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .firstOrNull { runCatching { it.loadLabel(pm)?.toString() }.getOrNull().equals(label, true) }
            ?: return false
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { startActivity(launch) }.isSuccess
    }

    /** The front app window, never this app or its overlay. */
    private fun target(): AccessibilityNodeInfo? =
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .firstOrNull { it.packageName?.toString() != packageName }

    private fun node(id: Int) = nodes[id]?.takeIf { it.refresh() }

    private fun clickable(n: AccessibilityNodeInfo) =
        generateSequence(n) { it.parent }.firstOrNull { it.isClickable }

    /** Everything written on (or inside) what a tap would hit, for the safety check. */
    fun label(id: Int): String? {
        val n = node(id) ?: return null
        val words = StringBuilder()
        fun walk(v: AccessibilityNodeInfo) {
            listOfNotNull(
                if (v.isPassword) null else v.text,
                v.contentDescription,
                v.viewIdResourceName?.substringAfter('/')
            ).forEach { words.append(it).append(' ') }
            for (i in 0 until v.childCount) v.getChild(i)?.let { walk(it) }
        }
        walk(clickable(n) ?: n)
        return words.toString().trim()
    }

    fun click(id: Int): Boolean {
        val n = node(id) ?: return false
        if (clickable(n)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        val r = Rect().also { n.getBoundsInScreen(it) }
        return swipe(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 80)
    }

    fun type(id: Int, text: String): Boolean {
        val n = node(id)?.takeIf { it.isEditable } ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    suspend fun scroll(down: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val from = metrics.heightPixels * (if (down) 0.75f else 0.35f)
        val to = metrics.heightPixels * (if (down) 0.35f else 0.75f)
        cursor.moveTo(x, from)
        val ok = swipe(x, from, x, to, 350)
        cursor.moveTo(x, to, drag = true, ms = 350)
        return ok
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val stroke = GestureDescription.StrokeDescription(path, 0, ms)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
