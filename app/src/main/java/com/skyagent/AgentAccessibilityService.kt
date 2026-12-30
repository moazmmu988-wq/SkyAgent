package com.skyagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.json.JSONArray
import org.json.JSONObject

class AgentAccessibilityService : AccessibilityService() {
    companion object {
        var instance: AgentAccessibilityService? = null
            private set
    }

    private var nodes: List<AccessibilityNodeInfo> = emptyList()
    private val cursor by lazy { CursorOverlay(this) }

    /** Moves the visible pointer onto element [id]. */
    suspend fun point(id: Int) {
        val n = node(id) ?: return
        val r = Rect().also { n.getBoundsInScreen(it) }
        cursor.moveTo(r.exactCenterX(), r.exactCenterY())
    }

    suspend fun tapEffect() = cursor.tap()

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

    /** Compact JSON of the front app's useful elements, capped at about [limit] characters. */
    fun readScreen(limit: Int): String {
        val found = mutableListOf<AccessibilityNodeInfo>()
        val out = JSONArray()
        var size = 0
        fun walk(n: AccessibilityNodeInfo) {
            val text = if (n.isPassword) "" else n.text?.toString().orEmpty().take(40)
            val desc = n.contentDescription?.toString().orEmpty().take(40)
            val useful = n.isClickable || n.isEditable || text.isNotEmpty() || desc.isNotEmpty()
            if (n.isVisibleToUser && useful && size < limit) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                val item = JSONObject()
                    .put("id", found.size)
                    .put("class", n.className?.toString().orEmpty().substringAfterLast('.'))
                if (text.isNotEmpty()) item.put("text", text)
                if (desc.isNotEmpty()) item.put("desc", desc)
                if (n.isClickable) item.put("clickable", true)
                if (n.isEditable) item.put("editable", true)
                item.put("bounds", JSONArray(listOf(r.left, r.top, r.right, r.bottom)))
                size += item.toString().length
                out.put(item)
                found.add(n)
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it) }
        }
        target()?.let { walk(it) }
        nodes = found
        return out.toString()
    }

    /** The front app window, never this app or its overlay. */
    private fun target(): AccessibilityNodeInfo? =
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .firstOrNull { it.packageName?.toString() != packageName }

    private fun node(id: Int) = nodes.getOrNull(id)?.takeIf { it.refresh() }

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
