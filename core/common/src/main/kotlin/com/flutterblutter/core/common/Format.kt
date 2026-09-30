package com.flutterblutter.core.common

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * Format a byte count into a compact human-readable size with a binary unit (item #8).
 * Supports B / KB / MB / GB.
 */
fun formatFileSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.2f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/**
 * Stream-copy a local file to a SAF target Uri (item #9).
 *
 * @return true on success, false if the target could not be opened or copying failed.
 * @throws IOException only for the source read; target write failures return false.
 */
fun exportFileToUri(context: Context, source: File, target: Uri): Boolean {
    if (!source.isFile) return false
    return runCatching {
        context.contentResolver.openOutputStream(target)?.use { out ->
            source.inputStream().use { it.copyTo(out) }
        } ?: return false
        true
    }.getOrDefault(false)
}
