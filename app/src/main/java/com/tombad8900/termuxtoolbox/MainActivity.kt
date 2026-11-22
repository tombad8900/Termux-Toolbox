package com.tombad8900.termuxtoolbox

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.content.Intent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.text.Editable
import android.text.TextWatcher

class MainActivity : Activity() {
    private lateinit var commandClient: TermuxCommandClient
    private lateinit var localBridgeClient: TermuxLocalBridgeClient
    private var localBridgeBusy = false
    private lateinit var packageManager: TermuxPackageManager
    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var packageOutput: TextView
    private lateinit var historyOutput: TextView
    private lateinit var packageInput: EditText
    private lateinit var historySearchInput: EditText
    private lateinit var historyStateFilter: Spinner
    private val requestRunCommandPermission = 501
    private val historyPrefs by lazy { getSharedPreferences("operation_history", MODE_PRIVATE) }
    private val history = mutableListOf<JSONObject>()
    private var operationBusy = false
    private val operationButtons = mutableListOf<Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        commandClient = TermuxCommandClient(this)
        localBridgeClient = TermuxLocalBridgeClient(this, commandClient)
        packageManager = TermuxPackageManager(commandClient)
        loadHistory()
        buildUi()
        checkTermux()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(22), dp(18), dp(28))
            setBackgroundColor(0xFFF3F5F9.toInt())
        }
        page.addView(text("Termux Toolbox", 27, true, 0xFF172033), fullWidth())
        page.addView(text("مركز إدارة بيئة Termux وأدواتها", 14, false, 0xFF64748B), withTopMargin(4))

        val statusCard = card()
        statusCard.addView(text("حالة الاتصال", 13, true, 0xFF64748B), fullWidth())
        status = text("جارٍ فحص Termux...", 16, true, 0xFF1E293B)
        statusCard.addView(status, withTopMargin(8))
        page.addView(statusCard, withTopMargin(18))

        page.addView(sectionTitle("التشخيص"), withTopMargin(20))
        page.addView(makeButton("فحص اتصال Termux") { checkTermux() }, withTopMargin(6))
        page.addView(makeButton("اختبار تنفيذ أمر آمن") { runTest() }, withTopMargin(6))
        page.addView(makeButton("فحص البيئة والأدوات الأساسية") { inspectEnvironment() }, withTopMargin(6))
        page.addView(makeButton("اختبار اتصال الجسر المحلي") { testLocalBridge() }, withTopMargin(6))
        page.addView(makeButton("فتح الطرفية التفاعلية") { startActivity(Intent(this, TerminalActivity::class.java)) }, withTopMargin(6))
        page.addView(makeButton("الأدوات السريعة") { startActivity(Intent(this, QuickToolsActivity::class.java)) }, withTopMargin(6))
        output = resultBox("ستظهر هنا نتائج التشخيص والعمليات")
        page.addView(output, withTopMargin(8))

        page.addView(sectionTitle("مدير الحزم"), withTopMargin(24))
        page.addView(text("ابحث عن الحزم أو أدِر الحزم المثبتة. لن يتم تنفيذ أي اسم حزمة كنص Shell.", 12, false, 0xFF64748B), withTopMargin(4))
        packageInput = EditText(this).apply {
            hint = "اسم الحزمة أو كلمة البحث"
            textSize = 14f
            setSingleLine(true)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedCard(0xFFFFFFFF.toInt(), 0xFFCBD5E1.toInt())
        }
        page.addView(packageInput, withTopMargin(10))
        page.addView(makeButton("بحث عن حزمة") { searchPackages() }, withTopMargin(6))
        page.addView(makeButton("تفاصيل الحزمة المكتوبة") { showPackageDetails() }, withTopMargin(6))
        page.addView(makeButton("عرض الحزم المثبتة") { listInstalled() }, withTopMargin(6))
        page.addView(makeButton("تثبيت الحزمة المكتوبة") { confirmPackageAction(true) }, withTopMargin(6))
        page.addView(makeButton("حذف الحزمة المكتوبة") { confirmPackageAction(false) }, withTopMargin(6))
        page.addView(makeButton("تحديث قوائم الحزم") { confirmMaintenance(false) }, withTopMargin(6))
        page.addView(makeButton("ترقية جميع الحزم") { confirmMaintenance(true) }, withTopMargin(6))
        packageOutput = resultBox("نتائج البحث وقائمة الحزم ستظهر هنا")
        page.addView(packageOutput, withTopMargin(8))

        page.addView(sectionTitle("سجل العمليات"), withTopMargin(24))
        page.addView(text("يُحفظ محليًا على الهاتف، ولا يُرسل إلى أي خادم.", 12, false, 0xFF64748B), withTopMargin(4))
        page.addView(makeButton("نسخ سجل العمليات بالكامل") { copyHistory() }, withTopMargin(6))
        page.addView(makeButton("مسح سجل العمليات") { confirmClearHistory() }, withTopMargin(6))
        historySearchInput = EditText(this).apply {
            hint = "ابحث في السجل بالعملية أو النص أو Request ID"
            textSize = 13f
            setSingleLine(true)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedCard(0xFFFFFFFF.toInt(), 0xFFCBD5E1.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderHistory() }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        page.addView(historySearchInput, withTopMargin(8))
        historyStateFilter = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("كل الحالات", "الناجحة فقط", "الفاشلة فقط")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { renderHistory() }
            }
        }
        page.addView(historyStateFilter, withTopMargin(6))
        historyOutput = resultBox("")
        page.addView(historyOutput, withTopMargin(8))
        renderHistory()

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(page)
        }
        setContentView(scroll)
    }

    private fun checkTermux() {
        val readiness = commandClient.inspectReadiness()
        when {
            !readiness.termuxInstalled -> status.text = "Termux غير مثبت أو غير ظاهر لنظام Android"
            !readiness.runCommandPermissionGranted -> {
                status.text = "يلزم منح إذن تشغيل الأوامر"
                requestPermissions(arrayOf("com.termux.permission.RUN_COMMAND"), requestRunCommandPermission)
            }
            else -> status.text = "Termux متصل؛ إذن تشغيل الأوامر متاح"
        }
    }

    @Deprecated("Deprecated Android callback retained for compatibility")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestRunCommandPermission) {
            val ready = commandClient.inspectReadiness()
            status.text = if (ready.termuxInstalled && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
                "تم منح الإذن؛ الاتصال جاهز" else "الإذن غير متاح؛ لن تُرسل أوامر"
        }
    }

    private fun runTest() {
        executeTracked("اختبار الاتصال", output) { callback ->
            commandClient.execute(
                TermuxCommand(
                    executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/bash",
                    arguments = listOf("-lc", "printf 'TERMUX_TOOLBOX_OK\\n'; printf 'HOME=%s\\n' \"\$HOME\"; printf 'PREFIX=%s\\n' \"\$PREFIX\""),
                    workingDirectory = TermuxCommand.TERMUX_HOME,
                    commandLabel = "اختبار اتصال آمن",
                    timeoutMs = 15_000L
                ),
                callback
            )
        }
    }
    private fun inspectEnvironment() {
        val script = "printf 'TERMUX_ENVIRONMENT\\n'; printf 'TMUX_TMPDIR=%s\\nTMUX=%s\\n' \"\$TMUX_TMPDIR\" \"\$TMUX\"; tmux display-message -p 'TMUX_SOCKET=#{socket_path}' 2>&1; tmux list-sessions -F 'SESSION=#{session_name} OWNER=#{@termux_toolbox}' 2>&1; printf 'TERMUX_VERSION='; termux-info 2>/dev/null | head -n 2; printf '\\nPREFIX=%s\\nHOME=%s\\n' \"\$PREFIX\" \"\$HOME\"; printf '\\nDISK\\n'; df -h \"\$PREFIX\" 2>/dev/null | tail -n 1; printf '\\nCORE_TOOLS\\n'; for x in pkg apt dpkg git python python3 node ruby perl clang ffmpeg curl wget openssh; do if command -v \"\$x\" >/dev/null 2>&1; then printf '%s: %s\\n' \"\$x\" \"$(command -v \"\$x\")\"; else printf '%s: غير مثبت\\n' \"\$x\"; fi; done"
        executeTracked("تشخيص البيئة", output) { callback ->
            commandClient.execute(
                TermuxCommand(
                    executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/bash",
                    arguments = listOf("-lc", script),
                    workingDirectory = TermuxCommand.TERMUX_HOME,
                    commandLabel = "تشخيص بيئة Termux",
                    timeoutMs = 45_000L
                ),
                callback
            )
        }
    }

    private fun testLocalBridge() {
        if (localBridgeBusy) {
            output.text = "اختبار الجسر المحلي قيد التنفيذ بالفعل."
            return
        }
        if (operationBusy) {
            output.text = "انتظر انتهاء العملية الحالية ثم اختبر الجسر المحلي."
            return
        }
        localBridgeBusy = true
        output.text = "جارٍ تشغيل خدمة Termux المحلية والتحقق من اتصال التطبيق..."
        localBridgeClient.startAndPing { message ->
            localBridgeBusy = false
            output.text = message
        }
    }

    private fun searchPackages() {
        val query = packageInput.text.toString()
        hideKeyboard()
        runPackageOperation("البحث عن: $query", packageOutput) { callback -> packageManager.search(query, callback) }
    }

    private fun showPackageDetails() {
        val name = packageInput.text.toString().trim()
        if (!name.matches(Regex("[A-Za-z0-9][A-Za-z0-9+_.-]{0,99}"))) {
            packageOutput.text = "اكتب اسم حزمة صالحًا أولًا."
            return
        }
        hideKeyboard()
        runPackageOperation("تفاصيل الحزمة: $name", packageOutput) { callback ->
            packageManager.details(name, callback)
        }
    }

    private fun listInstalled() {
        runPackageOperation("عرض الحزم المثبتة", packageOutput) { callback -> packageManager.listInstalled(callback) }
    }

    private fun confirmPackageAction(install: Boolean) {
        val name = packageInput.text.toString().trim()
        if (!name.matches(Regex("[A-Za-z0-9][A-Za-z0-9+_.-]{0,99}"))) {
            packageOutput.text = "اسم الحزمة غير صالح. استخدم اسمًا يبدأ بحرف أو رقم."
            return
        }
        val action = if (install) "تثبيت" else "حذف"
        AlertDialog.Builder(this)
            .setTitle("تأكيد $action الحزمة")
            .setMessage("هل تريد $action الحزمة التالية؟\n\n$name\n\nسيتم تنفيذ العملية داخل Termux وقد تتطلب اتصال إنترنت.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("تأكيد") { _, _ ->
                runPackageOperation("$action $name", packageOutput) { callback ->
                    if (install) packageManager.install(name, callback) else packageManager.remove(name, callback)
                }
            }.show()
    }

    private fun confirmMaintenance(upgrade: Boolean) {
        val title = if (upgrade) "ترقية جميع الحزم" else "تحديث قوائم الحزم"
        val message = if (upgrade) "سيتم ترقية الحزم المثبتة وقد يستغرق ذلك وقتًا طويلًا ويستهلك بيانات الإنترنت." else "سيتم تحديث فهارس المستودعات دون تثبيت أو حذف الحزم."
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("متابعة") { _, _ ->
                runPackageOperation(title, packageOutput) { callback ->
                    if (upgrade) packageManager.upgrade(callback) else packageManager.update(callback)
                }
            }.show()
    }

    private fun runPackageOperation(label: String, target: TextView, start: ((TermuxCommandResult) -> Unit) -> Int) {
        executeTracked(label, target) { callback -> start(callback) }
    }

    private fun executeTracked(label: String, target: TextView, create: ((TermuxCommandResult) -> Unit) -> Int) {
        if (operationBusy) {
            target.text = "هناك عملية أخرى قيد التنفيذ. انتظر اكتمالها أولًا."
            return
        }
        val ready = commandClient.inspectReadiness()
        if (!ready.termuxInstalled || !ready.runCommandPermissionGranted) {
            target.text = "Termux أو إذن RUN_COMMAND غير متاح. افحص الاتصال أولًا."
            checkTermux()
            return
        }
        operationBusy = true
        setOperationButtonsEnabled(false)
        status.text = "جارٍ التنفيذ: $label"
        target.text = "جارٍ التنفيذ...\n$label"
        val startedAt = SystemClock.elapsedRealtime()
        create { result ->
            operationBusy = false
            setOperationButtonsEnabled(true)
            val duration = SystemClock.elapsedRealtime() - startedAt
            val detail = buildString {
                append(if (result.isSuccess) "نجاح" else "فشل")
                append(" — ").append(label)
                append("\nRequest ID: ").append(result.requestId)
                append("\nState: ").append(result.state.name)
                append("\nExit code: ").append(result.exitCode)
                append("\nالمدة: ").append(duration).append(" ms")
                if (result.stdout.isNotBlank()) append("\n\n").append(result.stdout.trim())
                if (result.stderr.isNotBlank()) append("\n\n[stderr]\n").append(result.stderr.trim())
                if (result.errorMessage.isNotBlank()) append("\n\n").append(result.errorMessage)
                if (result.termuxErrorCode != -1) append("\nTermux error: ").append(result.termuxErrorCode)
            }
            target.text = detail.take(18_000)
            status.text = if (result.isSuccess) "اكتملت العملية بنجاح: $label" else "فشلت العملية: $label (${result.state})"
            addHistory(label, result, duration)
        }
    }

    private fun addHistory(label: String, result: TermuxCommandResult, duration: Long) {
        val item = JSONObject().apply {
            put("time", System.currentTimeMillis())
            put("label", label)
            put("state", result.state.name)
            put("exit", result.exitCode)
            put("request", result.requestId)
            put("duration", duration)
            put("summary", (result.stdout.ifBlank { result.stderr.ifBlank { result.errorMessage } }).take(1200))
            put("stdout", result.stdout.take(MAX_HISTORY_STREAM_CHARS))
            put("stderr", result.stderr.take(MAX_HISTORY_STREAM_CHARS))
            put("errorMessage", result.errorMessage.take(MAX_HISTORY_STREAM_CHARS))
            put("termuxErrorCode", result.termuxErrorCode)
            put("stdoutTruncated", result.stdout.length > MAX_HISTORY_STREAM_CHARS)
            put("stderrTruncated", result.stderr.length > MAX_HISTORY_STREAM_CHARS)
            put("errorTruncated", result.errorMessage.length > MAX_HISTORY_STREAM_CHARS)
        }
        history.add(0, item)
        while (history.size > 100) history.removeAt(history.lastIndex)
        val array = JSONArray()
        history.forEach { array.put(it) }
        historyPrefs.edit().putString("items", array.toString()).apply()
        renderHistory()
    }

    private fun loadHistory() {
        val raw = historyPrefs.getString("items", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until minOf(array.length(), 100)) history.add(array.getJSONObject(i))
        } catch (_: Exception) { history.clear() }
    }

    private fun renderHistory() {
        if (!::historyOutput.isInitialized) return
        val query = if (::historySearchInput.isInitialized) historySearchInput.text.toString().trim().lowercase(Locale.ROOT) else ""
        val stateFilter = if (::historyStateFilter.isInitialized) historyStateFilter.selectedItemPosition else 0
        val filtered = history.filter { item ->
            val state = item.optString("state")
            val success = state == TermuxCommandState.SUCCESS.name && item.optInt("exit", -1) == 0
            val stateMatches = when (stateFilter) {
                1 -> success
                2 -> !success
                else -> true
            }
            val searchable = listOf(
                item.optString("label"), item.optString("state"), item.optString("summary"),
                item.optString("stdout"), item.optString("stderr"), item.optString("errorMessage"),
                item.optString("request"), item.optString("exit")
            ).joinToString(" ").lowercase(Locale.ROOT)
            stateMatches && (query.isBlank() || searchable.contains(query))
        }
        historyOutput.text = if (filtered.isEmpty()) {
            if (history.isEmpty()) "لا توجد عمليات مسجلة بعد."
            else "لا توجد نتائج تطابق البحث أو التصفية الحالية."
        } else buildString {
            append("النتائج: ").append(filtered.size).append(" من ").append(history.size).append(" عملية")
            filtered.take(50).forEachIndexed { index, item ->
                if (index > 0) append("\n\n────────────────\n\n")
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(item.optLong("time")))
                append(time).append("\n")
                append(item.optString("label")).append("\n")
                append("الحالة: ").append(item.optString("state"))
                append(" | Exit: ").append(item.optInt("exit"))
                append(" | ").append(item.optLong("duration")).append(" ms")
                append("\nRequest: ").append(item.optInt("request"))
                val summary = item.optString("summary")
                if (summary.isNotBlank()) append("\n").append(summary)
            }
            if (filtered.size > 50) append("\n\nيتم عرض أحدث 50 نتيجة فقط؛ النسخ الكامل ما زال يشمل السجل كله.")
        }
    }

    private fun formatHistoryItem(item: JSONObject): String = buildString {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(Date(item.optLong("time")))
        append(time).append("\n")
        append(item.optString("label", "عملية")).append("\n")
        append("الحالة: ").append(item.optString("state", "غير معروفة"))
        append(" | Exit: ").append(item.optInt("exit", -1))
        append(" | المدة: ").append(item.optLong("duration")).append(" ms")
        append("\nRequest ID: ").append(item.optInt("request", -1))
        val termuxError = item.optInt("termuxErrorCode", -1)
        if (termuxError != -1) append("\nTermux error: ").append(termuxError)

        val stdout = item.optString("stdout")
        val stderr = item.optString("stderr")
        val error = item.optString("errorMessage")
        val legacySummary = item.optString("summary")

        if (stdout.isNotBlank()) append("\n\n[stdout]\n").append(stdout)
        if (stderr.isNotBlank()) append("\n\n[stderr]\n").append(stderr)
        if (error.isNotBlank()) append("\n\n[error]\n").append(error)
        if (stdout.isBlank() && stderr.isBlank() && error.isBlank() && legacySummary.isNotBlank()) {
            append("\n\n[ملخص محفوظ من إصدار سابق]\n").append(legacySummary)
        }
        if (item.optBoolean("stdoutTruncated")) append("\n[تنبيه: تم اقتطاع stdout لحماية مساحة السجل]")
        if (item.optBoolean("stderrTruncated")) append("\n[تنبيه: تم اقتطاع stderr لحماية مساحة السجل]")
        if (item.optBoolean("errorTruncated")) append("\n[تنبيه: تم اقتطاع رسالة الخطأ لحماية مساحة السجل]")
    }

    private fun copyTextToClipboard(label: String, value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
    }

    private fun copyHistory() {
        if (history.isEmpty()) {
            status.text = "لا يوجد سجل لنسخه"
            return
        }
        val text = history.joinToString("\n\n────────────────────────────────\n\n") {
            formatHistoryItem(it)
        }
        copyTextToClipboard("Termux Toolbox full history", text)
        status.text = "تم نسخ " + history.size + " عملية بالتفاصيل المحفوظة"
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this).setTitle("مسح سجل العمليات")
            .setMessage("سيتم حذف السجل المحلي المحفوظ على هذا الهاتف.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("مسح") { _, _ ->
                history.clear()
                historyPrefs.edit().remove("items").apply()
                renderHistory()
                status.text = "تم مسح سجل العمليات"
            }.show()
    }

    private fun hideKeyboard() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(packageInput.windowToken, 0)
    }

    private fun setOperationButtonsEnabled(enabled: Boolean) {
        operationButtons.forEach { it.isEnabled = enabled }
    }

    private fun makeButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setOnClickListener { action() }
        operationButtons.add(this)
    }

    private fun sectionTitle(value: String) = text(value, 19, true, 0xFF172033)
    private fun text(value: String, size: Int, bold: Boolean, color: Long) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color.toInt())
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = roundedCard(0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt())
    }
    private fun resultBox(initial: String) = TextView(this).apply {
        text = initial
        textSize = 12f
        setTextColor(0xFF1E293B.toInt())
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        gravity = Gravity.START
        setTextIsSelectable(true)
        setPadding(dp(13), dp(13), dp(13), dp(13))
        background = roundedCard(0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt())
        minHeight = dp(90)
    }
    private fun roundedCard(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(15).toFloat(); setStroke(dp(1), stroke)
    }
    private fun fullWidth() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun withTopMargin(top: Int) = fullWidth().apply { topMargin = dp(top) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MAX_HISTORY_STREAM_CHARS = 8_000
    }

    override fun onDestroy() {
        if (::commandClient.isInitialized) commandClient.close()
        super.onDestroy()
    }
}
