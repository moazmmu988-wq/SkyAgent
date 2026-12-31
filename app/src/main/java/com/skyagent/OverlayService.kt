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
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP; y = 80 }

    override fun onBind(intent: Intent?): IBinder? = null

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
        val status = TextView(ui).apply { setTextColor(Color.WHITE); maxLines = 6 }
        val goal = EditText(ui).apply {
            setHint(R.string.goal_hint)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
        }
        fun button(label: Int, onClick: () -> Unit) = Button(ui).apply {
            setText(label)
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
            setPadding(32, 16, 32, 16)
            background = GradientDrawable().apply {
                cornerRadius = 48f
                setColor(0xEE1E293B.toInt())
            }
            listOf(status, goal, confirm, controls).forEach { addView(it) }
        }
        panel = root
        wm.addView(root, params)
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
                    listeningNow -> "Listening…"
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
