package com.tombad8900.termuxtoolbox

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class QuickToolsTransfer(val id: String, val uri: Uri)

private object QuickToolsTransfers {
    private class OutputTransfer {
        private val claimed = AtomicBoolean(false)
        private val ready = CountDownLatch(1)
        fun claim() = claimed.compareAndSet(false, true)
        @Volatile var data: ByteArray? = null
        fun complete(value: ByteArray) { data = value; ready.countDown() }
        fun fail() { ready.countDown() }
        fun await(timeoutMs: Long): ByteArray? = try {
            if (ready.await(timeoutMs, TimeUnit.MILLISECONDS)) data else null
        } catch (_: InterruptedException) { Thread.currentThread().interrupt(); null }
    }
    private val inputs = ConcurrentHashMap<String, ByteArray>()
    private val outputs = ConcurrentHashMap<String, OutputTransfer>()
    private val bundles = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private fun newId() = UUID.randomUUID().toString().replace("-", "")

    fun bundle(context: Context): QuickToolsTransfer {
        val id = newId()
        bundles.add(id)
        val uri = Uri.parse("content://${QuickToolsBundleProvider.AUTHORITY}/bundle/$id")
        context.grantUriPermission("com.termux", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return QuickToolsTransfer(id, uri)
    }
    fun input(context: Context, data: ByteArray): QuickToolsTransfer {
        val id = newId()
        inputs[id] = data
        val uri = Uri.parse("content://${QuickToolsBundleProvider.AUTHORITY}/input/$id")
        context.grantUriPermission("com.termux", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return QuickToolsTransfer(id, uri)
    }
    fun output(context: Context): QuickToolsTransfer {
        val id = newId()
        outputs[id] = OutputTransfer()
        val uri = Uri.parse("content://${QuickToolsBundleProvider.AUTHORITY}/output/$id")
        context.grantUriPermission("com.termux", uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return QuickToolsTransfer(id, uri)
    }
    fun await(id: String, timeoutMs: Long) = outputs[id]?.await(timeoutMs)
    fun removeBundle(id: String) { bundles.remove(id) }
    fun removeInput(id: String) { inputs.remove(id) }
    fun removeOutput(id: String) { outputs.remove(id) }

    fun open(provider: QuickToolsBundleProvider, uri: Uri, mode: String): ParcelFileDescriptor {
        val parts = uri.pathSegments
        if (parts.size != 2 || !parts[1].matches(Regex("[a-f0-9]{32}"))) throw FileNotFoundException("Invalid transfer")
        val id = parts[1]
        return when (parts[0]) {
            "bundle" -> {
                if (mode != "r" || !bundles.remove(id)) throw FileNotFoundException("Bundle expired")
                val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
                Thread({
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { raw ->
                        ZipOutputStream(raw).use { zip ->
                            addAsset(provider, zip, "quicktools/manifest.json", "manifest.json")
                            addAsset(provider, zip, "quicktools/quicktools.py", "quicktools.py")
                            addAsset(provider, zip, "quicktools/iptv_checker.py", "iptv_checker.py")
                            addAsset(provider, zip, "quicktools/link_checker.py", "link_checker.py")
                            addAsset(provider, zip, "quicktools/format_converter.py", "format_converter.py")
                            addAsset(provider, zip, "quicktools/list_cleaner.py", "list_cleaner.py")
                            addAsset(provider, zip, "quicktools/tool_manager.py", "tool_manager.py")
                        }
                    }
                }, "quicktools-bundle").start()
                readEnd
            }
            "input" -> {
                if (mode != "r") throw FileNotFoundException("Read only")
                val data = inputs.remove(id) ?: throw FileNotFoundException("Input expired")
                val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
                Thread({
                    try { ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { it.write(data) } }
                    finally { inputs.remove(id) }
                }, "quicktools-input").start()
                readEnd
            }
            "output" -> {
                if (mode != "w") throw FileNotFoundException("Write only")
                val future = outputs[id] ?: throw FileNotFoundException("Output expired")
                if (!future.claim()) throw FileNotFoundException("Output already opened")
                val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
                Thread({
                    try {
                        val buffer = ByteArrayOutputStream()
                        ParcelFileDescriptor.AutoCloseInputStream(readEnd).use { it.copyTo(buffer) }
                        future.complete(buffer.toByteArray())
                    } catch (error: Exception) { future.fail() }
                }, "quicktools-output").start()
                writeEnd
            }
            else -> throw FileNotFoundException("Unknown transfer")
        }
    }

    private fun addAsset(provider: QuickToolsBundleProvider, zip: ZipOutputStream, asset: String, entry: String) {
        zip.putNextEntry(ZipEntry(entry))
        provider.openAsset(asset).use { it.copyTo(zip) }
        zip.closeEntry()
    }
}

class QuickToolsBundleProvider : ContentProvider() {
    fun openAsset(path: String) = requireNotNull(context).assets.open(path)
    override fun onCreate() = true
    override fun getType(uri: Uri) = if (uri.pathSegments.firstOrNull() == "bundle") "application/zip" else "application/octet-stream"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun openFile(uri: Uri, mode: String) = QuickToolsTransfers.open(this, uri, mode)

    companion object {
        const val AUTHORITY = "com.tombad8900.termuxtoolbox.quicktools.provider"
        fun createBundle(context: Context) = QuickToolsTransfers.bundle(context)
        fun createInput(context: Context, data: ByteArray) = QuickToolsTransfers.input(context, data)
        fun createOutput(context: Context) = QuickToolsTransfers.output(context)
        fun awaitOutput(id: String, timeoutMs: Long = 15_000) = QuickToolsTransfers.await(id, timeoutMs)
        fun removeBundle(id: String) = QuickToolsTransfers.removeBundle(id)
        fun removeInput(id: String) = QuickToolsTransfers.removeInput(id)
        fun removeOutput(id: String) = QuickToolsTransfers.removeOutput(id)
        fun revoke(context: Context, uri: Uri, flags: Int) { try { context.revokeUriPermission(uri, flags) } catch (_: Exception) { } }
    }
}
