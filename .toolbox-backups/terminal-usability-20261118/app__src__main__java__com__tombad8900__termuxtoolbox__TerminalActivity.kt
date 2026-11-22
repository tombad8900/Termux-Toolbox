package com.tombad8900.termuxtoolbox

import android.app.Activity
import android.app.AlertDialog
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class TerminalActivity : Activity() {
    private lateinit var commandClient: TermuxCommandClient
    private lateinit var localBridgeClient: TermuxLocalBridgeClient
    private lateinit var terminalWeb: WebView
    private lateinit var statusView: TextView
    private lateinit var tabs: LinearLayout
    private val sessions = ConcurrentHashMap<String, TermuxPtySession>()
    private val sessionNames = LinkedHashMap<String, String>()
    private val ioExecutor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var endpoint: TermuxBridgeEndpoint? = null
    private var activeSessionId: String? = null
    private var pageReady = false
    private var bridgeStarting = false
    private var openingSessions = 0
    private val queuedDirectories = mutableListOf<String>()
    private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.rgb(11, 18, 32)
        window.navigationBarColor = Color.rgb(11, 18, 32)
        commandClient = TermuxCommandClient(this)
        localBridgeClient = TermuxLocalBridgeClient(this, commandClient)
        buildTerminalUi()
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
        header.addView(controlButton("إغلاق") { closeActiveSession() })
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
        tools.addView(controlButton("Tab") { sendTextToActive("\t") })
        tools.addView(controlButton("Esc") { sendTextToActive("\u001b") })
        tools.addView(controlButton("↑") { sendTextToActive("\u001b[A") })
        tools.addView(controlButton("↓") { sendTextToActive("\u001b[B") })
        tools.addView(controlButton("Ctrl+D") { sendTextToActive("\u0004") })
        toolsScroll.addView(tools)
        root.addView(toolsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(43)
        ))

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
                    createSession(TermuxCommand.TERMUX_HOME)
                }
            }
            loadUrl("file:///android_asset/terminal/index.html")
        }
        root.addView(terminalWeb, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun createSession(cwd: String) {
        if (destroyed || !pageReady) return
        if (sessions.size + openingSessions >= 4) {
            showStatus("وصلت إلى الحد الأقصى: أربع جلسات طرفية.")
            return
        }
        openingSessions++
        val currentEndpoint = endpoint
        if (currentEndpoint != null) {
            openPty(currentEndpoint, cwd)
            return
        }
        queuedDirectories.add(cwd)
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
            val pending = queuedDirectories.toList()
            queuedDirectories.clear()
            pending.forEach { openPty(readyEndpoint, it) }
        }
    }

    private fun openPty(bridge: TermuxBridgeEndpoint, cwd: String) {
        ioExecutor.execute {
            try {
                val session = TermuxPtySession.open(
                    endpoint = bridge,
                    cwd = cwd,
                    onOutput = { id, data ->
                        mainHandler.post {
                            if (!destroyed && pageReady && sessions.containsKey(id)) {
                                terminalWeb.evaluateJavascript(
                                    "window.ToolboxTerminal.write('" + id + "','" + data + "')", null
                                )
                            }
                        }
                    },
                    onExit = { id, code ->
                        mainHandler.post {
                            if (!destroyed) {
                                showStatus((sessionNames[id] ?: "الجلسة") + " انتهت برمز خروج " + code)
                            }
                        }
                    },
                    onError = { message ->
                        mainHandler.post { if (!destroyed) showStatus(message.take(220)) }
                    }
                )
                mainHandler.post {
                    openingSessions = (openingSessions - 1).coerceAtLeast(0)
                    if (destroyed || isFinishing) {
                        session.close()
                        return@post
                    }
                    val label = "جلسة " + (sessionNames.size + 1)
                    sessions[session.sessionId] = session
                    sessionNames[session.sessionId] = label
                    terminalWeb.evaluateJavascript(
                        "window.ToolboxTerminal.createSession('" + session.sessionId + "')", null
                    )
                    session.startReader()
                    activateSession(session.sessionId)
                    showStatus(label + " متصلة — " + cwd)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    openingSessions = (openingSessions - 1).coerceAtLeast(0)
                    if (!destroyed) showStatus("تعذر إنشاء جلسة الطرفية: " +
                        (e.message ?: e.javaClass.simpleName).take(220))
                }
            }
        }
    }

    private fun activateSession(id: String) {
        if (!sessions.containsKey(id)) return
        activeSessionId = id
        terminalWeb.evaluateJavascript("window.ToolboxTerminal.activate('" + id + "')", null)
        renderTabs()
    }

    private fun renderTabs() {
        if (!::tabs.isInitialized) return
        tabs.removeAllViews()
        sessionNames.forEach { (id, label) ->
            tabs.addView(controlButton(if (id == activeSessionId) "● " + label else label) {
                activateSession(id)
            })
        }
    }

    private fun requestNewSession() {
        if (sessions.size + openingSessions >= 4) {
            showStatus("لا يمكن فتح أكثر من أربع جلسات.")
            return
        }
        val input = EditText(this).apply {
            setSingleLine(true)
            setText(TermuxCommand.TERMUX_HOME)
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle("مجلد بدء الجلسة")
            .setMessage("اكتب مسار مجلد موجود داخل Termux، أو اترك المسار الافتراضي.")
            .setView(input)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("إنشاء") { _, _ ->
                val cwd = input.text.toString().trim()
                if (cwd.isBlank() || !cwd.startsWith("/") || cwd.contains('\u0000')) {
                    showStatus("اكتب مسارًا مطلقًا صالحًا.")
                } else createSession(cwd)
            }.show()
    }

    private fun closeActiveSession() {
        val id = activeSessionId ?: run {
            showStatus("لا توجد جلسة مفتوحة لإغلاقها.")
            return
        }
        sessions.remove(id)?.close()
        sessionNames.remove(id)
        terminalWeb.evaluateJavascript("window.ToolboxTerminal.removeSession('" + id + "')", null)
        activeSessionId = sessionNames.keys.lastOrNull()
        if (activeSessionId != null) activateSession(activeSessionId!!)
        else {
            renderTabs()
            showStatus("أُغلقت الجلسة. افتح جلسة جديدة للمتابعة.")
        }
    }

    private fun sendTextToActive(value: String) {
        val id = activeSessionId ?: return
        terminalWeb.evaluateJavascript(
            "window.ToolboxTerminal.sendText(" + JSONObject.quote(id) + "," +
                JSONObject.quote(value) + ")", null
        )
    }

    private fun showStatus(message: String) {
        if (::statusView.isInitialized) statusView.text = message
    }

    private inner class NativeTerminalBridge {
        @JavascriptInterface
        fun sendInput(sessionId: String, base64Data: String) {
            sessions[sessionId]?.sendInput(base64Data)
        }
        @JavascriptInterface
        fun onResize(sessionId: String, rows: Int, cols: Int) {
            sessions[sessionId]?.resize(rows, cols)
        }
    }

    private fun controlButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.rgb(226, 232, 240))
        setOnClickListener { action() }
        minimumHeight = dp(36)
        minHeight = dp(36)
        setPadding(dp(8), 0, dp(8), 0)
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
        if (::terminalWeb.isInitialized) terminalWeb.onResume()
    }
    override fun onPause() {
        if (::terminalWeb.isInitialized) terminalWeb.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        destroyed = true
        sessions.values.forEach { it.close() }
        sessions.clear()
        ioExecutor.shutdownNow()
        if (::commandClient.isInitialized) commandClient.close()
        if (::terminalWeb.isInitialized) {
            terminalWeb.removeJavascriptInterface("NativeTerminal")
            terminalWeb.stopLoading()
            terminalWeb.destroy()
        }
        super.onDestroy()
    }
}
