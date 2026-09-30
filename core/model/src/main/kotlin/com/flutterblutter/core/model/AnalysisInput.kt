package com.flutterblutter.core.model

import java.util.UUID

/**
 * Task identifier. Wraps a UUID so it carries type safety across layers.
 */
@JvmInline
value class TaskId(val value: UUID) {
    override fun toString(): String = value.toString()
    companion object {
        fun random(): TaskId = TaskId(UUID.randomUUID())
        fun fromString(s: String): TaskId = TaskId(UUID.fromString(s))
    }
}

/**
 * The three supported input sources (document §2.1 / §7).
 *
 * URIs are carried as their string form so this module stays pure Kotlin/JVM;
 * Android layers convert to/from [android.net.Uri] at the boundary. All inputs are
 * normalized into a task's private working directory before the engine runs; the
 * native layer never receives a content:// URI directly (§7.3).
 */
sealed interface AnalysisInput {
    /** An already-installed app, resolved via PackageManager (§7.1). */
    data class InstalledApp(val packageName: String) : AnalysisInput

    /** A single APK picked via SAF OpenDocument (§7.2). */
    data class ApkUri(val uriString: String) : AnalysisInput

    /** An APK found inside a user-selected directory tree (§7.3). */
    data class DirectoryApk(val treeUriString: String, val documentUriString: String) : AnalysisInput
}

/** How an analysis task was fed its input. Persisted (§12 inputType). */
enum class InputType { INSTALLED_APP, APK_URI, DIRECTORY_APK }
