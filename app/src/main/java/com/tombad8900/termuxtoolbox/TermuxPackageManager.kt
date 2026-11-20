package com.tombad8900.termuxtoolbox

/** Safe argv-based interface to Termux's pkg utility. No user text is evaluated by a shell. */
class TermuxPackageManager(private val client: TermuxCommandClient) {
    fun listInstalled(callback: (TermuxCommandResult) -> Unit): Int = run(
        listOf("list-installed"), "عرض الحزم المثبتة", 120_000L, callback
    )

    fun search(query: String, callback: (TermuxCommandResult) -> Unit): Int {
        val value = query.trim()
        if (value.isEmpty() || value.length > 80 || !value.matches(Regex("[A-Za-z0-9][A-Za-z0-9+_.-]*"))) {
            return invalid("اكتب كلمة بحث من الحروف والأرقام والرموز المسموحة فقط", callback)
        }
        return run(listOf("search", value), "البحث عن حزمة: $value", 90_000L, callback)
    }

    fun install(packageName: String, callback: (TermuxCommandResult) -> Unit): Int {
        val name = normalizePackage(packageName) ?: return invalid("اسم الحزمة غير صالح", callback)
        return run(listOf("install", "-y", name), "تثبيت $name", 600_000L, callback)
    }

    fun remove(packageName: String, callback: (TermuxCommandResult) -> Unit): Int {
        val name = normalizePackage(packageName) ?: return invalid("اسم الحزمة غير صالح", callback)
        return run(listOf("uninstall", "-y", name), "حذف $name", 600_000L, callback)
    }

    fun update(callback: (TermuxCommandResult) -> Unit): Int = run(
        listOf("update"), "تحديث قوائم الحزم", 600_000L, callback
    )

    fun upgrade(callback: (TermuxCommandResult) -> Unit): Int = run(
        listOf("upgrade", "-y"), "ترقية جميع الحزم", 600_000L, callback
    )

    fun details(packageName: String, callback: (TermuxCommandResult) -> Unit): Int {
        val name = normalizePackage(packageName) ?: return invalid("اسم الحزمة غير صالح", callback)
        return run(listOf("show", name), "تفاصيل الحزمة: $name", 90_000L, callback)
    }

    private fun normalizePackage(value: String): String? {
        val name = value.trim()
        return name.takeIf {
            it.length in 1..100 && it.matches(Regex("[A-Za-z0-9][A-Za-z0-9+_.-]*"))
        }
    }

    private fun run(
        args: List<String>, label: String, timeout: Long,
        callback: (TermuxCommandResult) -> Unit
    ): Int = client.execute(
        TermuxCommand(
            executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/pkg",
            arguments = args,
            workingDirectory = TermuxCommand.TERMUX_HOME,
            commandLabel = label,
            timeoutMs = timeout
        ), callback
    )

    private fun invalid(message: String, callback: (TermuxCommandResult) -> Unit): Int {
        callback(
            TermuxCommandResult(
                requestId = 0,
                state = TermuxCommandState.INVALID_REQUEST,
                errorMessage = message
            )
        )
        return 0
    }
}
