package com.tombad8900.termuxtoolbox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

internal data class TerminalSessionInfo(
    val id: String,
    val persistentName: String,
    val cwd: String,
    val label: String,
    val captureEnabled: Boolean
)

internal interface TerminalSessionListener {
    fun onTerminalOutput(sessionId: String, data: String)
    fun onTerminalExit(info: TerminalSessionInfo, exitCode: Int)
    fun onTerminalError(message: String)
}

/**
 * Owns PTY sockets and command capture independently of TerminalActivity.
 * The Activity is a replaceable UI client; unbinding never closes a session.
 */
class TerminalKeepAliveService : Service() {
    inner class LocalBinder : Binder() {
        fun service(): TerminalKeepAliveService = this@TerminalKeepAliveService
    }

    private data class OwnedSession(
        val info: TerminalSessionInfo,
        val pty: TermuxPtySession,
        val capture: TerminalCommandCapture?
    )

    private val binder = LocalBinder()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newFixedThreadPool(2)
    private val sessions = ConcurrentHashMap<String, OwnedSession>()
    @Volatile private var listener: TerminalSessionListener? = null
    @Volatile private var endpoint: TermuxBridgeEndpoint? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    internal fun setListener(value: TerminalSessionListener?) {
        listener = value
    }

    internal fun setBridgeEndpoint(value: TermuxBridgeEndpoint) {
        endpoint = value
    }

    internal fun bridgeEndpoint(): TermuxBridgeEndpoint? = endpoint

    internal fun sessionSnapshot(): List<TerminalSessionInfo> =
        sessions.values.map { it.info }.sortedBy { it.label }

    internal fun hasSessions(): Boolean = sessions.isNotEmpty()

    internal fun openSession(
        bridge: TermuxBridgeEndpoint,
        cwd: String,
        persistentName: String,
        label: String,
        restoreOnly: Boolean,
        callback: (TerminalSessionInfo?, String?) -> Unit
    ) {
        endpoint = bridge
        ioExecutor.execute {
            try {
                val pty = TermuxPtySession.open(
                    endpoint = bridge,
                    cwd = cwd,
                    persistentName = persistentName,
                    restoreOnly = restoreOnly,
                    onOutput = { id, data -> listener?.onTerminalOutput(id, data) },
                    onCapture = { id, data ->
                        sessions[id]?.capture?.let { capture ->
                            runCatching {
                                capture.accept(Base64.decode(data, Base64.DEFAULT))
                            }.onFailure { error ->
                                Log.e("TBX_CAPTURE", "Service capture failed for $id", error)
                            }
                        }
                    },
                    onExit = { id, code ->
                        mainHandler.post {
                            val owned = sessions.remove(id) ?: return@post
                            owned.capture?.dispose()
                            listener?.onTerminalExit(owned.info, code)
                        }
                    },
                    onError = { message ->
                        mainHandler.post { listener?.onTerminalError(message.take(220)) }
                    }
                )
                val info = TerminalSessionInfo(
                    id = pty.sessionId,
                    persistentName = persistentName,
                    cwd = cwd,
                    label = label,
                    captureEnabled = pty.captureEnabled
                )
                val capture = if (pty.captureEnabled) {
                    TerminalCommandCapture(File(cacheDir, "terminal-command-${pty.sessionId}.txt"))
                } else null
                sessions[pty.sessionId] = OwnedSession(info, pty, capture)
                pty.startReader()
                mainHandler.post { callback(info, null) }
            } catch (error: Exception) {
                val message = if (restoreOnly) "تعذرت استعادة الجلسة المحفوظة" else "تعذر إنشاء جلسة الطرفية"
                mainHandler.post {
                    callback(null, message + ": " +
                        (error.message ?: error.javaClass.simpleName).take(220))
                }
            }
        }
    }

    internal fun sendInput(sessionId: String, base64Data: String) {
        val owned = sessions[sessionId] ?: return
        if (base64Data.length <= 90000) {
            runCatching { Base64.decode(base64Data, Base64.DEFAULT) }
                .onSuccess { owned.capture?.noteInput(it) }
                .onFailure { Log.e("TBX_CAPTURE", "Input capture decode failed for $sessionId", it) }
        }
        owned.pty.sendInput(base64Data)
    }

    internal fun resize(sessionId: String, rows: Int, cols: Int) {
        sessions[sessionId]?.pty?.resize(rows, cols)
    }

    internal fun readLatestOutput(sessionId: String): String? =
        sessions[sessionId]?.capture?.readLatestText()

    internal fun destroyPersistentSession(
        persistentName: String,
        callback: (Boolean, String?) -> Unit
    ) {
        val bridge = endpoint
        if (bridge == null) {
            callback(false, "بيانات اتصال خدمة الطرفية غير متاحة")
            return
        }
        ioExecutor.execute {
            val result = runCatching {
                TermuxPtySession.destroyPersistent(bridge, persistentName)
            }
            mainHandler.post {
                if (result.isSuccess && result.getOrDefault(false)) {
                    val owned = sessions.values.firstOrNull {
                        it.info.persistentName == persistentName
                    }
                    if (owned != null) {
                        sessions.remove(owned.info.id)
                        owned.pty.close()
                        owned.capture?.dispose()
                    }
                    callback(true, null)
                } else {
                    callback(false, result.exceptionOrNull()?.message ?: "لم يؤكد الخادم حذف الجلسة")
                }
            }
        }
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        listener = null
        sessions.values.forEach {
            it.pty.close()
            it.capture?.dispose()
        }
        sessions.clear()
        ioExecutor.shutdownNow()
        stopForeground(true)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "استمرار الطرفية",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إشعار يوضح أن جلسات الطرفية التفاعلية نشطة"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, TerminalActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Termux Toolbox — الطرفية نشطة")
            .setContentText("جلسات Termux محفوظة في خدمة الخلفية")
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setContentIntent(openApp)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "terminal_keep_alive"
        private const val NOTIFICATION_ID = 4107
    }
}
