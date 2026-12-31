package com.skyagent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Probe only. Starts the agent loop with a goal handed in by adb, so a screen that hides our
 * overlay - Settings, a system dialog, anything with setHideOverlayWindows - can still be asked
 * a question. Never ships: the app's own panel is the only way in for a real user.
 */
class DebugRun : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val goal = intent.getStringExtra("goal") ?: return
        AgentController.start(goal)
    }
}
