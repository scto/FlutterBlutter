package com.flutterblutter.core.database

import com.flutterblutter.core.model.AnalysisErrorCode
import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.InputType
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState

/**
 * Persisted task record (document §12 fields).
 *
 * Maps to/from [AnalysisTask]. Storage is JSON files in filesDir (no Room — see
 * build note). Only summaries are persisted; full logs live in the task log file.
 */
data class TaskRecord(
    val id: String,
    val state: String,
    val inputType: String,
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
    val errorCode: String?,
    val errorMessage: String?,
    val lastLogLine: String?,
)

fun AnalysisTask.toRecord(): TaskRecord = TaskRecord(
    id = id.toString(),
    state = state.name,
    inputType = inputType.name,
    inputDisplayName = inputDisplayName,
    sourceUri = sourceUri,
    packageName = packageName,
    versionName = versionName,
    dartVersion = dartVersion,
    engineVersion = engineVersion,
    createdAt = createdAt,
    startedAt = startedAt,
    finishedAt = finishedAt,
    workDir = workDir,
    zipPath = zipPath,
    errorCode = errorCode?.code,
    errorMessage = errorMessage,
    lastLogLine = lastLogLine,
)

fun TaskRecord.toDomain(): AnalysisTask = AnalysisTask(
    id = TaskId.fromString(id),
    state = runCatching { TaskState.valueOf(state) }.getOrDefault(TaskState.CREATED),
    inputType = runCatching { InputType.valueOf(inputType) }.getOrDefault(InputType.APK_URI),
    inputDisplayName = inputDisplayName,
    sourceUri = sourceUri,
    packageName = packageName,
    versionName = versionName,
    dartVersion = dartVersion,
    engineVersion = engineVersion,
    createdAt = createdAt,
    startedAt = startedAt,
    finishedAt = finishedAt,
    workDir = workDir,
    zipPath = zipPath,
    errorCode = errorCode?.let { AnalysisErrorCode.fromCode(it) },
    errorMessage = errorMessage,
    lastLogLine = lastLogLine,
)
