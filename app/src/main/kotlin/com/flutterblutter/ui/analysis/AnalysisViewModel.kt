package com.flutterblutter.ui.analysis

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flutterblutter.analysis.AnalysisService
import com.flutterblutter.container
import com.flutterblutter.core.common.exportFileToUri
import com.flutterblutter.core.model.TaskId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

class AnalysisViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()
    private val _logExportResult = MutableStateFlow<String?>(null)
    val logExportResult: StateFlow<String?> = _logExportResult.asStateFlow()

    /** Tracks the active log-polling job so re-entry cancels the previous one (item #11). */
    private var logJob: Job? = null

    /** Live task state from the store (drives the screen). */
    fun taskState(taskId: TaskId) = c.taskStore.observe(taskId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun start(taskId: TaskId) {
        AnalysisService.start(getApplication(), taskId)
    }

    fun cancel(taskId: TaskId) {
        AnalysisService.cancel(getApplication(), taskId)
    }

    fun retry(taskId: TaskId) {
        viewModelScope.launch {
            c.taskStore.update(taskId) {
                it.copy(
                    state = com.flutterblutter.core.model.TaskState.CREATED,
                    finishedAt = null,
                    errorCode = null,
                    errorMessage = null,
                    lastLogLine = "准备重试",
                )
            }
            AnalysisService.start(getApplication(), taskId)
        }
    }

    fun exportLog(taskId: TaskId, target: Uri) {
        viewModelScope.launch {
            _logExportResult.value = "正在导出日志..."
            val source = c.taskDirectoryManager.logFile(taskId)
            val exported = withContext(Dispatchers.IO) {
                exportFileToUri(getApplication(), source, target)
            }
            _logExportResult.value = if (exported) "日志已导出" else "日志导出失败"
        }
    }

    /**
     * Tail the task log file for a live view (used when re-entering mid-run).
     * Keeps a single polling job; switching tasks cancels the previous one (item #11).
     *
     * Reads incrementally from the last byte offset instead of re-reading the whole file
     * every tick. The blutter engine build emits thousands of lines, so a per-tick full
     * `readLines()` was the dominant CPU/IO cost on this screen. When the file shrinks
     * (retry truncates the log) we reset and reseed from the tail.
     */
    fun observeTaskLog(taskId: TaskId) {
        logJob?.cancel()
        logJob = viewModelScope.launch {
            val file = c.taskDirectoryManager.logFile(taskId)
            val cap = com.flutterblutter.core.common.AppConstants.UI_LOG_LINE_CAP
            var offset = 0L
            // Seed the initial view from the existing tail so re-entering mid-run shows history.
            if (file.isFile) {
                val seed = runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
                _logs.value = if (seed.size > cap) seed.takeLast(cap) else seed
                offset = file.length()
            }
            while (isActive) {
                if (file.isFile) {
                    val length = file.length()
                    when {
                        // File truncated (e.g. retry) -> reseed from the new tail.
                        length < offset -> {
                            val seed = runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
                            _logs.value = if (seed.size > cap) seed.takeLast(cap) else seed
                            offset = length
                        }
                        length > offset -> {
                            val appended = runCatching { readAppendedLines(file, offset) }
                            if (appended.isSuccess) {
                                val (newLines, newOffset) = appended.getOrThrow()
                                if (newLines.isNotEmpty()) {
                                    val combined = _logs.value + newLines
                                    _logs.value = if (combined.size > cap) combined.takeLast(cap) else combined
                                }
                                offset = newOffset
                            }
                        }
                    }
                }
                // Incremental reads are cheap, so poll a bit faster for a more "live" feel.
                delay(250)
            }
        }
    }

    /**
     * Reads whole lines appended after [startOffset], returning the parsed lines and the
     * new byte offset to resume from on the next poll.
     *
     * Bytes are decoded as UTF-8: the log file mixes English build output with Chinese
     * summary lines, so a per-byte Latin-1 decode would corrupt multibyte CJK characters.
     * If the writer is mid-line (no trailing newline) we still surface the partial line,
     * but rewind the offset to the last newline so it is re-read fully next tick — this
     * avoids duplicating a half-finished line and keeps multibyte tails intact.
     */
    private fun readAppendedLines(file: File, startOffset: Long): Pair<List<String>, Long> {
        val bytes = RandomAccessFile(file, "r").use { raf ->
            raf.seek(startOffset)
            val remaining = (raf.length() - startOffset).toInt()
            if (remaining <= 0) return emptyList<String>() to startOffset
            ByteArray(remaining).also { buf -> raf.readFully(buf) }
        }
        // Advance the offset to the end of the last complete line; any bytes after the
        // final newline (an incomplete line in progress) are dropped here and retried.
        val lastNewline = bytes.lastIndexOf('\n'.code.toByte())
        val consumed = if (lastNewline >= 0) lastNewline + 1 else 0
        val text = String(bytes, 0, consumed, Charsets.UTF_8)
        val result = if (text.isEmpty()) emptyList() else text.split('\n').filter { it.isNotEmpty() }
        return result to (startOffset + consumed)
    }
}
