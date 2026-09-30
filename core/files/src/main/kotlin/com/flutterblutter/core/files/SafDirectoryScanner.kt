package com.flutterblutter.core.files

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.flutterblutter.core.common.AppConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Scans a SAF directory tree for APKs (document §7.3).
 *
 * Runs on Dispatchers.IO, observes a file-count cap, and is cooperative-cancel safe
 * (aborts via coroutine cancellation). Repeated access should call
 * `takePersistableUriPermission` (handled by the caller).
 */
class SafDirectoryScanner(private val context: Context) {

    data class FoundApk(val documentUri: Uri, val displayName: String, val sizeBytes: Long)

    /** Scan the current layer (non-recursive) of [treeUri] for .apk/.zip files. */
    suspend fun scanTopLevel(treeUri: Uri): List<FoundApk> = withContext(Dispatchers.IO) {
        val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val result = mutableListOf<FoundApk>()
        for (doc in tree.listFiles()) {
            coroutineContext.ensureActive()
            if (result.size >= AppConstants.SAF_DIRECTORY_SCAN_CAP) break
            val name = doc.name ?: continue
            if (!name.endsWith(".apk", ignoreCase = true) && !name.endsWith(".zip", ignoreCase = true)) continue
            result.add(FoundApk(doc.uri, name, doc.length()))
        }
        result
    }
}
