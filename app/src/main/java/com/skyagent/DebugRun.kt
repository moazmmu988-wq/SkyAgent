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
        // Probe only: a goal with spaces in it gets split before it reaches the app over adb,
        // so the probe hands it over with "+" and it is put back together here.
        val goal = intent.getStringExtra("goal")?.replace('+', ' ') ?: return
        AgentController.start(goal)
    }
}
