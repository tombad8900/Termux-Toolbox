package com.tombad8900.termuxtoolbox

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The single gateway for commands sent to Termux.
 *
 * Arguments are delivered as an argv array. Callers must not concatenate
 * untrusted input into a shell expression (for example, bash -c text).
 */
data class TermuxCommand(
    val executablePath: String,
    val arguments: List<String> = emptyList(),
    val workingDirectory: String = TERMUX_HOME,
    val commandLabel: String = "Termux Toolbox",
    val timeoutMs: Long = 20_000L
) {
    companion object {
        const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
    }
}

enum class TermuxCommandState {
    SUCCESS,
    COMMAND_FAILED,
    TERMUX_NOT_INSTALLED,
    PERMISSION_DENIED,
    EXTERNAL_COMMANDS_DISABLED,
    SERVICE_UNAVAILABLE,
    RECEIVER_UNAVAILABLE,
    TIMEOUT,
    TERMUX_ERROR,
    INVALID_REQUEST,
    CLIENT_CLOSED
}

data class TermuxCommandResult(
    val requestId: Int,
    val state: TermuxCommandState,
    val stdout: String = "",
    val stderr: String = "",
    val exitCode: Int = -1,
    val termuxErrorCode: Int = -1,
    val errorMessage: String = ""
) {
    val isSuccess: Boolean
        get() = state == TermuxCommandState.SUCCESS
}

data class TermuxReadiness(
    val termuxInstalled: Boolean,
    val runCommandPermissionGranted: Boolean
)

class TermuxCommandClient(context: Context) {
    private data class PendingRequest(
        val callback: (TermuxCommandResult) -> Unit,
        val timeoutTask: Runnable
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nextRequestId = AtomicInteger((System.currentTimeMillis() % Int.MAX_VALUE).toInt())
    private val pending = ConcurrentHashMap<Int, PendingRequest>()
    @Volatile private var closed = false
    private var receiverRegistered = false

    private val resultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val requestId = intent.getIntExtra("requestId", -1)
            if (requestId < 0) return

            val request = pending.remove(requestId) ?: return
            mainHandler.removeCallbacks(request.timeoutTask)

            val stdout = intent.getStringExtra("stdout").orEmpty()
            val stderr = intent.getStringExtra("stderr").orEmpty()
            val exitCode = intent.getIntExtra("exitCode", -1)
            val errorCode = intent.getIntExtra("termuxErrorCode", -1)
            val errorMessage = intent.getStringExtra("errmsg").orEmpty()
            val combinedErrors = (errorMessage + "\n" + stderr).lowercase()

            val state = when {
                combinedErrors.contains("allow-external-apps") ||
                    combinedErrors.contains("external app") ->
                    TermuxCommandState.EXTERNAL_COMMANDS_DISABLED
                errorMessage.isNotBlank() || (errorCode != -1 && errorCode != 0) ->
                    TermuxCommandState.TERMUX_ERROR
                exitCode == 0 -> TermuxCommandState.SUCCESS
                else -> TermuxCommandState.COMMAND_FAILED
            }

            deliver(request.callback, TermuxCommandResult(
                requestId = requestId,
                state = state,
                stdout = stdout,
                stderr = stderr,
                exitCode = exitCode,
                termuxErrorCode = errorCode,
                errorMessage = errorMessage
            ))
        }
    }

    init {
        val filter = IntentFilter(TermuxResultReceiver.ACTION_RESULT)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                appContext.registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(resultReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }
    }

    fun inspectReadiness(): TermuxReadiness {
        val installed = try {
            appContext.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }
        val permissionGranted =
            appContext.checkSelfPermission(RUN_COMMAND_PERMISSION) == PackageManager.PERMISSION_GRANTED
        return TermuxReadiness(installed, permissionGranted)
    }

    /**
     * Starts one Termux command and completes its callback on the main thread.
     * The returned ID correlates the response with this exact request.
     */
    fun execute(command: TermuxCommand, callback: (TermuxCommandResult) -> Unit): Int {
        val requestId = nextRequestId.incrementAndGet()

        if (closed) {
            deliver(callback, TermuxCommandResult(requestId, TermuxCommandState.CLIENT_CLOSED))
            return requestId
        }

        val validationError = validate(command)
        if (validationError != null) {
            deliver(callback, TermuxCommandResult(
                requestId,
                TermuxCommandState.INVALID_REQUEST,
                errorMessage = validationError
            ))
            return requestId
        }

        val readiness = inspectReadiness()
        if (!readiness.termuxInstalled) {
            deliver(callback, TermuxCommandResult(requestId, TermuxCommandState.TERMUX_NOT_INSTALLED))
            return requestId
        }
        if (!readiness.runCommandPermissionGranted) {
            deliver(callback, TermuxCommandResult(requestId, TermuxCommandState.PERMISSION_DENIED))
            return requestId
        }
        if (!receiverRegistered) {
            deliver(callback, TermuxCommandResult(requestId, TermuxCommandState.RECEIVER_UNAVAILABLE))
            return requestId
        }

        val timeoutTask = Runnable {
            val expired = pending.remove(requestId) ?: return@Runnable
            deliver(expired.callback, TermuxCommandResult(
                requestId,
                TermuxCommandState.TIMEOUT,
                errorMessage = "لم تصل استجابة Termux قبل انتهاء المهلة"
            ))
        }
        pending[requestId] = PendingRequest(callback, timeoutTask)
        mainHandler.postDelayed(timeoutTask, command.timeoutMs)

        val callbackIntent = Intent(appContext, TermuxResultReceiver::class.java)
            .putExtra("requestId", requestId)
        val callbackPendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestId,
            callbackIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE
        )

        val serviceIntent = Intent(ACTION_RUN_COMMAND)
            .setComponent(ComponentName(TERMUX_PACKAGE, TERMUX_RUN_COMMAND_SERVICE))
            .putExtra(EXTRA_RUN_COMMAND_PATH, command.executablePath)
            .putExtra(EXTRA_RUN_COMMAND_ARGUMENTS, command.arguments.toTypedArray())
            .putExtra(EXTRA_RUN_COMMAND_WORKDIR, command.workingDirectory)
            .putExtra(EXTRA_RUN_COMMAND_BACKGROUND, true)
            .putExtra(EXTRA_RUN_COMMAND_LABEL, command.commandLabel)
            .putExtra(EXTRA_RUN_COMMAND_PENDING_INTENT, callbackPendingIntent)

        try {
            val started = appContext.startService(serviceIntent)
            if (started == null) {
                finishImmediately(requestId, TermuxCommandState.SERVICE_UNAVAILABLE,
                    "لم يتمكن Android من تشغيل خدمة RUN_COMMAND")
            }
        } catch (_: SecurityException) {
            finishImmediately(requestId, TermuxCommandState.PERMISSION_DENIED,
                "رفض Android تشغيل خدمة Termux؛ راجع إذن RUN_COMMAND")
        } catch (e: IllegalStateException) {
            finishImmediately(requestId, TermuxCommandState.SERVICE_UNAVAILABLE,
                e.message ?: "تعذر تشغيل خدمة Termux")
        } catch (e: Exception) {
            finishImmediately(requestId, TermuxCommandState.SERVICE_UNAVAILABLE,
                e.message ?: "حدث خطأ أثناء الاتصال بـ Termux")
        }

        return requestId
    }

    private fun validate(command: TermuxCommand): String? {
        val prefix = TermuxCommand.TERMUX_PREFIX + "/"
        if (!command.executablePath.startsWith(prefix) ||
            command.executablePath.split('/').contains("..")) {
            return "مسار التنفيذ يجب أن يكون داخل مجلد Termux"
        }
        if (!command.workingDirectory.startsWith("/") ||
            command.workingDirectory.split('/').contains("..")) {
            return "مسار العمل غير صالح"
        }
        if (command.arguments.size > 128 ||
            command.arguments.any { it.contains('\u0000') || it.length > 8192 }) {
            return "وسائط الأمر غير صالحة أو طويلة جدًا"
        }
        if (command.commandLabel.length > 128) return "اسم العملية طويل جدًا"
        if (command.timeoutMs !in 1_000L..600_000L) return "المهلة يجب أن تكون بين ثانية و10 دقائق"
        return null
    }

    private fun finishImmediately(requestId: Int, state: TermuxCommandState, message: String) {
        val request = pending.remove(requestId) ?: return
        mainHandler.removeCallbacks(request.timeoutTask)
        deliver(request.callback, TermuxCommandResult(
            requestId = requestId,
            state = state,
            errorMessage = message
        ))
    }

    private fun deliver(callback: (TermuxCommandResult) -> Unit, result: TermuxCommandResult) {
        val action = Runnable {
            try {
                callback(result)
            } catch (_: Exception) {
                // A screen callback must not crash the command gateway.
            }
        }
        if (Looper.myLooper() == mainHandler.looper) action.run() else mainHandler.post(action)
    }

    fun close() {
        if (closed) return
        closed = true
        if (receiverRegistered) {
            try {
                appContext.unregisterReceiver(resultReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        val outstanding = pending.keys.toList()
        outstanding.forEach { requestId ->
            val request = pending.remove(requestId) ?: return@forEach
            mainHandler.removeCallbacks(request.timeoutTask)
            deliver(request.callback, TermuxCommandResult(
                requestId,
                TermuxCommandState.CLIENT_CLOSED
            ))
        }
    }

    companion object {
        private const val TERMUX_PACKAGE = "com.termux"
        private const val TERMUX_RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        private const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
        private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        private const val EXTRA_RUN_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        private const val EXTRA_RUN_COMMAND_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        private const val EXTRA_RUN_COMMAND_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        private const val EXTRA_RUN_COMMAND_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        private const val EXTRA_RUN_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
        private const val EXTRA_RUN_COMMAND_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
    }
}
