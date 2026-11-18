package com.tombad8900.termuxtoolbox

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bundle = intent.getBundleExtra("com.termux.plugin_result_bundle") ?: intent.extras
        val stdout = bundle?.getString("stdout").orEmpty()
        val stderr = bundle?.getString("stderr").orEmpty()
        val exitCode = bundle?.getInt("exitCode", -1) ?: -1
        val err = bundle?.getInt("err", -1) ?: -1
        val errmsg = bundle?.getString("errmsg").orEmpty()
        val result = Intent(ACTION_RESULT).setPackage(context.packageName)
            .putExtra("stdout", stdout).putExtra("stderr", stderr)
            .putExtra("exitCode", exitCode).putExtra("err", err).putExtra("errmsg", errmsg)
        context.sendBroadcast(result)
    }
    companion object { const val ACTION_RESULT = "com.tombad8900.termuxtoolbox.TERMUX_RESULT" }
}
