package com.flutterblutter.core.files

import android.content.Context
import com.flutterblutter.core.common.AppConstants
import com.flutterblutter.core.model.TaskId
import java.io.File

/**
 * Owns the per-task isolated directory layout (document §11):
 *
 * files/tasks/{uuid}/
 * ├── input/         (libflutter.so, libapp.so)
 * ├── output/        (asm/, objs.txt, pp.txt, blutter_frida.js, report.json)
 * ├── logs/task.log
 * ├── report.json
 * └── result.zip(.part)
 */
class TaskDirectoryManager(private val context: Context) {

    private val root: File
        get() = File(context.filesDir, AppConstants.TASKS_DIR).apply { if (!exists()) mkdirs() }

    fun taskRoot(id: TaskId): File = File(root, id.value.toString())

    fun inputDir(id: TaskId): File = File(taskRoot(id), AppConstants.INPUT_DIR)
    fun outputDir(id: TaskId): File = File(taskRoot(id), AppConstants.OUTPUT_DIR)
    fun logsDir(id: TaskId): File = File(taskRoot(id), AppConstants.LOGS_DIR)
    fun logFile(id: TaskId): File = File(logsDir(id), AppConstants.LOG_FILE)
    fun reportFile(id: TaskId): File = File(taskRoot(id), AppConstants.REPORT_FILE)
    fun requestFile(id: TaskId): File = File(taskRoot(id), "request.json")
    fun sourceApkFile(id: TaskId): File = File(taskRoot(id), "source.apk")
    fun zipPartFile(id: TaskId): File = File(taskRoot(id), AppConstants.ZIP_PART_FILE)
    fun zipFile(id: TaskId): File = File(taskRoot(id), AppConstants.ZIP_FILE)

    /** Create the full per-task layout. Idempotent. */
    fun create(id: TaskId): File = taskRoot(id).apply {
        inputDir(id).mkdirs()
        outputDir(id).mkdirs()
        logsDir(id).mkdirs()
    }

    /** Best-effort delete of the whole task directory. */
    fun delete(id: TaskId): Boolean = taskRoot(id).deleteRecursively()

    /** List existing task ids (by directory presence). */
    fun listTaskIds(): List<TaskId> = root.listFiles { f -> f.isDirectory }?.mapNotNull { f ->
        runCatching { TaskId.fromString(f.name) }.getOrNull()
    } ?: emptyList()
}
