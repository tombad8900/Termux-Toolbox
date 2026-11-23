package com.tombad8900.termuxtoolbox

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class QuickToolsActivity : Activity() {
    private data class Tool(
        val id: String, val name: String, val description: String,
        val source: String, val filename: String,
        val icon: String = "🧩", val category: String = "عام",
        val settings: JSONArray = JSONArray()
    )
    private data class SelectedInputFile(val uri: Uri, val name: String, val size: Long?)
    private lateinit var client: TermuxCommandClient
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var mode: Spinner
    private lateinit var target: Spinner
    private lateinit var runButton: Button
    private lateinit var saveButton: Button
    private lateinit var copyAllButton: Button
    private lateinit var copySummaryButton: Button
    private lateinit var filesContainer: LinearLayout
    private lateinit var settingsContainer: LinearLayout
    private val settingViews = mutableMapOf<String, View>()
    private lateinit var progress: ProgressBar
    private val tools = mutableListOf<Tool>()
    private val selectedFiles = mutableListOf<SelectedInputFile>()
    private var activeTool: Tool? = null
    private var lastOutput = ""
    private var lastSummary = ""
    private val activeTransfers = java.util.concurrent.ConcurrentHashMap.newKeySet<QuickToolsSocketTransfer>()
    private val busy = AtomicBoolean(false)
    private val requestSave = 721
    private val requestPickFiles = 722
    private val home = "\$HOME/.local/share/termux-toolbox/quick-tools/tools"
    private val homePath = TermuxCommand.TERMUX_HOME + "/.local/share/termux-toolbox/quick-tools/tools"
    private val depsPath = TermuxCommand.TERMUX_HOME + "/.local/share/termux-toolbox/quick-tools/deps"
    private val pythonPath = TermuxCommand.TERMUX_PREFIX + "/bin/python"

    private data class PythonResponse(
        val stdout: String = "",
        val stderr: String = "",
        val exitCode: Int = -1,
        val transportError: String? = null
    )


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = TermuxCommandClient(this)
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        status = label("جارٍ تحميل الأدوات...", 13, true)
        status.setPadding(dp(14), dp(8), dp(14), dp(8))
        outer.addView(status)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(0xFFF3F5F9.toInt())
        }
        scroll.addView(root)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(outer)
        val installedVersion = getSharedPreferences("quick_tools", MODE_PRIVATE)
            .getInt("installed_version", 0)
        if (installedVersion < INSTALL_VERSION) {
            installTools()
        } else {
            loadTools()
        }
    }

    private fun library() {
        activeTool = null
        root.removeAllViews()
        root.addView(label("الأدوات السريعة", 25, true))
        root.addView(label("شبكة أدوات مستقلة؛ افتح البطاقة للوصول إلى الأداة وإدارتها.", 13, false), top(5))
        val search = EditText(this).apply {
            hint = "ابحث عن أداة..."
            setSingleLine(true)
            textSize = 14f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(search, top(14))
        val groups = Spinner(this).apply {
            adapter = ArrayAdapter(this@QuickToolsActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("كل الأدوات", "IPTV", "الروابط", "تحويل الصيغ", "القوائم", "إضافاتي"))
        }
        root.addView(groups, top(6))
        root.addView(actionButton("لصق وإضافة") {
            val pasted = clipboardText()
            editor(null, pasted)
        }, top(10))
        root.addView(label("اضغط لفتح الأداة، أو اضغط مطولًا لإدارتها.", 12, false), top(5))
        val cards = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        root.addView(cards, top(10))
        fun render() {
            cards.removeAllViews()
            val q = search.text.toString().trim()
            val selected = groups.selectedItemPosition
            val filtered = tools.filter { t ->
                val matchText = q.isEmpty() || t.name.contains(q, true) ||
                    t.description.contains(q, true) || t.id.contains(q, true)
                val matchGroup = when (selected) {
                    1 -> t.id == "iptv_checker"
                    2 -> t.id == "link_checker"
                    3 -> t.id == "format_converter"
                    4 -> t.id == "list_cleaner"
                    5 -> t.source == "user"
                    else -> true
                }
                matchText && matchGroup
            }
            if (filtered.isEmpty()) {
                val empty = label("لا توجد أدوات مطابقة.", 14, false)
                cards.addView(empty, GridLayout.LayoutParams(
                    GridLayout.spec(0), GridLayout.spec(0, 2)
                ).apply { width = -1; topMargin = dp(12) })
            }
            filtered.forEachIndexed { index, tool ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    setBackgroundColor(0xFFFFFFFF.toInt())
                }
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                line.addView(label(tool.icon + "  " + tool.name, 16, true), LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(label(if (tool.source == "builtin") "أصلية" else if (tool.filename.endsWith(".disabled")) "معطّلة" else "إضافتي", 11, true))
                card.addView(line)
                card.addView(label(tool.description.ifBlank { tool.id }, 12, false), top(5))
                card.addView(label(tool.category, 11, true), top(4))
                card.setOnClickListener { toolPage(tool) }
                card.setOnLongClickListener { manageMenu(tool); true }
                val params = GridLayout.LayoutParams(
                    GridLayout.spec(index / 2, 1f),
                    GridLayout.spec(index % 2, 1f)
                ).apply {
                    width = 0
                    height = -2
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
                cards.addView(card, params)
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        groups.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = render()
        }
        render()
    }

    private fun toolPage(tool: Tool) {
        activeTool = tool
        selectedFiles.clear()
        root.removeAllViews()
        root.addView(actionButton("رجوع إلى الأدوات") { library() })
        root.addView(label(tool.name, 23, true), top(12))
        root.addView(label(tool.description, 13, false), top(4))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("إدارة") { manageMenu(tool) }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("نسخ الكود") { readSource(tool) { if (it != null) copyCode(it) } },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        root.addView(actions, top(10))
        settingViews.clear()
        settingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (tool.settings.length() > 0) {
            root.addView(label("إعدادات الأداة", 15, true), top(12))
            root.addView(settingsContainer, top(4))
            renderToolSettings(tool)
        }
        root.addView(label("المدخلات", 14, true), top(14))
        input = EditText(this).apply {
            hint = "الصق النص أو الروابط أو قائمة IPTV..."
            minLines = 6
            maxLines = 12
            textSize = 14f
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(input, LinearLayout.LayoutParams(-1, dp(180)).apply { topMargin = dp(6) })
        val fileActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fileActions.addView(actionButton("📎 اختيار ملف") { pickFiles() }, LinearLayout.LayoutParams(0, -2, 1f))
        fileActions.addView(actionButton("إزالة الملفات") {
            selectedFiles.clear()
            renderSelectedFiles()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        root.addView(fileActions, top(6))
        filesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(filesContainer, top(4))
        renderSelectedFiles()
        runButton = actionButton("تشغيل الأداة") { runTool() }
        runButton.isEnabled = !tool.filename.endsWith(".disabled")
        root.addView(runButton, top(10))
        progress = ProgressBar(this).apply { isIndeterminate = true; visibility = View.GONE }
        root.addView(progress, top(5))
        if (tool.filename.endsWith(".disabled")) {
            root.addView(label("هذه الإضافة معطّلة. فعّلها من قائمة الإدارة قبل التشغيل.", 12, false), top(5))
        }
        root.addView(label("النتيجة", 14, true), top(16))
        val resultActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        copyAllButton = actionButton("نسخ كل المخرجات") { copyResult(lastOutput, "المخرجات") }
        copyAllButton.isEnabled = false
        resultActions.addView(copyAllButton, LinearLayout.LayoutParams(0, -2, 1f))
        copySummaryButton = actionButton("نسخ الملخص") { copyResult(lastSummary, "الملخص") }
        copySummaryButton.isEnabled = false
        resultActions.addView(copySummaryButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        saveButton = actionButton("حفظ في ملف") { saveResult() }.apply { isEnabled = false }
        resultActions.addView(saveButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })
        root.addView(resultActions, top(6))
        output = label("ستظهر النتيجة هنا", 13, false).apply {
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(output, top(6))
    }

    private fun renderToolSettings(tool: Tool) {
        val prefs = getSharedPreferences("quick_tools_settings", MODE_PRIVATE)
        val saved = runCatching { JSONObject(prefs.getString(tool.id, "{}") ?: "{}") }.getOrDefault(JSONObject())
        for (i in 0 until tool.settings.length()) {
            val item = tool.settings.optJSONObject(i) ?: continue
            val key = item.optString("key")
            val title = item.optString("label", key)
            if (!key.matches(Regex("[a-z][a-z0-9_]{0,39}"))) continue
            settingsContainer.addView(label(title, 13, true), top(8))
            val kind = item.optString("type", "text")
            val current = if (saved.has(key)) saved.opt(key) else item.opt("default")
            val control: View = when (kind) {
                "choice" -> {
                    val options = item.optJSONArray("options") ?: JSONArray()
                    val values = item.optJSONArray("values")
                    val labels = (0 until options.length()).map { options.optString(it) }
                    Spinner(this).apply {
                        adapter = ArrayAdapter(this@QuickToolsActivity, android.R.layout.simple_spinner_dropdown_item, labels)
                        val wanted = current?.toString() ?: ""
                        var selected = -1
                        for (j in labels.indices) {
                            val value = if (values != null && values.length() > j) values.optString(j) else labels[j]
                            if (value == wanted || labels[j] == wanted) selected = j
                        }
                        setSelection(if (selected >= 0) selected else 0)
                    }
                }
                "boolean" -> Switch(this).apply { text = title; isChecked = current == true || current?.toString() == "true" }
                "number" -> EditText(this).apply {
                    setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setText(current?.toString() ?: ""); hint = "أدخل رقمًا"
                }
                else -> EditText(this).apply { setSingleLine(true); setText(current?.toString() ?: ""); hint = "أدخل قيمة" }
            }
            settingViews[key] = control
            settingsContainer.addView(control, top(3))
        }
    }

    private fun collectToolSettings(tool: Tool): JSONObject {
        val values = JSONObject()
        for (i in 0 until tool.settings.length()) {
            val item = tool.settings.optJSONObject(i) ?: continue
            val key = item.optString("key")
            val control = settingViews[key] ?: continue
            val kind = item.optString("type", "text")
            val value: Any = when (kind) {
                "choice" -> {
                    val index = (control as Spinner).selectedItemPosition
                    val mapped = item.optJSONArray("values")
                    if (mapped != null && index >= 0 && mapped.length() > index) mapped.optString(index)
                    else item.optJSONArray("options")?.optString(index) ?: ""
                }
                "boolean" -> (control as Switch).isChecked
                "number" -> {
                    val number = (control as EditText).text.toString().trim().toDoubleOrNull()
                        ?: item.optDouble("default", 0.0)
                    number.coerceIn(item.optDouble("min", -1.0e12), item.optDouble("max", 1.0e12))
                }
                else -> (control as EditText).text.toString()
            }
            values.put(key, value)
        }
        getSharedPreferences("quick_tools_settings", MODE_PRIVATE).edit().putString(tool.id, values.toString()).apply()
        return values
    }

    private fun manageMenu(tool: Tool) {
        val choices = if (tool.source == "builtin") arrayOf(
            "نسخ الكود الأصلي", "مشاركة الكود", "إنشاء نسخة في إضافاتي"
        ) else arrayOf(
            "تعديل الكود", "تعديل بيانات الإضافة", "استبدال الكود من الحافظة",
            "إنشاء نسخة", "نسخ الكود", "مشاركة الكود",
            if (tool.filename.endsWith(".disabled")) "تفعيل الإضافة" else "تعطيل الإضافة",
            "استعادة نسخة احتياطية", "حذف الإضافة"
        )
        android.app.AlertDialog.Builder(this).setTitle("إدارة " + tool.name).setItems(choices) { _, which ->
            if (tool.source == "builtin") {
                when (which) {
                    0 -> readSource(tool) { if (it != null) copyCode(it) }
                    1 -> readSource(tool) { if (it != null) shareCode(tool, it) }
                    2 -> duplicateTool(tool)
                }
            } else when (which) {
                0 -> readSource(tool) { if (it != null) editor(tool, it) }
                1 -> editMetadata(tool)
                2 -> {
                    val pasted = clipboardText()
                    if (pasted.isBlank()) status.text = "الحافظة لا تحتوي كودًا نصيًا."
                    else editor(tool, pasted)
                }
                3 -> duplicateTool(tool)
                4 -> readSource(tool) { if (it != null) copyCode(it) }
                5 -> readSource(tool) { if (it != null) shareCode(tool, it) }
                6 -> managerAction(if (tool.filename.endsWith(".disabled")) "enable" else "disable", tool)
                7 -> managerAction("restore", tool)
                8 -> android.app.AlertDialog.Builder(this)
                    .setMessage("سيُحذف ملف الإضافة بعد إنشاء نسخة احتياطية.")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حذف") { _, _ -> managerAction("delete", tool) }
                    .show()
            }
        }.show()
    }

    private fun editor(existing: Tool?, initial: String) {
        val name = EditText(this).apply {
            hint = "اسم الإضافة"
            setSingleLine(true)
            setText(existing?.name ?: Regex("""(?m)^TOOL_NAME\s*=\s*['"]([^'"]+)""").find(initial)?.groupValues?.get(1).orEmpty())
        }
        val description = EditText(this).apply {
            hint = "وصف مختصر"
            setText(existing?.description ?: Regex("""(?m)^TOOL_DESCRIPTION\s*=\s*['"]([^'"]+)""").find(initial)?.groupValues?.get(1).orEmpty())
            minLines = 2
            maxLines = 3
        }
        val icon = EditText(this).apply {
            hint = "رمز الأداة (اختياري)"
            setSingleLine(true)
            setText(existing?.icon ?: "🧩")
        }
        val category = EditText(this).apply {
            hint = "التصنيف"
            setSingleLine(true)
            setText(existing?.category ?: "عام")
        }
        val code = EditText(this).apply {
            setText(initial)
            hint = "الصق أي سكربت Python عادي. لا يلزم قالب أو أسماء محددة.\n\nيعمل الكود بصلاحيات Termux؛ استخدم مصادر موثوقة فقط."
            minLines = 12
            textSize = 12f
            typeface = Typeface.MONOSPACE
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(label("بيانات تظهر في بطاقة الأداة", 13, true))
            addView(name, top(6))
            addView(description, top(6))
            addView(icon, top(6))
            addView(category, top(6))
            addView(label("كود Python كما لصقته", 13, true), top(12))
            addView(code, top(6))
        }
        val scroll = ScrollView(this).apply { addView(form) }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(if (existing == null) "لصق وإضافة أداة" else "تعديل الإضافة")
            .setView(scroll)
            .setNegativeButton("إلغاء", null)
            .setNeutralButton("فحص الصياغة", null)
            .setPositiveButton("حفظ", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-3).setOnClickListener { validatePlugin(code.text.toString()) }
            dialog.getButton(-1).setOnClickListener {
                savePlugin(
                    code.text.toString(), existing,
                    name.text.toString(), description.text.toString(),
                    icon.text.toString(), category.text.toString()
                ) { dialog.dismiss() }
            }
        }
        dialog.show()
    }

    private fun validatePlugin(code: String) {
        sendCodeToManager("validate", "draft_check", code) { response ->
            status.text = if (response.optBoolean("ok")) "صياغة Python سليمة؛ لا يلزم قالب محدد."
                else response.optString("message", "فشل فحص الصياغة.")
        }
    }

    private fun savePlugin(
        code: String, existing: Tool?, name: String, description: String,
        icon: String, category: String, done: () -> Unit
    ) {
        if (code.isBlank()) { status.text = "كود الإضافة فارغ."; return }
        val id = existing?.id ?: ("manual_" + UUID.randomUUID().toString().replace("-", ""))
        val safeIcon = icon.ifBlank { "🧩" }.take(8)
        sendCodeToManager(
            "save", id, code,
            listOf(name, description, safeIcon, category.ifBlank { "عام" })
        ) { response ->
            if (response.optBoolean("ok")) {
                status.text = response.optString("message")
                done()
                loadTools()
            } else status.text = response.optString("message", "تعذر حفظ الإضافة.")
        }
    }

    private fun sendCodeToManager(
        action: String, id: String, code: String,
        extraArgs: List<String> = emptyList(), callback: (JSONObject) -> Unit
    ) {
        if (!id.matches(Regex("[a-z][a-z0-9_]{1,39}"))) {
            callback(JSONObject().put("ok", false).put("message", "معرّف الأداة غير صالح."))
            return
        }
        val command = listOf(pythonPath, homePath + "/builtin/tool_manager.py", action, id) + extraArgs
        executeWithInput(code.toByteArray(Charsets.UTF_8), command, "إدارة كود الأداة", 30_000L) { result ->
            val parsed = runCatching { JSONObject(result.stdout.trim()) }.getOrNull()
            callback(parsed ?: JSONObject().put("ok", false).put(
                "message", result.transportError ?: result.stderr.take(250).ifBlank { "تعذر قراءة استجابة مدير الأدوات." }
            ))
        }
    }

    private fun editMetadata(tool: Tool) {
        val fields = listOf(
            EditText(this).apply { hint = "الاسم"; setText(tool.name) },
            EditText(this).apply { hint = "الوصف"; setText(tool.description); minLines = 2 },
            EditText(this).apply { hint = "الأيقونة"; setText(tool.icon) },
            EditText(this).apply { hint = "التصنيف"; setText(tool.category) },
            EditText(this).apply { hint = "مثال: [{\"key\":\"limit\",\"label\":\"الحد الأقصى\",\"type\":\"number\",\"default\":50,\"min\":1,\"max\":500}]"; setText(tool.settings.toString(2)); minLines = 6; textSize = 11f; typeface = Typeface.MONOSPACE }
        )
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            fields.forEach { addView(it, top(6)) }
        }
        android.app.AlertDialog.Builder(this).setTitle("بيانات الإضافة")
            .setView(form)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ") { _, _ ->
                managerAction("metadata", tool, fields.take(4).map { it.text.toString() } + fields[4].text.toString())
            }.show()
    }

    private fun duplicateTool(tool: Tool) {
        val newId = "copy_" + UUID.randomUUID().toString().replace("-", "")
        managerAction("duplicate", tool, listOf(newId, tool.name + " - نسخة"))
    }

    private fun managerAction(
        action: String, tool: Tool, extraArgs: List<String> = emptyList()
    ) {
        val command = listOf(pythonPath, homePath + "/builtin/tool_manager.py", action, tool.id) + extraArgs
        executeWithInput(ByteArray(0), command, "إدارة الإضافة", 30_000L) { result ->
            val response = runCatching { JSONObject(result.stdout.trim()) }.getOrNull()
            val ok = response?.optBoolean("ok", false) == true && result.exitCode == 0
            status.text = response?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: result.transportError?.take(250)
                ?: result.stderr.take(250).ifBlank { if (ok) "اكتملت العملية." else "فشلت العملية." }
            loadTools()
            if (action == "delete" && ok) {
                android.app.AlertDialog.Builder(this)
                    .setMessage("تم الحذف مع الاحتفاظ بنسخة احتياطية.")
                    .setNegativeButton("إغلاق", null)
                    .setPositiveButton("تراجع") { _, _ -> managerAction("restore", tool) }
                    .show()
            }
        }
    }

    private fun readSource(tool: Tool, callback: (String?) -> Unit) {
        if (!tool.filename.matches(Regex("[a-z][a-z0-9_]{1,39}\\.py(\\.disabled)?"))) {
            callback(null)
            return
        }
        val folder = if (tool.source == "builtin") "builtin" else "user"
        val script = "cat " + home + "/" + folder + "/" + tool.filename
        client.execute(TermuxCommand(TermuxCommand.TERMUX_PREFIX + "/bin/bash", listOf("-lc", script),
            TermuxCommand.TERMUX_HOME, "قراءة كود الأداة", timeoutMs = 15000L)) {
            callback(if (it.isSuccess) it.stdout else null)
        }
    }

    private fun copyCode(code: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("quick-tool", code))
        Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
        status.text = "تم نسخ كود الأداة."
    }

    private fun copyResult(value: String, label: String) {
        if (value.isEmpty()) return
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("quick-tool-result", value))
        Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
        status.text = "تم نسخ " + label + " كاملًا."
    }

    private fun clipboardText(): String {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        if (!clipboard.hasPrimaryClip()) return ""
        return runCatching {
            clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        }.getOrDefault("")
    }

    private fun shareCode(tool: Tool, code: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/x-python"
            putExtra(Intent.EXTRA_SUBJECT, tool.name)
            putExtra(Intent.EXTRA_TEXT, code)
        }, "مشاركة كود الأداة"))
    }

    private fun executeWithInput(
        payload: ByteArray,
        childArguments: List<String>,
        commandLabel: String,
        timeoutMs: Long,
        callback: (PythonResponse) -> Unit
    ) {
        val transfer = try {
            QuickToolsSocketTransfer(payload, timeoutMs + 5_000L)
        } catch (error: Exception) {
            payload.fill(0)
            callback(PythonResponse(transportError = error.message ?: "تعذر فتح قناة النقل المحلية."))
            return
        }
        payload.fill(0)
        activeTransfers.add(transfer)
        val arguments = listOf(
            "-c",
            QuickToolsSocketTransfer.PYTHON_CLIENT_CODE,
            transfer.port.toString(),
            transfer.token
        ) + childArguments

        client.execute(TermuxCommand(
            executablePath = pythonPath,
            arguments = arguments,
            workingDirectory = TermuxCommand.TERMUX_HOME,
            commandLabel = commandLabel,
            timeoutMs = timeoutMs
        )) { commandResult ->
            Thread({
                val packet = transfer.awaitResponse(if (commandResult.isSuccess) 15_000L else 2_000L)
                val response = if (packet == null) {
                    PythonResponse(
                        stderr = commandResult.stderr,
                        transportError = transfer.failureReason
                            ?: commandResult.errorMessage.takeIf { it.isNotBlank() }
                            ?: "لم تصل استجابة Termux عبر قناة النقل المحلية."
                    )
                } else {
                    val envelope = runCatching { JSONObject(String(packet, Charsets.UTF_8)) }.getOrNull()
                    if (envelope == null) {
                        PythonResponse(transportError = "استجابة Termux عبر قناة النقل غير صالحة.")
                    } else {
                        PythonResponse(
                            stdout = envelope.optString("stdout"),
                            stderr = envelope.optString("stderr"),
                            exitCode = envelope.optInt("exit_code", 127)
                        )
                    }
                }
                transfer.close()
                activeTransfers.remove(transfer)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) callback(response)
                }
            }, "quicktools-command-result").start()
        }
    }

    private fun loadTools() {
        status.text = "جارٍ تحميل الأدوات..."
        val script = "python \"" + home + "/builtin/quicktools.py\" --list-tools"
        client.execute(TermuxCommand(TermuxCommand.TERMUX_PREFIX + "/bin/bash", listOf("-lc", script),
            TermuxCommand.TERMUX_HOME, "تحميل قائمة الأدوات", timeoutMs = 20000L)) { result ->
            if (!result.isSuccess) { installTools(); return@execute }
            try {
                val array = JSONArray(result.stdout.trim())
                tools.clear()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    tools.add(Tool(
                        item.getString("id"), item.getString("name"), item.optString("description"),
                        item.optString("source", "user"), item.optString("filename", item.getString("id") + ".py"),
                        item.optString("icon", "🧩"), item.optString("category", "عام"),
                        item.optJSONArray("settings") ?: JSONArray()
                    ))
                }
                getSharedPreferences("quick_tools", MODE_PRIVATE).edit()
                    .putInt("installed_version", INSTALL_VERSION).apply()
                status.text = "الأدوات جاهزة: " + tools.size
                library()
            } catch (_: Exception) { status.text = "تعذر قراءة قائمة الأدوات." }
        }
    }

    private fun installTools() {
        status.text = "جارٍ تثبيت الحزمة..."
        QuickToolsInstaller(this, client).install { result ->
            if (!result.isSuccess) {
                status.text = "تعذر تثبيت الأدوات: " + result.errorMessage.ifBlank { result.stderr }.take(250)
                return@install
            }
            getSharedPreferences("quick_tools", MODE_PRIVATE).edit().putInt("installed_version", INSTALL_VERSION).apply()
            loadTools()
        }
    }

    private fun runTool() {
        if (!busy.compareAndSet(false, true)) return
        val tool = activeTool
        if (tool == null || (input.text.isNullOrBlank() && selectedFiles.isEmpty())) {
            busy.set(false)
            status.text = "أدخل نصًا أو اختر ملفًا أولًا."
            return
        }
        if (!tool.id.matches(Regex("[a-z][a-z0-9_]{1,39}")) || tool.filename.endsWith(".disabled")) {
            busy.set(false)
            status.text = "هذه الأداة غير متاحة للتشغيل."
            return
        }

        val manualText = input.text.toString()
        val fileSnapshot = selectedFiles.toList()
        val toolSettings = collectToolSettings(tool)
        lastOutput = ""
        lastSummary = ""
        saveButton.isEnabled = false
        copyAllButton.isEnabled = false
        copySummaryButton.isEnabled = false
        runButton.isEnabled = false
        input.isEnabled = false
        progress.visibility = View.VISIBLE
        status.text = if (fileSnapshot.isEmpty()) "جارٍ تجهيز المدخلات..." else "جارٍ قراءة الملفات..."
        output.text = "جارٍ المعالجة..."

        Thread({
            try {
                val fileArray = JSONArray()
                var totalFileBytes = 0L
                for (selected in fileSnapshot) {
                    val raw = readUriBytes(selected.uri, MAX_UPLOAD_BYTES)
                    val decoded = try { decodeTextFile(raw) } finally { raw.fill(0) }
                    val normalized = decoded.toByteArray(Charsets.UTF_8)
                    totalFileBytes += normalized.size
                    if (totalFileBytes > MAX_UPLOAD_BYTES) {
                        normalized.fill(0)
                        throw IOException("إجمالي حجم الملفات يتجاوز 22 ميجابايت.")
                    }
                    val encoded = Base64.encodeToString(normalized, Base64.NO_WRAP)
                    normalized.fill(0)
                    fileArray.put(JSONObject()
                        .put("name", selected.name)
                        .put("data", encoded))
                }

                val envelope = JSONObject()
                    .put("__quicktools_payload__", 1)
                    .put("text", manualText)
                    .put("files", fileArray)
                    .put("settings", toolSettings)
                val payload = envelope.toString().toByteArray(Charsets.UTF_8)
                if (payload.size > QuickToolsSocketTransfer.MAX_PAYLOAD_BYTES) {
                    throw IOException("حجم المدخلات بعد تجهيزها يتجاوز الحد المسموح.")
                }

                val command = listOf(pythonPath, homePath + "/builtin/quicktools.py", "--tool", tool.id)
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        payload.fill(0)
                        busy.set(false)
                        return@runOnUiThread
                    }
                    status.text = "جارٍ تنفيذ " + tool.name + "..."
                    executeWithInput(payload, command, "تشغيل " + tool.name, 600_000L) { result ->
                        when {
                            result.transportError != null -> {
                                status.text = "فشل الاتصال المحلي بـ Termux: " + result.transportError.take(250)
                                output.text = result.stderr.take(4000)
                            }
                            result.exitCode != 0 -> {
                                status.text = "فشل تنفيذ الأداة."
                                output.text = result.stderr.ifBlank { result.stdout }.take(4000)
                            }
                            else -> {
                                val completedSuccessfully = showResult(result.stdout.toByteArray(Charsets.UTF_8))
                                if (completedSuccessfully) {
                                    input.setText("")
                                    selectedFiles.clear()
                                    renderSelectedFiles()
                                }
                            }
                        }
                        finishRun()
                    }
                }
            } catch (error: Exception) {
                if (!isFinishing && !isDestroyed) runOnUiThread {
                    status.text = error.message?.take(250) ?: "تعذر قراءة أحد الملفات."
                    output.text = "لم يتم تشغيل الأداة. تحقق من نوع الملف وترميزه وحجمه."
                    finishRun()
                } else busy.set(false)
            }
        }, "quicktools-input-reader").start()
    }

    private fun readUriBytes(uri: Uri, limit: Int): ByteArray {
        val stream = contentResolver.openInputStream(uri)
            ?: throw IOException("تعذر فتح الملف المحدد.")
        stream.use { inputStream ->
            val outputStream = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = inputStream.read(buffer)
                if (count < 0) break
                if (outputStream.size().toLong() + count > limit) {
                    throw IOException("الملف أكبر من الحد المسموح وهو 22 ميجابايت.")
                }
                outputStream.write(buffer, 0, count)
            }
            return outputStream.toByteArray()
        }
    }

    private fun decodeTextFile(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val decoded = try {
            when {
                bytes.size >= 2 && ((bytes[0].toInt() and 0xff) == 0xff && (bytes[1].toInt() and 0xff) == 0xfe) ->
                    String(bytes, Charset.forName("UTF-16"))
                bytes.size >= 2 && ((bytes[0].toInt() and 0xff) == 0xfe && (bytes[1].toInt() and 0xff) == 0xff) ->
                    String(bytes, Charset.forName("UTF-16"))
                else -> Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            }
        } catch (_: Exception) {
            runCatching { String(bytes, Charset.forName("windows-1256")) }.getOrElse {
                throw IOException("ترميز الملف غير مدعوم. احفظه بصيغة UTF-8.")
            }
        }
        if (decoded.any { it == '\u0000' }) {
            throw IOException("يبدو أن الملف ثنائي أو غير نصي؛ اختر ملفًا نصيًا مثل TXT أو M3U أو CSV أو JSON.")
        }
        val controls = decoded.count { it < ' ' && it != '\n' && it != '\r' && it != '\t' && it != '\u000c' }
        if (controls > maxOf(1, decoded.length / 100)) {
            throw IOException("محتوى الملف لا يبدو نصًا قابلًا للقراءة.")
        }
        return decoded
    }

    private fun pickFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, requestPickFiles)
    }

    private fun addPickedFiles(data: Intent?) {
        val uris = mutableListOf<Uri>()
        val clip = data?.clipData
        if (clip != null) {
            for (index in 0 until clip.itemCount) uris.add(clip.getItemAt(index).uri)
        } else data?.data?.let { uris.add(it) }
        for (uri in uris) {
            if (selectedFiles.any { it.uri == uri }) continue
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file.txt"
            var size: Long? = null
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
            selectedFiles.add(SelectedInputFile(uri, name, size))
        }
        renderSelectedFiles()
    }

    private fun renderSelectedFiles() {
        if (!::filesContainer.isInitialized) return
        filesContainer.removeAllViews()
        if (selectedFiles.isEmpty()) {
            filesContainer.addView(label("لم يتم اختيار ملفات.", 12, false))
            return
        }
        selectedFiles.toList().forEach { file ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            row.addView(
                label(file.name + "  •  " + (file.size?.let { formatBytes(it) } ?: "الحجم غير معروف"), 12, false),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(actionButton("إزالة") {
                selectedFiles.removeAll { it.uri == file.uri }
                renderSelectedFiles()
            })
            filesContainer.addView(row, top(4))
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }

    private fun showResult(payload: ByteArray): Boolean {
        try {
            val result = JSONObject(String(payload, Charsets.UTF_8))
            lastSummary = result.optString("summary", "اكتملت العملية")
            lastOutput = result.optString("output")
            status.text = lastSummary
            output.text = if (lastOutput.length > 18000) {
                lastOutput.take(18000) + "\n\n... عُرض جزء من النتيجة فقط. استخدم النسخ الكامل أو الحفظ."
            } else lastOutput
            saveButton.isEnabled = lastOutput.isNotEmpty()
            copyAllButton.isEnabled = lastOutput.isNotEmpty()
            copySummaryButton.isEnabled = lastSummary.isNotEmpty()
            val success = result.optBoolean("ok", false)
            if (!success) status.text = "لم تكتمل الأداة: " + lastSummary
            val adaptation = result.optString("adaptation").trim()
            if (adaptation.isNotEmpty()) {
                val baseStatus = if (success) lastSummary else "لم تكتمل الأداة: " + lastSummary
                status.text = baseStatus + "\n" + adaptation
            }
            val missingModule = result.optString("missing_module").trim()
            if (missingModule.isNotEmpty()) offerMissingModule(missingModule)
            return success
        } catch (_: Exception) {
            status.text = "تعذر تحليل النتيجة."
            output.text = String(payload, Charsets.UTF_8).take(4000)
            return false
        }
    }

    private fun offerMissingModule(moduleName: String) {
        if (!moduleName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*"))) return
        val importName = moduleName.substringBefore(".")
        val packageGuess = mapOf(
            "bs4" to "beautifulsoup4", "yaml" to "PyYAML", "PIL" to "Pillow",
            "cv2" to "opencv-python", "Crypto" to "pycryptodome",
            "dateutil" to "python-dateutil", "dotenv" to "python-dotenv",
            "yt_dlp" to "yt-dlp", "m3u8" to "m3u8", "cloudscraper" to "cloudscraper"
        )[importName] ?: importName
        val packageField = EditText(this).apply {
            setSingleLine(true)
            setText(packageGuess)
            hint = "اسم الحزمة في pip"
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(label("الأداة تحتاج المكتبة: " + moduleName, 14, true))
            addView(label("يمكن تعديل اسم حزمة pip إذا كان مختلفًا عن اسم الاستيراد.", 12, false), top(5))
            addView(packageField, top(8))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("مكتبة Python غير مثبتة")
            .setView(content)
            .setNegativeButton("لاحقًا", null)
            .setPositiveButton("تثبيت") { _, _ ->
                val packageName = packageField.text.toString().trim()
                if (!packageName.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}"))) {
                    status.text = "اسم حزمة pip غير صالح."
                } else {
                    val toolId = activeTool?.id
                    if (toolId == null || !toolId.matches(Regex("[a-z][a-z0-9_]{1,39}"))) {
                        status.text = "تعذر تحديد الإضافة صاحبة المكتبة."
                        return@setPositiveButton
                    }
                    if (!busy.compareAndSet(false, true)) return@setPositiveButton
                    runButton.isEnabled = false
                    input.isEnabled = false
                    progress.visibility = View.VISIBLE
                    status.text = "جارٍ تثبيت " + packageName + "..."
                    executeWithInput(
                        ByteArray(0),
                        listOf(pythonPath, "-m", "pip", "install", "--disable-pip-version-check",
                            "--target", "$depsPath/$toolId", packageName),
                        "تثبيت مكتبة Python للإضافة",
                        300_000L
                    ) { result ->
                        val installed = result.transportError == null && result.exitCode == 0
                        if (installed) {
                            status.text = "تم تجهيز " + packageName + " للإضافة. جارٍ إعادة التشغيل..."
                            Toast.makeText(this, "تم التثبيت وإعادة الفحص", Toast.LENGTH_SHORT).show()
                        } else {
                            status.text = "تعذر تثبيت المكتبة: " +
                                (result.stderr.ifBlank { result.stdout }.ifBlank { result.transportError ?: "تحقق من اتصال الإنترنت وpip." }).take(240)
                        }
                        finishRun()
                        if (installed) runTool()
                    }
                }
            }
            .show()
    }

    private fun finishRun() {
        busy.set(false)
        progress.visibility = View.GONE
        if (::input.isInitialized) input.isEnabled = true
        runButton.isEnabled = activeTool?.filename?.endsWith(".disabled") == false
    }

    private fun saveResult() {
        if (lastOutput.isEmpty()) return
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "quick-tools-result.txt")
        }, requestSave)
    }

    @Deprecated("Activity result callback retained for minSdk compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestPickFiles && resultCode == RESULT_OK) {
            addPickedFiles(data)
            return
        }
        if (requestCode == requestSave && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(lastOutput.toByteArray(Charsets.UTF_8)) }
                status.text = "تم حفظ النتيجة."
                Toast.makeText(this, "تم حفظ الملف", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { status.text = "تعذر حفظ الملف: " + e.message }
        }
    }

    override fun onDestroy() {
        activeTransfers.toList().forEach { it.close() }
        activeTransfers.clear()
        client.close()
        super.onDestroy()
    }

    private fun spinner(items: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@QuickToolsActivity, android.R.layout.simple_spinner_dropdown_item, items)
    }
    private fun actionButton(title: String, action: () -> Unit) = Button(this).apply { text = title; setOnClickListener { action() } }
    private fun label(value: String, size: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(if (bold) 0xFF172033.toInt() else 0xFF64748B.toInt())
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun top(value: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(value) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val INSTALL_VERSION = 7
        private const val MAX_UPLOAD_BYTES = 22 * 1024 * 1024
    }
}
