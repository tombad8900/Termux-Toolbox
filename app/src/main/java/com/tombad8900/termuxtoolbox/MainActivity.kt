package com.tombad8900.termuxtoolbox

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var output: TextView
    private var requestId = 100
    private val resultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val out = intent.getStringExtra("stdout").orEmpty()
            val err = intent.getStringExtra("stderr").orEmpty()
            val code = intent.getIntExtra("exitCode", -1)
            val internal = intent.getStringExtra("errmsg").orEmpty()
            output.text = buildString { append(out); if (err.isNotBlank()) append("\n\n[stderr]\n").append(err); if (internal.isNotBlank()) append("\n\n").append(internal); append("\n\nExit code: ").append(code) }
            status.text = if (code == 0) "اكتمل تنفيذ الأمر" else "انتهى الأمر مع خطأ أو تعذر التنفيذ"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(TermuxResultReceiver.ACTION_RESULT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED) else @Suppress("DEPRECATION") registerReceiver(resultReceiver, filter)
        buildUi()
        checkTermux()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 28, 22, 22); setBackgroundColor(0xFFF5F6FA.toInt()) }
        val title = TextView(this).apply { text = "Termux Toolbox"; textSize = 26f; setTextColor(0xFF172033.toInt()); gravity = Gravity.CENTER; setPadding(0, 12, 0, 20) }
        status = TextView(this).apply { text = "جارٍ فحص Termux..."; textSize = 16f; setTextColor(0xFF334155.toInt()); setPadding(4, 12, 4, 18) }
        val check = Button(this).apply { text = "فحص اتصال Termux"; setOnClickListener { checkTermux() } }
        val test = Button(this).apply { text = "تشغيل اختبار آمن"; setOnClickListener { runTest() } }
        output = TextView(this).apply { text = "نتيجة الأوامر ستظهر هنا"; textSize = 14f; setTextColor(0xFF111827.toInt()); setPadding(14, 14, 14, 14); setBackgroundColor(0xFFFFFFFF.toInt()) }
        root.addView(title, ViewGroup.LayoutParams(-1, -2)); root.addView(status, ViewGroup.LayoutParams(-1, -2)); root.addView(check); root.addView(test)
        val scroll = ScrollView(this); scroll.addView(output); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); setContentView(root)
    }

    private fun checkTermux() {
        val installed = try { packageManager.getPackageInfo("com.termux", 0); true } catch (_: Exception) { false }
        val granted = checkSelfPermission("com.termux.permission.RUN_COMMAND") == PackageManager.PERMISSION_GRANTED
        status.text = when { !installed -> "لم يتمكن Android من اكتشاف Termux (تحقق من تثبيته)"; !granted -> "Termux موجود؛ يلزم منح إذن تشغيل الأوامر من إعدادات التطبيق"; else -> "تم اكتشاف Termux والإذن متاح؛ تحقق من allow-external-apps داخل Termux" }
    }

    private fun runTest() {
        if (checkSelfPermission("com.termux.permission.RUN_COMMAND") != PackageManager.PERMISSION_GRANTED) { status.text = "امنح إذن RUN_COMMAND من إعدادات Android أولًا"; return }
        val intent = Intent("com.termux.RUN_COMMAND").setComponent(ComponentName("com.termux", "com.termux.app.RunCommandService"))
            .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", "echo TERMUX_TOOLBOX_OK; printf 'HOME=%s\n' \"\$HOME\""))
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            .putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "Termux Toolbox connection test")
        val callback = Intent(this, TermuxResultReceiver::class.java)
            .putExtra("requestId", requestId++)
        val pending = PendingIntent.getBroadcast(this, requestId, callback, PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE)
        intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending)
        status.text = "جارٍ إرسال أمر الاختبار إلى Termux..."
        try { startService(intent) } catch (e: Exception) { status.text = "تعذر الاتصال: ${e.message}" }
    }

    override fun onDestroy() { unregisterReceiver(resultReceiver); super.onDestroy() }
}
