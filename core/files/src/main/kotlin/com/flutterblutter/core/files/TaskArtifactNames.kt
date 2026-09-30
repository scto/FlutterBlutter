package com.flutterblutter.core.files

import com.flutterblutter.core.model.AnalysisTask
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stable, user-facing names for result and diagnostic exports. */
object TaskArtifactNames {
    fun baseName(task: AnalysisTask): String {
        val identity = task.packageName
            ?: task.inputDisplayName.substringBeforeLast('.', task.inputDisplayName)
        val safeIdentity = identity.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
            .ifBlank { "blutter" }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(task.createdAt))
        return "${safeIdentity}_$timestamp"
    }

    fun zipName(task: AnalysisTask): String = "${baseName(task)}.zip"

    fun logName(task: AnalysisTask): String = "${baseName(task)}.log"
}
