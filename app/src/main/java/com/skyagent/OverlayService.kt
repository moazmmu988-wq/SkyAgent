package com.skyagent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class OverlayService : Service() {
    private val scope = MainScope()
    private var panel: View? = null
    private var anchor: OrbView? = null
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP; y = 80 }

    override fun onBind(intent: Intent?): IBinder? = null

    // The manifest declares this service with foregroundServiceType="specialUse"; lint cannot
    // resolve the relative ".OverlayService" name and reports the attribute missing. Suppressed
    // here with the declaration named, not because the rule is inconvenient.
    @Suppress("ForegroundServiceType")
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("agent", "Agent", NotificationManager.IMPORTANCE_LOW)
        )
        val note = NotificationCompat.Builder(this, "agent")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.overlay_running))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, note, type)
        Voice.start(this)
        show()
    }

    private fun show() {
        val ui = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        val density = resources.displayMetrics.density
        val status = TextView(ui).apply {
            setTextColor(Theme.ASH)
            textSize = 15f
            maxLines = 6
        }
        val goal = EditText(ui).apply {
            setHint(R.string.goal_hint)
            setTextColor(Theme.BONE)
            setHintTextColor(Theme.ASH)
            textSize = 19f
        }
        fun button(label: Int, onClick: () -> Unit) = Button(ui).apply {
            setText(label)
            textSize = 15f
            background = GradientDrawable().apply {
                cornerRadius = 60 * density
                setColor(Theme.RAISED)
            }
            setTextColor(Theme.BONE)
            setOnClickListener { onClick() }
        }
        goal.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                typing(true)
                v.postDelayed({
                    v.requestFocus()
                    getSystemService(InputMethodManager::class.java).showSoftInput(v, 0)
                }, 200)
            }
            false
        }
        // The mic is the interrupt: tapping it stops whatever it is saying and
        // takes his voice instead. Voice never answers a confirmation.
        Voice.onHeard = { heard ->
            goal.setText(heard)
            goal.setSelection(goal.text.length)
        }
        val controls = LinearLayout(ui).apply {
            addView(button(R.string.mic) { typing(false); Voice.listen(this@OverlayService) })
            addView(button(R.string.run) { typing(false); AgentController.start(goal.text.toString()) })
            addView(button(R.string.stop) { AgentController.stop() })
            addView(button(R.string.close) { stopSelf() })
        }
        val confirm = LinearLayout(ui).apply {
            addView(button(R.string.allow) { AgentController.reply(true) })
            addView(button(R.string.deny) { AgentController.reply(false) })
        }
        val root = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (18 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 30 * density
                setColor(Theme.PANEL)
                setStroke((1 * density).toInt(), Theme.PANEL_RING)
            }
            listOf(status, goal, confirm, controls).forEach { addView(it) }
        }
        panel = root
        // If the overlay permission is missing or the window is refused, say so and stop: a
        // panel that cannot be drawn must not take the app down with it.
        if (runCatching { wm.addView(root, params) }.isFailure) {
            stopSelf()
            return
        }

        // The orb: 56dp, sitting half past the edge at rest, sliding in to 14dp while it
        // listens and shrinking to 0.74 while it works.
        val orb = OrbView(this).apply { setState(OrbView.State.REST) }
        val size = (56 * density).toInt()
        val metrics = resources.displayMetrics
        // The orb is drawn by this service, not by the accessibility service, so it takes the
        // application-overlay type: an accessibility-overlay window needs a token only an
        // AccessibilityService holds, and asking for one here throws BadTokenException, which
        // took the whole app down inside onCreate.
        val orbParams = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        orbParams.gravity = android.view.Gravity.TOP or
            (if (Theme.ORB_ON_RIGHT) android.view.Gravity.END else android.view.Gravity.START)
        orbParams.y = (metrics.heightPixels * 0.33f).toInt()
        orbParams.x = (if (Theme.ORB_ON_RIGHT) 1 else -1) * (size / 2)
        runCatching { wm.addView(orb, orbParams) }.onSuccess { anchor = orb }
        scope.launch {
            Voice.listening.collect { listening ->
                orb.setState(if (listening) OrbView.State.LISTENING else OrbView.State.REST)
                // At rest it hangs half past the edge; listening it slides to 14dp inset.
                val inset = (14 * density).toInt()
                orbParams.x = if (listening) {
                    (if (Theme.ORB_ON_RIGHT) 1 else -1) * (size / 2 - inset)
                } else {
                    (if (Theme.ORB_ON_RIGHT) 1 else -1) * (size / 2)
                }
                runCatching { wm.updateViewLayout(orb, orbParams) }
            }
        }
        scope.launch {
            combine(
                AgentController.log,
                AgentController.pending,
                Voice.heardBy,
                Voice.listening,
            ) { log, ask, heard, listeningNow ->
                listOf(log, ask, heard, listeningNow)
            }.collect { line ->
                val ask = line[1] as String?
                val heard = line[2] as String
                val listeningNow = line[3] as Boolean
                val head = when {
                    ask != null -> getString(R.string.confirm, ask)
                    listeningNow -> "يسمعك"
                    else -> line[0] as String
                }
                status.text = if (heard.isBlank()) head else "$head\n$heard"
                confirm.visibility = if (ask == null) View.GONE else View.VISIBLE
            }
        }
    }

    /** Takes keyboard focus only while you type, so the app underneath stays active. */
    private fun typing(on: Boolean) {
        params.flags = if (on) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        panel?.let { wm.updateViewLayout(it, params) }
    }

    override fun onDestroy() {
        Voice.onHeard = null
        Voice.shutdown()
        AgentController.stop()
        scope.cancel()
        panel?.let { wm.removeView(it) }
        super.onDestroy()
    }
}
