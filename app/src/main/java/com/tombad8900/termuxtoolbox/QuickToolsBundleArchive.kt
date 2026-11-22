package com.tombad8900.termuxtoolbox

import android.content.Context
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Builds the signed-by-manifest Quick Tools bundle directly from APK assets. */
object QuickToolsBundleArchive {
    private val entries = listOf(
        "quicktools/manifest.json" to "manifest.json",
        "quicktools/quicktools.py" to "quicktools.py",
        "quicktools/iptv_checker.py" to "iptv_checker.py",
        "quicktools/link_checker.py" to "link_checker.py",
        "quicktools/format_converter.py" to "format_converter.py",
        "quicktools/list_cleaner.py" to "list_cleaner.py",
        "quicktools/tool_manager.py" to "tool_manager.py"
    )

    fun build(context: Context): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (assetPath, entryName) ->
                zip.putNextEntry(ZipEntry(entryName))
                context.assets.open(assetPath).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
