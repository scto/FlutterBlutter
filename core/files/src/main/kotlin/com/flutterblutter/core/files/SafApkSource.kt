package com.flutterblutter.core.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

/**
 * Bridges SAF URIs into the app's private working directory (document §7.2 / §7.3).
 *
 * SAF single-APK URIs are validated by extension AND ZIP magic — never by MIME
 * alone (§7.2). Directory scans run on Dispatchers.IO with a file-count cap and
 * can be aborted (§7.3). The native layer never receives a content:// URI (§7.3):
 * content is always copied into a private file first.
 */
class SafApkSource(private val context: Context) {

    /**
     * Resolve a single-APK content URI to a private file, validating it's a ZIP/APK.
     * @return the private file, or null if validation failed.
     */
    fun copyApkUriToPrivate(uri: Uri, destDir: File, suggestedName: String? = null): File? {
        val name = (suggestedName ?: queryDisplayName(uri) ?: "input.apk").apkSafeName()
        if (!name.endsWith(".apk", ignoreCase = true) && !name.endsWith(".zip", ignoreCase = true)) {
            return null
        }
        if (!destDir.exists()) destDir.mkdirs()
        val dest = File(destDir, name)
        var magicOk = false
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out ->
                val header = ByteArray(4)
                val read = input.read(header)
                // ZIP local-file-header magic: 50 4B 03 04 (and empty/spanned variants)
                magicOk = read >= 4 &&
                    header[0] == 0x50.toByte() && header[1] == 0x4b.toByte() &&
                    (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte())
                if (!magicOk) return null
                out.write(header, 0, read)
                input.copyTo(out)
            }
        } ?: return null
        return if (magicOk) dest else null
    }

    /**
     * Copy bytes from a content URI into [dest]. Used for arbitrary SAF streams.
     */
    fun copyTo(uri: Uri, dest: File): Boolean = runCatching {
        dest.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out) }
        } ?: return false
        true
    }.getOrDefault(false)

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()

    private fun String.apkSafeName(): String = trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
}
