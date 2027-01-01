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

        /**
         * The bounds check on its own, with no Android in it. An element with an empty
         * or off-screen rect has no pressable point: the middle of nothing is (0,0),
         * which is a corner of the screen, not the thing that was decided on.
         */
        fun pressable(left: Int, top: Int, right: Int, bottom: Int, screenW: Int, screenH: Int): Boolean {
            if (right - left <= 0 || bottom - top <= 0) return false
            val cx = (left + right) / 2f
            val cy = (top + bottom) / 2f
            return cx > 0f && cy > 0f && cx < screenW && cy < screenH
        }
    }

    private var nodes: Map<Int, AccessibilityNodeInfo> = emptyMap()
    private val cursor by lazy { CursorOverlay(this) }

    /**
     * What a tap is aimed at, captured when the decision was made. The digest numbers
     * elements from 1 on every read, so an id means nothing after the next scrape; this
     * is the thing that survives a list shift.
     */
    data class Target(
        val pkg: String,
        val cls: String,
        val res: String,
        val text: String,
        /** What the element says, children included: a list row keeps its words inside it. */
        val label: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        /** Corner radius for the cursor's morph. */
        val radius: Float,
    )

    /** Records the element an id points at right now, before anything else can move. */
    fun capture(id: Int): Target? {
        val n = node(id) ?: return null
        val r = Rect().also { n.getBoundsInScreen(it) }
        return Target(
            pkg = n.packageName?.toString().orEmpty(),
            cls = n.className?.toString().orEmpty(),
            res = n.viewIdResourceName?.substringAfter('/').orEmpty(),
            text = n.text?.toString().orEmpty(),
            label = wordsOf(n),
            left = r.left, top = r.top, right = r.right, bottom = r.bottom,
            // The accessibility tree does not expose a corner radius. This is a fallback, not a
            // measurement: the element's own height capped at half, which is what a Material
            // row looks like anyway. Do not read it as the app's real radius.
            radius = r.height().coerceAtMost(r.width()) / 2f,
        )
    }

    /** Reads the screen again and finds that same element. Null when it is no longer there. */
    fun locate(t: Target): AccessibilityNodeInfo? {
        elements()
        val candidates = nodes.values.filter { n ->
            val r = Rect().also { n.getBoundsInScreen(it) }
            n.packageName?.toString().orEmpty() == t.pkg &&
                n.className?.toString().orEmpty() == t.cls &&
                (t.res.isEmpty() || n.viewIdResourceName?.substringAfter('/').orEmpty() == t.res) &&
                (t.label.isEmpty() || wordsOf(n) == t.label) &&
                (t.text.isEmpty() || n.text?.toString().orEmpty() == t.text) &&
                r.width() > 0 && r.height() > 0
        }
        if (candidates.isEmpty()) return null
        candidates.firstOrNull { n ->
            val r = Rect().also { n.getBoundsInScreen(it) }
            r.left == t.left && r.top == t.top && r.right == t.right && r.bottom == t.bottom
        }?.let { return it }
        // Same identity, moved on the screen: only good enough when the identity says something.
        // With no words and no resource id, "same class in the same app" is not an identity.
        return if (t.label.isNotEmpty() || t.res.isNotEmpty()) candidates.first() else null
    }

    /** True when a press at this rect would land somewhere real on the screen. */
    private fun usable(r: Rect): Boolean {
        val m = resources.displayMetrics
        return pressable(r.left, r.top, r.right, r.bottom, m.widthPixels, m.heightPixels)
    }

    /** The point the pointer should sit on for a captured target. */
    fun centre(t: Target): Pair<Float, Float>? {
        val r = Rect(t.left, t.top, t.right, t.bottom)
        if (!usable(r)) return null
        return r.exactCenterX() to r.exactCenterY()
    }

    /** Moves the visible pointer onto element [id]. */
    suspend fun point(id: Int) {
        val n = node(id) ?: return
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (!usable(r)) return
        cursor.moveTo(r.exactCenterX(), r.exactCenterY())
    }

    /** Turns the cursor into the target's box, 12dp around it, at its own corner radius. */
    suspend fun morphTo(t: Target) {
        val pad = 12 * resources.displayMetrics.density
        cursor.morphTo(
            android.graphics.RectF(
                t.left - pad, t.top - pad, t.right + pad, t.bottom + pad,
            ),
            t.radius,
        )
    }

    /** Moves the pointer to an already-checked point on the screen. */
    suspend fun pointAt(spot: Pair<Float, Float>) = cursor.moveTo(spot.first, spot.second)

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

    /**
     * Every element on the front app's screen that an action could target or that
     * carries a label, numbered from 1 in screen order. Numbering restarts on every
     * read, so an id means nothing after the next call.
     */
    /** The words on a node, or failing that the words of what is inside it. */
    private fun wordsOf(n: AccessibilityNodeInfo): String {
        val own = listOfNotNull(
            if (n.isPassword) null else n.text?.toString(),
            n.contentDescription?.toString()
        )
        val inside = ArrayList<String>()
        fun walk(v: AccessibilityNodeInfo, depth: Int) {
            if (depth > 8 || inside.size > 12) return
            listOfNotNull(
                if (v.isPassword) null else v.text?.toString(),
                v.contentDescription?.toString()
            ).forEach { if (it.isNotBlank()) inside.add(it) }
            for (i in 0 until v.childCount) v.getChild(i)?.let { walk(it, depth + 1) }
        }
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, 1) }
        return ElementWords.label(own, inside, n.viewIdResourceName?.substringAfter('/').orEmpty())
    }

    fun elements(): List<Element> {
        val found = LinkedHashMap<Int, AccessibilityNodeInfo>()
        val out = ArrayList<Element>()
        var count = 0

        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            val ownText = if (n.isPassword) "" else n.text?.toString().orEmpty()
            val desc = n.contentDescription?.toString().orEmpty()
            // A row keeps its words in its children, so the element carries what the row says.
            val text = wordsOf(n).ifBlank { ownText }
            val hint = if (n.isEditable) n.hintText?.toString().orEmpty() else ""
            val clickable = n.isClickable
            val editable = n.isEditable
            val scrollable = n.isScrollable
            // What counts as an element does not change: the row was already worth showing.
            val useful = clickable || editable || scrollable || ownText.isNotEmpty() ||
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

    /** The name a person would call that app, so the model is told "Settings", not a package. */
    fun currentAppLabel(): String {
        val pkg = currentApp()
        if (pkg.isEmpty()) return ""
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault("")
    }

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

    /** Everything written on (or inside) a captured target, for the safety check. */
    fun labelOf(t: Target): String? {
        val n = locate(t) ?: return null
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

    /** Presses a captured target, refusing when it has moved away or its bounds are empty. */
    fun clickTarget(t: Target): Boolean {
        val n = locate(t) ?: return false
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (!usable(r)) return false
        if (clickable(n)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        return swipe(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 80)
    }

    fun click(id: Int): Boolean {
        val n = node(id) ?: return false
        if (clickable(n)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (!usable(r)) return false
        return swipe(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 80)
    }

    /** Types into a captured target, refusing when it has moved away. */
    fun typeTarget(t: Target, text: String): Boolean {
        val n = locate(t)?.takeIf { it.isEditable } ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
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
