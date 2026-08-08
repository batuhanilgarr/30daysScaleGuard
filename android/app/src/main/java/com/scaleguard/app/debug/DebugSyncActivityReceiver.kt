package com.scaleguard.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.scaleguard.app.health.ActivitySyncWorker

// Debug-only test hook: lets us trigger an immediate Health Connect sync via
// `adb shell am broadcast -a com.scaleguard.app.DEBUG_SYNC_ACTIVITY -p com.scaleguard.app`
// without waiting for the periodic schedule, to verify the sync pipeline end-to-end.
class DebugSyncActivityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Triggering a manual Health Connect activity sync")
        ActivitySyncWorker.runOnce(context.applicationContext)
    }

    companion object {
        private const val TAG = "DebugSyncActivity"
    }
}
