package com.skyagent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Probe only. Puts an API key into the keystore-backed store over adb, so a throwaway
 * emulator can make a real Decisions call without the key living in the repo, in CI
 * config, in a build, or in any file this project owns. Never ships: a real user types
 * the key into the app.
 */
class DebugKey : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        if (key.isBlank()) return
        ApiKeyStore.save(context, key)
        android.util.Log.i("SkyAgentKey", "key saved: ${key.length} characters")
    }
}
