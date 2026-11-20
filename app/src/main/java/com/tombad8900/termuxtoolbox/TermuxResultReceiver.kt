package com.tombad8900.termuxtoolbox

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives Termux's PendingIntent callback and forwards only the result fields
 * needed by TermuxCommandClient, including the originating request ID.
 */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bundle = intent.getBundleExtra("result") ?: intent.extras
        val result = Intent(ACTION_RESULT)
            .setPackage(context.packageName)
            .putExtra("requestId", intent.getIntExtra("requestId", -1))
            .putExtra("stdout", bundle?.getString("stdout").orEmpty())
            .putExtra("stderr", bundle?.getString("stderr").orEmpty())
            .putExtra("exitCode", bundle?.getInt("exitCode", -1) ?: -1)
            .putExtra("termuxErrorCode", bundle?.getInt("err", -1) ?: -1)
            .putExtra("errmsg", bundle?.getString("errmsg").orEmpty())

        context.sendBroadcast(result)
    }

    companion object {
        const val ACTION_RESULT = "com.tombad8900.termuxtoolbox.TERMUX_RESULT"
    }
}
