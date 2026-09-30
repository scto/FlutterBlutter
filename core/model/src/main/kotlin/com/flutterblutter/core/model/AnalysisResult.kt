package com.flutterblutter.core.model

/**
 * Aggregated analysis task record (mirrors the document §12 fields).
 * This is the in-memory domain model; [com.flutterblutter.core.database] persists it.
 */
data class AnalysisTask(
    val id: TaskId,
    val state: TaskState,
    val inputType: InputType,
    val inputDisplayName: String,
    val sourceUri: String?,
    val packageName: String?,
    val versionName: String?,
    val dartVersion: String?,
    val engineVersion: String?,
    val createdAt: Long,
    val startedAt: Long?,
    val finishedAt: Long?,
    val workDir: String,
    val zipPath: String?,
    val errorCode: AnalysisErrorCode?,
    val errorMessage: String?,
    val lastLogLine: String?,
)

/**
 * Result code returned by the analysis engine (document §9.2 C ABI mirror).
 */
enum class AnalysisResultCode { OK, CANCELLED, UNSUPPORTED_VERSION, INVALID_INPUT, IO_ERROR, INTERNAL_ERROR }

/**
 * Outcome of an engine run.
 */
data class AnalysisResult(
    val code: AnalysisResultCode,
    val message: String? = null,
)

/**
 * Summary shown on the Result screen (§14 ResultSummary).
 */
data class ResultSummary(
    val taskId: TaskId,
    val dartVersion: String?,
    val engineVersion: String,
    val outputFiles: List<String>,
    val zipPath: String?,
    val isStub: Boolean,
)
