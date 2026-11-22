package com.tombad8900.termuxtoolbox
import android.content.res.ColorStateList

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class TerminalActivity : Activity() {
    private lateinit var commandClient: TermuxCommandClient
    private lateinit var transientSessionStore: TransientTerminalSessionStore
    private lateinit var localBridgeClient: TermuxLocalBridgeClient
    private lateinit var terminalWeb: WebView
    private lateinit var statusView: TextView
    private lateinit var tabs: LinearLayout
    private val sessions = ConcurrentHashMap<String, Boolean>()
    private val renderedOutputSequences = ConcurrentHashMap<String, Long>()
    private var terminalService: TerminalKeepAliveService? = null
    private var serviceBound = false
    private var startupHandled = false
    private val captureEnabledSessions = ConcurrentHashMap<String, Boolean>()
    private val sessionNames = LinkedHashMap<String, String>()

    private data class SavedTerminalSession(
        val name: String,
        val cwd: String,
        val label: String
    )

    private data class PendingTerminalSession(
        val cwd: String,
        val persistentName: String,
        val label: String
    )

    private val sessionPersistentNames = LinkedHashMap<String, String>()
    private val sessionDirectories = LinkedHashMap<String, String>()
    private val ioExecutor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var endpoint: TermuxBridgeEndpoint? = null
    private var activeSessionId: String? = null
    private var nanoSessionId: String? = null
    private var nanoSavePending: Boolean = false
    private lateinit var nanoSaveButton: Button
    private lateinit var nanoConfirmSaveButton: Button
    private lateinit var nanoExitButton: Button
    private lateinit var nanoHideButton: Button
    private lateinit var nanoToolsScroll: HorizontalScrollView
    private lateinit var nanoShowButton: Button
    private var nanoToolsVisible: Boolean = false
    private var pageReady = false
    private var restoreStarted = false
    private var bridgeStarting = false
    private var openingSessions = 0
    private val queuedDirectories = mutableListOf<PendingTerminalSession>()
    private var destroyed = false
    private var keepAliveRequested = false

    private val terminalSessionListener = object : TerminalSessionListener {
        override fun onTerminalOutput(sessionId: String, data: String, sequence: Long) {
            mainHandler.post {
                if (!destroyed && pageReady && sessions.containsKey(sessionId)) {
                    val lastRendered = renderedOutputSequences[sessionId] ?: 0L
                    if (sequence <= lastRendered) return@post
                    renderedOutputSequences[sessionId] = sequence
                    terminalWeb.evaluateJavascript(
                        "window.ToolboxTerminal.write(" +
                            JSONObject.quote(sessionId) + "," +
                            JSONObject.quote(data) + ")", null
                    )
                }
            }
        }

        override fun onTerminalExit(info: TerminalSessionInfo, exitCode: Int) {
            if (destroyed) return
            sessions.remove(info.id)
            sessionNames.remove(info.id)
            sessionPersistentNames.remove(info.id)
            sessionDirectories.remove(info.id)
            captureEnabledSessions.remove(info.id)
            renderedOutputSequences.remove(info.id)
            removeSavedSession(info.persistentName)
            transientSessionStore.remove(info.persistentName)
            terminalWeb.evaluateJavascript(
                "window.ToolboxTerminal.removeSession(" +
                    JSONObject.quote(info.id) + ")", null
            )
            if (nanoSessionId == info.id) {
                nanoSessionId = null
                nanoSavePending = false
            }
            if (activeSessionId == info.id) {
                activeSessionId = sessionNames.keys.lastOrNull()
                val next = activeSessionId
                if (next != null) activateSession(next) else {
                    renderTabs()
                    updateNanoControls()
                }
            } else {
                renderTabs()
                updateNanoControls()
            }
            showStatus(info.label + " انتهت برمز خروج " + exitCode)
        }

        override fun onTerminalError(message: String) {
            if (!destroyed) showStatus(message.take(220))
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val host = (binder as? TerminalKeepAliveService.LocalBinder)?.service()
            terminalService = host
            host?.setListener(terminalSessionListener)
            endpoint = host?.bridgeEndpoint()
            initializeTerminalWhenReady()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            terminalService?.setListener(null)
            terminalService = null
            serviceBound = false
            if (!destroyed) showStatus("انقطع اتصال واجهة التطبيق بخدمة الجلسات.")
        }
    }

    private fun initializeTerminalWhenReady() {
        if (destroyed || !pageReady || startupHandled) return
        val host = terminalService ?: return
        startupHandled = true
        val existing = host.sessionSnapshot()
        if (existing.isEmpty()) {
            recoverOrCreateTransientSessions()
            return
        }
        existing.forEach { info ->
            sessions[info.id] = true
            sessionNames[info.id] = info.label
            sessionPersistentNames[info.id] = info.persistentName
            sessionDirectories[info.id] = info.cwd
            captureEnabledSessions[info.id] = info.captureEnabled
            terminalWeb.evaluateJavascript(
                "window.ToolboxTerminal.createSession(" +
                    JSONObject.quote(info.id) + ")", null
            )
            restoreTerminalOutput(info.id)
        }
        val active = existing.first()
        activateSession(active.id)
        showStatus("تم الاتصال بـ " + existing.size + " جلسة قائمة دون إعادة إنشائها.")
    }

    private fun restoreTerminalOutput(sessionId: String) {
        val snapshot = terminalService?.outputSnapshot(sessionId) ?: return
        renderedOutputSequences[sessionId] = snapshot.sequence
        if (snapshot.base64.isNotEmpty()) {
            terminalWeb.evaluateJavascript(
                "window.ToolboxTerminal.write(" +
                    JSONObject.quote(sessionId) + "," +
                    JSONObject.quote(snapshot.base64) + ")", null
            )
        }
    }

    private fun recoverOrCreateTransientSessions() {
        val recorded = transientSessionStore.read()
        if (recorded.isEmpty()) {
            createSession(TermuxCommand.TERMUX_HOME)
            return
        }
        showStatus("جارٍ فحص الجلسات المؤقتة السابقة...")
        localBridgeClient.startAndGetEndpoint { ready, error ->
            if (destroyed) return@startAndGetEndpoint
            if (ready == null) {
                showStatus("تعذر فحص الجلسات السابقة؛ يمكنك إنشاء جلسة جديدة. " + (error ?: "").take(140))
                createSession(TermuxCommand.TERMUX_HOME)
                return@startAndGetEndpoint
            }
            endpoint = ready
            ioExecutor.execute {
                val result = runCatching { TermuxPtySession.listOwnedPersistentSessions(ready) }
                mainHandler.post {
                    if (destroyed) return@post
                    val owned = result.getOrNull()
                    if (owned == null) {
                        showStatus("تعذر التحقق من ملكية الجلسات السابقة؛ لم يتم لمس أي جلسة.")
                        createSession(TermuxCommand.TERMUX_HOME)
                        return@post
                    }
                    val explicitlySaved = readSavedSessions().map { it.name }.toSet()
                    val verified = recorded.filterNot {
                        explicitlySaved.contains(it.persistentName)
                    }.mapNotNull { saved ->
                        val match = owned.firstOrNull {
                            it.name == saved.persistentName
                        } ?: return@mapNotNull null
                        saved.copy(cwd = match.cwd)
                    }.take(4)
                    if (verified.isEmpty()) {
                        createSession(TermuxCommand.TERMUX_HOME)
                        return@post
                    }
                    showTransientRecoveryPrompt(ready, verified)
                }
            }
        }
    }

    private fun showTransientRecoveryPrompt(bridge: TermuxBridgeEndpoint, candidates: List<TransientTerminalSession>) {
        if (destroyed || isFinishing) return
        val details = candidates.joinToString("\n") { "• " + it.label + " — " + it.cwd }
        AlertDialog.Builder(this)
            .setTitle("عُثر على جلسات طرفية سابقة")
            .setMessage("تحقق التطبيق من وجود ${candidates.size} جلسة مؤقتة يملكها Toolbox. " +
                "يمكنك إعادة ربطها دون إنشاء Shell بديلة.\n\n" + details)
            .setPositiveButton("استعادة الجلسات") { _, _ ->
                candidates.forEach { item ->
                    if (sessions.size + openingSessions >= 4) return@forEach
                    openingSessions++
                    openPty(bridge, item.cwd, item.persistentName, restoreOnly = true, savedLabel = item.label)
                }
            }
            .setNeutralButton("جلسة جديدة") { _, _ -> createSession(TermuxCommand.TERMUX_HOME) }
            .setNegativeButton("لاحقًا", null)
            .show()
    }

    companion object {
        private const val REQUEST_POST_NOTIFICATIONS = 4108
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.rgb(11, 18, 32)
        window.navigationBarColor = Color.rgb(11, 18, 32)
        commandClient = TermuxCommandClient(this)
        localBridgeClient = TermuxLocalBridgeClient(this, commandClient)
        transientSessionStore = TransientTerminalSessionStore(this)
        requestNotificationPermissionAndStartService()
        buildTerminalUi()
    }


    private fun requestNotificationPermissionAndStartService() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS
            )
            return
        }
        startTerminalKeepAlive()
    }

    @Deprecated("Deprecated in Android API; retained for minSdk compatibility")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_POST_NOTIFICATIONS) {
            // The foreground service still needs to start if permission is denied.
            // Android may keep its notification out of the notification drawer.
            startTerminalKeepAlive()
        }
    }

    private fun startTerminalKeepAlive() {
        val intent = Intent(this, TerminalKeepAliveService::class.java)
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            keepAliveRequested = true
            if (!serviceBound) {
                serviceBound = bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            }
        } catch (e: Exception) {
            keepAliveRequested = false
            Log.e("TBX_KEEPALIVE", "Could not start terminal foreground service", e)
        }
    }

    private fun buildTerminalUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.rgb(11, 18, 32))
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "الطرفية التفاعلية"
            textSize = 19f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(46), 1f))
        header.addView(controlButton("جلسة جديدة") { requestNewSession() })
        header.addView(controlButton("الجلسات المحفوظة") { requestSavedSessions() })
        header.addView(controlButton("حذف الجلسة") { closeActiveSession() })
        root.addView(header, fullWidth())

        statusView = TextView(this).apply {
            text = "جارٍ تجهيز الطرفية..."
            textSize = 12f
            setTextColor(Color.rgb(148, 163, 184))
            setPadding(dp(6), dp(3), dp(6), dp(5))
        }
        root.addView(statusView, fullWidth())

        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabScroll.addView(tabs)
        root.addView(tabScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
        ))

        val toolsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tools.addView(controlButton("Ctrl+C") { sendTextToActive("\u0003") })
        tools.addView(controlButton("نسخ المخرجات") { copyActiveTerminalBuffer() })
        tools.addView(controlButton("فتح Nano") { openNanoDialog() })
        toolsScroll.addView(tools)
        root.addView(toolsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))

        // Nano-only controls: keep them out of the normal terminal UI.
        nanoToolsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            visibility = View.GONE
        }
        val nanoTools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nanoSaveButton = controlButton("حفظ (Ctrl+O)") { saveNanoFile() }
        nanoConfirmSaveButton = controlButton("تأكيد الحفظ") { confirmNanoSave() }
        nanoExitButton = controlButton("خروج (Ctrl+X)") { exitNano() }
        val nanoYesButton = controlButton("نعم، احفظ واخرج") { sendTextToActive("y\r") }
        val nanoNoButton = controlButton("لا، اخرج دون حفظ") { sendTextToActive("n") }
        val nanoFinishButton = controlButton("إنهاء وضع Nano") { finishNanoMode() }
        nanoHideButton = controlButton("إخفاء الأدوات") { hideNanoTools() }
        nanoTools.addView(nanoSaveButton)
        nanoTools.addView(nanoConfirmSaveButton)
        nanoTools.addView(nanoExitButton)
        nanoTools.addView(nanoYesButton)
        nanoTools.addView(nanoNoButton)
        nanoTools.addView(nanoFinishButton)
        nanoTools.addView(nanoHideButton)
        nanoToolsScroll.addView(nanoTools)
        root.addView(nanoToolsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))
        nanoShowButton = controlButton("إظهار أدوات Nano") { showNanoTools() }.apply {
            visibility = View.GONE
        }
        root.addView(nanoShowButton, fullWidth())

        terminalWeb = WebView(this).apply {
            setBackgroundColor(Color.rgb(11, 18, 32))
            isFocusable = true
            isFocusableInTouchMode = true
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.blockNetworkLoads = true
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            addJavascriptInterface(NativeTerminalBridge(), "NativeTerminal")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    return request?.url?.toString() != "file:///android_asset/terminal/index.html"
                }
                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    return url != "file:///android_asset/terminal/index.html"
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != "file:///android_asset/terminal/index.html" || pageReady) return
                    pageReady = true
                    terminalWeb.evaluateJavascript(
                        "window.ToolboxTerminal && window.ToolboxTerminal.ready()", null
                    )
                    initializeTerminalWhenReady()
                }
            }
            loadUrl("file:///android_asset/terminal/index.html")
        }
        root.addView(terminalWeb, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun savedSessionsPrefs() =
        getSharedPreferences("terminal_sessions", Context.MODE_PRIVATE)

    private fun readSavedSessions(): List<SavedTerminalSession> {
        return try {
            val array = org.json.JSONArray(
                savedSessionsPrefs().getString("sessions", "[]") ?: "[]"
            )
            val result = mutableListOf<SavedTerminalSession>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name")
                val cwd = item.optString("cwd")
                val label = item.optString("label")
                if (name.matches(Regex("tbx_[A-Za-z0-9_-]{1,44}")) &&
                    cwd.startsWith("/") && label.isNotBlank()
                ) {
                    result.add(SavedTerminalSession(name, cwd, label))
                }
            }
            result.distinctBy { it.name }.take(50)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSessionMetadata(name: String, cwd: String, label: String): Boolean {
        val all = readSavedSessions().filterNot { it.name == name }.toMutableList()
        all.add(SavedTerminalSession(name, cwd, label))
        val array = org.json.JSONArray()
        all.take(50).forEach {
            array.put(
                JSONObject()
                    .put("name", it.name)
                    .put("cwd", it.cwd)
                    .put("label", it.label)
            )
        }
        return savedSessionsPrefs().edit().putString("sessions", array.toString()).commit()
    }

    private fun removeSavedSession(name: String): Boolean {
        val array = org.json.JSONArray()
        readSavedSessions().filterNot { it.name == name }.forEach {
            array.put(
                JSONObject()
                    .put("name", it.name)
                    .put("cwd", it.cwd)
                    .put("label", it.label)
            )
        }
        return savedSessionsPrefs().edit().putString("sessions", array.toString()).commit()
    }

    private fun restoreSavedSession(item: SavedTerminalSession) {
        if (destroyed || !pageReady) return
        val opened = sessionPersistentNames.entries.firstOrNull { it.value == item.name }?.key
        if (opened != null) {
            activateSession(opened)
            showStatus(item.label + " مفتوحة بالفعل.")
            return
        }
        if (sessions.size + openingSessions >= 4) {
            showStatus("أغلق جلسة مفتوحة أولاً؛ الحد الأقصى أربع جلسات متزامنة.")
            return
        }
        openingSessions++
        showStatus("جارٍ فتح الجلسة المحفوظة: " + item.label)
        val open: (TermuxBridgeEndpoint) -> Unit = { ready ->
            endpoint = ready
            openPty(ready, item.cwd, item.name, restoreOnly = true, savedLabel = item.label)
        }
        val current = endpoint
        if (current != null) open(current) else {
            localBridgeClient.startAndGetEndpoint { ready, error ->
                if (destroyed) {
                    openingSessions = (openingSessions - 1).coerceAtLeast(0)
                    return@startAndGetEndpoint
                }
                if (ready == null) {
                    openingSessions = (openingSessions - 1).coerceAtLeast(0)
                    showStatus(error ?: "تعذر تشغيل خدمة الطرفية.")
                } else open(ready)
            }
        }
    }

    private fun createSession(cwd: String, requestedLabel: String? = null) {
        if (destroyed || !pageReady) return
        if (sessions.size + openingSessions >= 4) {
            showStatus("وصلت إلى الحد الأقصى: أربع جلسات طرفية.")
            return
        }

        val pending = PendingTerminalSession(
            cwd = cwd,
            persistentName = "tbx_" + java.util.UUID.randomUUID().toString().replace("-", ""),
            label = requestedLabel?.trim()?.take(40)
                ?.takeIf { it.isNotBlank() }
                ?: ("جلسة " + (sessionNames.size + openingSessions + 1))
        )
        val recorded = runCatching {
            transientSessionStore.put(TransientTerminalSession(
                pending.persistentName, pending.cwd, pending.label, System.currentTimeMillis()
            ))
        }.getOrDefault(false)
        if (!recorded) {
            showStatus("تعذر تسجيل الجلسة للتعافي (قد تكون السعة أربع جلسات ممتلئة)؛ لم تُنشأ جلسة جديدة.")
            return
        }
        openingSessions++

        val currentEndpoint = endpoint
        if (currentEndpoint != null) {
            openPty(currentEndpoint, pending.cwd, pending.persistentName, savedLabel = pending.label)
            return
        }

        queuedDirectories.add(pending)
        if (bridgeStarting) return

        bridgeStarting = true
        showStatus("جارٍ تشغيل خدمة الطرفية والتحقق من الاتصال...")
        localBridgeClient.startAndGetEndpoint { readyEndpoint, error ->
            bridgeStarting = false
            if (destroyed) return@startAndGetEndpoint

            if (readyEndpoint == null) {
                val failedCount = queuedDirectories.size
                queuedDirectories.clear()
                openingSessions = (openingSessions - failedCount).coerceAtLeast(0)
                showStatus(error ?: "تعذر الاتصال بخدمة الطرفية.")
                return@startAndGetEndpoint
            }

            endpoint = readyEndpoint
            val pendingSessions = queuedDirectories.toList()
            queuedDirectories.clear()
            pendingSessions.forEach {
                openPty(readyEndpoint, it.cwd, it.persistentName, savedLabel = it.label)
            }
        }
    }

    private fun openPty(
        bridge: TermuxBridgeEndpoint,
        cwd: String,
        persistentName: String,
        restoreOnly: Boolean = false,
        savedLabel: String? = null
    ) {
        val host = terminalService
        if (host == null) {
            openingSessions = (openingSessions - 1).coerceAtLeast(0)
            showStatus("خدمة إدارة الجلسات غير متاحة حاليًا.")
            return
        }
        val label = savedLabel ?: ("جلسة " + (sessionNames.size + 1))
        host.openSession(
            bridge = bridge,
            cwd = cwd,
            persistentName = persistentName,
            label = label,
            restoreOnly = restoreOnly
        ) { info, error ->
            openingSessions = (openingSessions - 1).coerceAtLeast(0)
            if (destroyed || isFinishing) return@openSession
            if (info == null) {
                showStatus(error ?: "تعذر فتح جلسة الطرفية.")
                return@openSession
            }
            sessions[info.id] = true
            captureEnabledSessions[info.id] = info.captureEnabled
            sessionNames[info.id] = info.label
            sessionPersistentNames[info.id] = info.persistentName
            sessionDirectories[info.id] = info.cwd
            terminalWeb.evaluateJavascript(
                "window.ToolboxTerminal.createSession(" +
                    JSONObject.quote(info.id) + ")", null
            )
            restoreTerminalOutput(info.id)
            activateSession(info.id)
            showStatus(info.label + (if (restoreOnly) " استُعيدت" else " متصلة") + " — " + cwd)
        }
    }

    private fun activateSession(id: String) {
        if (!sessions.containsKey(id)) return
        activeSessionId = id
        terminalWeb.evaluateJavascript("window.ToolboxTerminal.activate('" + id + "')", null)
        renderTabs()
        updateNanoControls()
        updateNanoVisibility()
    }

    private fun updateNanoVisibility() {
        if (!::nanoToolsScroll.isInitialized || !::nanoShowButton.isInitialized) return
        val belongsToActive = nanoSessionId != null && nanoSessionId == activeSessionId
        nanoToolsScroll.visibility = if (belongsToActive && nanoToolsVisible) View.VISIBLE else View.GONE
        nanoShowButton.visibility = if (belongsToActive && !nanoToolsVisible) View.VISIBLE else View.GONE
    }

    private fun renderTabs() {
        if (!::tabs.isInitialized) return
        tabs.removeAllViews()

        val savedOrder = readSavedSessions()
            .mapIndexed { index, item -> item.name to index }
            .toMap()

        val orderedSessions = sessionNames.entries.sortedBy { entry ->
            savedOrder[sessionPersistentNames[entry.key]] ?: Int.MAX_VALUE
        }

        orderedSessions.forEach { (id, label) ->
            tabs.addView(controlButton(if (id == activeSessionId) "● " + label else label) {
                activateSession(id)
            })
        }
    }

    private fun requestNewSession() {
        val nameInput = android.widget.EditText(this).apply {
            hint = "اسم اختياري — مثال: جلسة العمل"
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(40))
        }

        AlertDialog.Builder(this)
            .setTitle("اسم الجلسة (اختياري)")
            .setView(nameInput)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("إنشاء") { _, _ ->
                val label = nameInput.text.toString().trim().takeIf { it.isNotBlank() }
                createSession(TermuxCommand.TERMUX_HOME, label)
            }
            .show()
    }

    private fun requestSavedSessions() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val nameInput = EditText(this).apply {
            hint = "اسم الجلسة لحفظها (اختياري)"
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(40))
        }
        panel.addView(TextView(this).apply {
            text = "حفظ الجلسة الحالية"
            textSize = 15f
            setTextColor(Color.WHITE)
        })
        panel.addView(nameInput, fullWidth())
        val saved = readSavedSessions()
        panel.addView(TextView(this).apply {
            text = if (saved.isEmpty()) "لا توجد جلسات محفوظة بعد" else "اختر جلسة لفتحها"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(14), 0, dp(6))
        })
        lateinit var dialog: AlertDialog
        saved.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(controlButton(item.label) {
                dialog.dismiss()
                restoreSavedSession(item)
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(controlButton("إزالة") {
                AlertDialog.Builder(this@TerminalActivity)
                    .setTitle("إزالة الجلسة من القائمة؟")
                    .setMessage("سيُحذف اسمها من قائمة التطبيق فقط، ولن تُنهى جلسة tmux نفسها.")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("إزالة") { _, _ ->
                        val openedId = sessionPersistentNames.entries.firstOrNull {
                            it.value == item.name
                        }?.key
                        val recoveryCwd = openedId?.let { sessionDirectories[it] } ?: item.cwd
                        val recoveryLabel = openedId?.let { sessionNames[it] } ?: item.label
                        val recoveryRecordOk = transientSessionStore.put(
                            TransientTerminalSession(
                                item.name, recoveryCwd, recoveryLabel,
                                System.currentTimeMillis()
                            )
                        )
                        if (!recoveryRecordOk) {
                            showStatus("تعذر تسجيل الجلسة للتعافي؛ بقيت في قائمة الجلسات المحفوظة.")
                            return@setPositiveButton
                        }
                        if (!removeSavedSession(item.name)) {
                            transientSessionStore.remove(item.name)
                            showStatus("تعذر تحديث قائمة الجلسات؛ لم تتغير حالة الجلسة.")
                            return@setPositiveButton
                        }
                        showStatus("أُزيلت من القائمة. جلسة tmux لم تُحذف.")
                        dialog.dismiss()
                    }
                    .show()
            })
            panel.addView(row, fullWidth())
        }
        val scroll = android.widget.ScrollView(this).apply {
            addView(panel)
        }
        dialog = AlertDialog.Builder(this)
            .setTitle("الجلسات المحفوظة")
            .setView(scroll)
            .setNegativeButton("إغلاق", null)
            .setPositiveButton("حفظ الحالية", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val id = activeSessionId
                if (id == null) {
                    showStatus("لا توجد جلسة حالية لحفظها.")
                    return@setOnClickListener
                }
                val persistent = sessionPersistentNames[id]
                val cwd = sessionDirectories[id]
                if (persistent == null || cwd == null) {
                    showStatus("تعذر تحديد بيانات الجلسة الحالية.")
                    return@setOnClickListener
                }
                val label = nameInput.text.toString().trim().take(40)
                    .ifBlank { sessionNames[id] ?: "جلسة محفوظة" }
                if (!saveSessionMetadata(persistent, cwd, label)) {
                    showStatus("تعذر حفظ بيانات الجلسة؛ لم يتغير تصنيفها.")
                    return@setOnClickListener
                }
                transientSessionStore.remove(persistent)
                sessionNames[id] = label
                renderTabs()
                dialog.dismiss()
                showStatus("حُفظت الجلسة باسم: " + label)
            }
        }
        dialog.show()
    }

    private fun closeActiveSession() {
        val id = activeSessionId ?: run {
            showStatus("لا توجد جلسة مفتوحة لحذفها.")
            return
        }
        val persistentName = sessionPersistentNames[id] ?: run {
            showStatus("تعذر تحديد الجلسة المحفوظة.")
            return
        }
        val host = terminalService ?: run {
            showStatus("خدمة إدارة الجلسات غير متصلة.")
            return
        }

        AlertDialog.Builder(this)
            .setTitle("حذف الجلسة نهائيًا؟")
            .setMessage("سيتم إنهاء جلسة tmux وحذف بيانات استعادتها. لا يمكن التراجع عن ذلك.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حذف") { _, _ ->
                showStatus("جارٍ حذف الجلسة...")
                host.destroyPersistentSession(persistentName) { success, error ->
                    if (destroyed) return@destroyPersistentSession
                    if (!success) {
                        showStatus("تعذر حذف الجلسة: " + (error ?: "لم يؤكد الخادم الحذف"))
                        return@destroyPersistentSession
                    }
                    sessions.remove(id)
                    sessionNames.remove(id)
                    sessionPersistentNames.remove(id)
                    sessionDirectories.remove(id)
                    captureEnabledSessions.remove(id)
                    renderedOutputSequences.remove(id)
                    removeSavedSession(persistentName)
                    transientSessionStore.remove(persistentName)
                    if (nanoSessionId == id) {
                        nanoSessionId = null
                        nanoSavePending = false
                    }
                    terminalWeb.evaluateJavascript(
                        "window.ToolboxTerminal.removeSession(" +
                            JSONObject.quote(id) + ")", null
                    )
                    activeSessionId = sessionNames.keys.lastOrNull()
                    val next = activeSessionId
                    if (next != null) activateSession(next) else {
                        renderTabs()
                        updateNanoControls()
                        showStatus("حُذفت الجلسة نهائيًا.")
                    }
                }
            }
            .show()
    }

    private fun sendTextToActive(value: String) {
        val id = activeSessionId ?: return
        sendTextToSession(id, value)
    }

    private fun sendTextToSession(id: String, value: String) {
        if (!sessions.containsKey(id) || !::terminalWeb.isInitialized) return
        terminalWeb.evaluateJavascript(
            "window.ToolboxTerminal.sendText(" + JSONObject.quote(id) + "," +
                JSONObject.quote(value) + ")", null
        )
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun openNanoDialog() {
        val id = activeSessionId ?: run {
            showStatus("افتح جلسة طرفية أولاً.")
            return
        }
        if (nanoSessionId != null) {
            showStatus("هناك محرر Nano مفتوح بالفعل. أغلقه أولاً أو أخفِ أدواته.")
            return
        }
        val input = EditText(this).apply {
            setSingleLine(true)
            textSize = 16f
            hint = "مثال: script.py أو مجلد/ملف.txt"
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle("محرر الملفات — Nano")
            .setMessage("اكتب اسم الملف في مجلد الجلسة، أو اكتب مساره الكامل. سيُفتح الملف الحقيقي داخل Termux.")
            .setView(input)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("فتح المحرر") { _, _ ->
                val target = input.text.toString().trim()
                if (target.isBlank() || target.any { it == '\n' || it == '\r' || it == '\u0000' }) {
                    showStatus("اكتب اسم ملف صالحاً.")
                    return@setPositiveButton
                }
                nanoSessionId = id
                nanoSavePending = false
                nanoToolsVisible = true
                nanoToolsScroll.visibility = View.VISIBLE
                nanoShowButton.visibility = View.GONE
                updateNanoControls()
                val command =
                    "if command -v nano >/dev/null 2>&1; then nano -- " +
                    shellQuote(target) +
                    "; else echo 'Nano is not installed. Run: pkg install nano'; fi\r"
                sendTextToSession(id, command)
                showStatus("جارٍ فتح Nano للملف: " + target)
            }
            .show()
    }

    private fun saveNanoFile() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId) {
            showStatus("ارجع إلى جلسة Nano أولاً.")
            return
        }
        nanoSavePending = true
        sendTextToSession(id, "\u000f")
        updateNanoControls()
        showStatus("لحفظ الملف: اضغط «تأكيد الحفظ» بعد ظهور خانة اسم الملف أسفل Nano.")
    }

    private fun confirmNanoSave() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId || !nanoSavePending) return
        sendTextToSession(id, "\r")
        nanoSavePending = false
        updateNanoControls()
        showStatus("أُرسل تأكيد الحفظ إلى Nano.")
    }

    private fun exitNano() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId) {
            showStatus("ارجع إلى جلسة Nano أولاً.")
            return
        }
        sendTextToSession(id, "\u0018")
        nanoSavePending = false
        updateNanoControls()
        showStatus("أُرسل Ctrl+X. إذا ظهرت مطالبة الحفظ، اختر «نعم، احفظ واخرج» أو «لا، اخرج دون حفظ». بعد العودة إلى موجه الأوامر اضغط «إنهاء وضع Nano».")
    }

    private fun finishNanoMode() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId) {
            showStatus("ارجع إلى جلسة Nano أولاً.")
            return
        }
        nanoSessionId = null
        nanoSavePending = false
        nanoToolsVisible = false
        updateNanoControls()
        showStatus("انتهى وضع Nano. عادت أدوات الطرفية العادية.")
    }

    private fun hideNanoTools() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId) {
            showStatus("ارجع إلى جلسة Nano أولاً.")
            return
        }
        nanoToolsVisible = false
        nanoToolsScroll.visibility = View.GONE
        nanoShowButton.visibility = View.VISIBLE
        showStatus("أُخفي شريط Nano فقط. المحرر والجلسة ما زالا يعملان.")
    }

    private fun showNanoTools() {
        val id = nanoSessionId ?: return
        if (id != activeSessionId) {
            showStatus("ارجع إلى جلسة Nano أولاً.")
            return
        }
        nanoToolsVisible = true
        nanoToolsScroll.visibility = View.VISIBLE
        nanoShowButton.visibility = View.GONE
        updateNanoControls()
    }

    private fun copyActiveTerminalBuffer() {
        val id = activeSessionId ?: run {
            showStatus("لا توجد جلسة لنسخ مخرجاتها.")
            return
        }
        if (!sessions.containsKey(id)) return
        if (captureEnabledSessions[id] == false) {
            showStatus("هذه جلسة قديمة؛ افتح جلسة جديدة لاستخدام نسخ مخرجات الأمر.")
            return
        }
        val host = terminalService ?: run {
            showStatus("خدمة الجلسات غير متاحة.")
            return
        }
        showStatus("جارٍ تجهيز مخرجات الأمر الأخير أو الدفعة متعددة الأسطر...")
        ioExecutor.execute {
            val result = runCatching { host.readLatestOutput(id) }
            mainHandler.post {
                if (destroyed || activeSessionId != id || !sessions.containsKey(id)) return@post
                val text = result.getOrNull()
                if (result.isFailure) {
                    showStatus("تعذر قراءة مخرجات الأمر: " +
                        (result.exceptionOrNull()?.message ?: "خطأ غير معروف"))
                } else if (text.isNullOrBlank()) {
                    showStatus("لا توجد مخرجات ملتقطة للأمر الأخير بعد.")
                } else {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("Termux Toolbox command output", text)
                    )
                    showStatus("تم نسخ مخرجات الأمر الأخير أو الدفعة متعددة الأسطر كاملة.")
                }
            }
        }
    }

    private fun updateNanoControls() {
        if (!::nanoSaveButton.isInitialized ||
            !::nanoConfirmSaveButton.isInitialized ||
            !::nanoExitButton.isInitialized ||
            !::nanoHideButton.isInitialized) return
        val active = nanoSessionId != null && nanoSessionId == activeSessionId
        nanoSaveButton.isEnabled = active
        nanoConfirmSaveButton.isEnabled = active && nanoSavePending
        nanoExitButton.isEnabled = active
        nanoHideButton.isEnabled = active
        nanoShowButton.isEnabled = active
        updateNanoVisibility()
    }

    private fun showStatus(message: String) {
        if (::statusView.isInitialized) statusView.text = message
    }

    private inner class NativeTerminalBridge {
        @JavascriptInterface
        fun copyTerminalText(sessionId: String, text: String) {
            if (text.isBlank() || text.length > 1_000_000) {
                mainHandler.post { showStatus("لا توجد مخرجات قابلة للنسخ أو أن النص كبير جدًا.") }
                return
            }
            mainHandler.post {
                if (destroyed || !sessions.containsKey(sessionId)) return@post
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Termux Toolbox terminal output", text))
                showStatus("تم نسخ سجل الطرفية للجلسة الحالية. يمكنك لصقه الآن.")
            }
        }

        @JavascriptInterface
        fun requestKeyboard() {
            mainHandler.post {
                if (destroyed || !::terminalWeb.isInitialized) return@post
                terminalWeb.requestFocus()
                val inputMethodManager =
                    getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                inputMethodManager.showSoftInput(
                    terminalWeb,
                    InputMethodManager.SHOW_IMPLICIT
                )
            }
        }

        @JavascriptInterface
        fun sendInput(sessionId: String, base64Data: String) {
            terminalService?.sendInput(sessionId, base64Data)
        }
        @JavascriptInterface
        fun onResize(sessionId: String, rows: Int, cols: Int) {
            terminalService?.resize(sessionId, rows, cols)
        }
    }

    private fun controlButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(Color.WHITE, Color.rgb(203, 213, 225))
        ))
        backgroundTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(Color.rgb(37, 99, 235), Color.rgb(51, 65, 85))
        )
        setOnClickListener { action() }
        minimumHeight = dp(48)
        minHeight = dp(48)
        minWidth = dp(58)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        gravity = Gravity.CENTER
    }

    private fun fullWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::terminalWeb.isInitialized) {
            terminalWeb.post {
                terminalWeb.evaluateJavascript("window.ToolboxTerminal.fitAll()", null)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::terminalWeb.isInitialized) {
            terminalWeb.onResume()
            terminalWeb.post {
                if (destroyed || !pageReady) return@post
                terminalWeb.requestFocus()
                val sessionId = activeSessionId
                if (sessionId != null && sessions.containsKey(sessionId)) {
                    terminalWeb.evaluateJavascript(
                        "window.ToolboxTerminal.activate(" + JSONObject.quote(sessionId) + ")",
                        null
                    )
                }
            }
        }
    }
    override fun onPause() {
        if (::terminalWeb.isInitialized) terminalWeb.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        destroyed = true
        terminalService?.setListener(null)
        sessions.clear()
        captureEnabledSessions.clear()
        renderedOutputSequences.clear()
        ioExecutor.shutdownNow()
        if (::commandClient.isInitialized) commandClient.close()
        if (serviceBound) {
            try { unbindService(serviceConnection) } catch (_: Exception) {}
            serviceBound = false
        }
        if (::terminalWeb.isInitialized) {
            terminalWeb.removeJavascriptInterface("NativeTerminal")
            terminalWeb.stopLoading()
            terminalWeb.destroy()
        }
        super.onDestroy()
    }
}
