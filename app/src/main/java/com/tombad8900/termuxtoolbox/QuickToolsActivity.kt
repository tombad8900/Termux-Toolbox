package com.tombad8900.termuxtoolbox

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

class QuickToolsActivity : Activity() {
    private data class Tool(val id: String, val name: String, val description: String)
    private lateinit var commandClient: TermuxCommandClient
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var toolSpinner: Spinner
    private lateinit var modeSpinner: Spinner
    private lateinit var targetSpinner: Spinner
    private lateinit var modeLabel: TextView
    private lateinit var targetLabel: TextView
    private lateinit var runButton: Button
    private lateinit var saveButton: Button
    private val tools = mutableListOf<Tool>()
    private var lastOutput = ""
    private var activeInput: QuickToolsTransfer? = null
    private var activeOutput: QuickToolsTransfer? = null
    private val busy = AtomicBoolean(false)
    private val requestSave = 721

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        commandClient = TermuxCommandClient(this)
        buildUi()
        status.text = "جارٍ تجهيز الأدوات..."
        val prefs = getSharedPreferences("quick_tools", MODE_PRIVATE)
        if (prefs.getInt("installed_version", 0) >= INSTALL_VERSION) {
            loadTools()
        } else {
            installTools()
        }
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(18), dp(16), dp(24))
            setBackgroundColor(0xFFF3F5F9.toInt())
        }
        page.addView(text("الأدوات السريعة", 25, true, 0xFF172033.toInt()), full())
        page.addView(text("أدوات مباشرة تعمل داخل Termux", 13, false, 0xFF64748B.toInt()), top(4))
        status = text("جارٍ الاتصال بـ Termux...", 14, true, 0xFF334155.toInt())
        page.addView(status, top(14))

        page.addView(text("الأداة", 13, true, 0xFF334155.toInt()), top(18))
        toolSpinner = Spinner(this)
        page.addView(toolSpinner, top(4))
        modeLabel = text("خيارات الفحص", 13, true, 0xFF334155.toInt())
        page.addView(modeLabel, top(12))
        modeSpinner = spinner(listOf("عينة سريعة (50 رابطًا)", "فحص كامل"))
        page.addView(modeSpinner, top(4))
        targetLabel = text("صيغة التحويل", 13, true, 0xFF334155.toInt())
        page.addView(targetLabel, top(10))
        targetSpinner = spinner(listOf("M3U", "JSON", "CSV", "TXT"))
        page.addView(targetSpinner, top(4))

        page.addView(text("أدخل النص أو الروابط أو قائمة IPTV", 13, true, 0xFF334155.toInt()), top(16))
        input = EditText(this).apply {
            hint = "الصق المحتوى هنا..."
            textSize = 14f
            minLines = 6
            maxLines = 12
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFFFFFFF.toInt())
            setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG)
        }
        page.addView(input, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(6) })

        runButton = button("تشغيل الأداة") { runTool() }
        page.addView(runButton, top(12))
        saveButton = button("حفظ النتيجة في ملف") { saveResult() }.apply { isEnabled = false }
        page.addView(saveButton, top(6))
        page.addView(text("النتيجة", 14, true, 0xFF334155.toInt()), top(18))
        output = text("ستظهر النتيجة هنا", 13, false, 0xFF1E293B.toInt()).apply {
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        page.addView(output, top(6))

        val scroll = ScrollView(this).apply { isFillViewport = true; addView(page) }
        setContentView(scroll)
    }

    private fun installTools() {
        status.text = "جارٍ تثبيت الأدوات داخل Termux..."
        QuickToolsInstaller(this, commandClient).install { result ->
            if (!result.isSuccess) {
                status.text = "تعذر تثبيت الأدوات: ${result.errorMessage.ifBlank { result.stderr }.take(500)}"
                return@install
            }
            getSharedPreferences("quick_tools", MODE_PRIVATE).edit()
                .putInt("installed_version", INSTALL_VERSION).apply()
            loadTools()
        }
    }

    private fun loadTools() {
        status.text = "جارٍ تحميل قائمة الأدوات..."
        val script = "python \"\$HOME/.local/share/termux-toolbox/quick-tools/tools/builtin/quicktools.py\" --list-tools"
        commandClient.execute(
            TermuxCommand(
                executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/bash",
                arguments = listOf("-lc", script),
                workingDirectory = TermuxCommand.TERMUX_HOME,
                commandLabel = "تحميل قائمة الأدوات",
                timeoutMs = 20_000L
            )
        ) { result ->
            if (!result.isSuccess) {
                getSharedPreferences("quick_tools", MODE_PRIVATE).edit().clear().apply()
                status.text = "لم أتمكن من قراءة الأدوات؛ سأعيد تثبيتها."
                installTools()
                return@execute
            }
            try {
                val array = JSONArray(result.stdout.trim())
                tools.clear()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    tools.add(Tool(item.getString("id"), item.getString("name"), item.optString("description")))
                }
                toolSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, tools.map { it.name })
                toolSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { updateOptionVisibility() }
                }
                updateOptionVisibility()
                status.text = "الأدوات جاهزة: ${tools.size}"
            } catch (_: Exception) {
                status.text = "تعذر قراءة قائمة الأدوات."
            }
        }
    }

    private fun updateOptionVisibility() {
        val id = tools.getOrNull(toolSpinner.selectedItemPosition)?.id
        val showCheck = id == "iptv_checker" || id == "link_checker"
        val showTarget = id == "format_converter"
        modeLabel.visibility = if (showCheck) View.VISIBLE else View.GONE
        modeSpinner.visibility = if (showCheck) View.VISIBLE else View.GONE
        targetLabel.visibility = if (showTarget) View.VISIBLE else View.GONE
        targetSpinner.visibility = if (showTarget) View.VISIBLE else View.GONE
    }

    private fun runTool() {
        if (!busy.compareAndSet(false, true)) return
        val tool = tools.getOrNull(toolSpinner.selectedItemPosition)
        if (tool == null) {
            busy.set(false)
            status.text = "قائمة الأدوات غير جاهزة."
            return
        }
        if (input.text.isNullOrBlank()) {
            busy.set(false)
            status.text = "أدخل المحتوى أولًا."
            return
        }
        if (!tool.id.matches(Regex("[a-z][a-z0-9_]{1,39}"))) {
            busy.set(false)
            status.text = "معرّف الأداة غير صالح."
            return
        }
        val bytes = input.text.toString().toByteArray(Charsets.UTF_8)
        val inTransfer = QuickToolsBundleProvider.createInput(this, bytes)
        val outTransfer = QuickToolsBundleProvider.createOutput(this)
        activeInput = inTransfer
        activeOutput = outTransfer
        input.setText("")
        lastOutput = ""
        saveButton.isEnabled = false
        runButton.isEnabled = false
        status.text = "جارٍ تنفيذ ${tool.name}..."
        output.text = "جارٍ المعالجة..."
        val mode = if (modeSpinner.selectedItemPosition == 1) "full" else "sample"
        val target = listOf("m3u", "json", "csv", "txt").getOrElse(targetSpinner.selectedItemPosition) { "m3u" }
        val inputUri = inTransfer.uri.toString()
        val outputUri = outTransfer.uri.toString()
        val shell = "set -o pipefail; /system/bin/content read --uri '$inputUri' | python \"\$HOME/.local/share/termux-toolbox/quick-tools/tools/builtin/quicktools.py\" --tool '${tool.id}' --timeout 8 --threads 20 --mode '$mode' --sample-size 50 --target '$target' | /system/bin/content write --uri '$outputUri'"
        commandClient.execute(
            TermuxCommand(
                executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/bash",
                arguments = listOf("-lc", shell),
                workingDirectory = TermuxCommand.TERMUX_HOME,
                commandLabel = "تشغيل ${tool.name}",
                timeoutMs = 600_000L
            )
        ) { result ->
            QuickToolsBundleProvider.removeInput(inTransfer.id)
            QuickToolsBundleProvider.revoke(this, inTransfer.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activeInput = null
            if (!result.isSuccess) {
                finishRun()
                status.text = "فشل التنفيذ: ${result.errorMessage.ifBlank { result.stderr }.take(500)}"
                output.text = result.stderr.ifBlank { result.errorMessage }.take(5000)
                QuickToolsBundleProvider.removeOutput(outTransfer.id)
                QuickToolsBundleProvider.revoke(this, outTransfer.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                activeOutput = null
                return@execute
            }
            Thread({
                val payload = QuickToolsBundleProvider.awaitOutput(outTransfer.id, 15_000)
                runOnUiThread {
                    QuickToolsBundleProvider.removeOutput(outTransfer.id)
                    QuickToolsBundleProvider.revoke(this, outTransfer.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    activeOutput = null
                    if (payload == null) {
                        status.text = "انتهى الأمر لكن تعذر استلام النتيجة."
                        output.text = "لم تصل بيانات النتيجة من Termux."
                    } else {
                        showResult(payload)
                    }
                    finishRun()
                }
            }, "quicktools-result").start()
        }
    }

    private fun showResult(payload: ByteArray) {
        try {
            val result = JSONObject(String(payload, Charsets.UTF_8))
            val summary = result.optString("summary", "اكتملت العملية")
            lastOutput = result.optString("output")
            status.text = summary
            output.text = if (lastOutput.length > 18_000) {
                lastOutput.take(18_000) + "\n\n... تم اختصار العرض. احفظ النتيجة لعرضها كاملة."
            } else lastOutput.ifBlank { summary }
            saveButton.isEnabled = lastOutput.isNotEmpty()
            if (!result.optBoolean("ok", false)) status.text = "لم تكتمل الأداة: $summary"
        } catch (_: Exception) {
            status.text = "تعذر تحليل النتيجة."
            output.text = String(payload, Charsets.UTF_8).take(5000)
        }
    }

    private fun finishRun() {
        busy.set(false)
        runButton.isEnabled = true
    }

    private fun saveResult() {
        if (lastOutput.isEmpty()) return
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "quick-tools-result.txt")
        }
        startActivityForResult(intent, requestSave)
    }

    @Deprecated("Activity result callback retained for minSdk compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestSave && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(lastOutput.toByteArray(Charsets.UTF_8)) }
                status.text = "تم حفظ النتيجة."
            } catch (e: Exception) {
                status.text = "تعذر حفظ الملف: ${e.message}"
            }
        }
    }

    override fun onDestroy() {
        activeInput?.let {
            QuickToolsBundleProvider.removeInput(it.id)
            QuickToolsBundleProvider.revoke(this, it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activeOutput?.let {
            QuickToolsBundleProvider.removeOutput(it.id)
            QuickToolsBundleProvider.revoke(this, it.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        commandClient.close()
        super.onDestroy()
    }

    private fun spinner(items: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@QuickToolsActivity, android.R.layout.simple_spinner_dropdown_item, items)
    }
    private fun button(label: String, action: () -> Unit) = Button(this).apply { text = label; setOnClickListener { action() } }
    private fun text(value: String, size: Int, bold: Boolean, color: Int) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun full() = LinearLayout.LayoutParams(-1, -2)
    private fun top(dp: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(dp) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object { private const val INSTALL_VERSION = 3 }
}
