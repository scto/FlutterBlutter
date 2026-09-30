package com.flutterblutter.ui.result

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flutterblutter.container
import com.flutterblutter.core.common.exportFileToUri
import com.flutterblutter.core.model.TaskId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ResultViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    private val _exportMsg = MutableStateFlow<String?>(null)
    val exportMsg: StateFlow<String?> = _exportMsg.asStateFlow()
    private val _logExportMsg = MutableStateFlow<String?>(null)
    val logExportMsg: StateFlow<String?> = _logExportMsg.asStateFlow()

    fun task(taskId: TaskId) = c.taskStore.observe(taskId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Stream-copy the private ZIP to the user-chosen SAF target, then remove the
     * completed task's private artifacts. A cancelled or failed export keeps all
     * task files intact so it can be retried.
     */
    fun export(taskId: TaskId, target: Uri, onExported: () -> Unit) {
        viewModelScope.launch {
            _exportMsg.value = "导出中…"
            val task = c.taskStore.observe(taskId).first { it != null }
            val zipFile = task?.zipPath?.let { File(it) }
            if (zipFile == null || !zipFile.exists()) {
                _exportMsg.value = "导出失败：结果文件不存在"; return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                exportFileToUri(getApplication(), zipFile, target)
            }
            if (!ok) {
                _exportMsg.value = "导出失败"
                return@launch
            }

            val removed = withContext(Dispatchers.IO) {
                c.taskDirectoryManager.delete(taskId)
            }
            if (removed) {
                c.taskStore.update(taskId) {
                    it.copy(
                        zipPath = null,
                        lastLogLine = "结果已导出，已清理本机任务文件",
                    )
                }
                _exportMsg.value = "已导出，已清理本机任务文件"
                onExported()
            } else {
                _exportMsg.value = "已导出，但本机任务文件清理失败"
            }
        }
    }

    fun exportResult(taskId: TaskId): String? = _exportMsg.value

    fun exportLog(taskId: TaskId, target: Uri) {
        viewModelScope.launch {
            _logExportMsg.value = "正在导出日志..."
            val ok = withContext(Dispatchers.IO) {
                exportFileToUri(getApplication(), c.taskDirectoryManager.logFile(taskId), target)
            }
            _logExportMsg.value = if (ok) "日志已导出" else "日志导出失败"
        }
    }
}
