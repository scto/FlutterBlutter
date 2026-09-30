package com.flutterblutter.ui.analysis

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flutterblutter.core.files.TaskArtifactNames
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState
import com.flutterblutter.engine.jni.TaskRuntimeMetrics
import com.flutterblutter.engine.jni.TaskRuntimeMetricsMonitor
import com.flutterblutter.ui.theme.TerminalPalette
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AnalysisScreen(
    taskIdStr: String,
    onCompleted: (String) -> Unit,
    viewModel: AnalysisViewModel = viewModel(),
) {
    val taskId = TaskId.fromString(taskIdStr)
    val task by viewModel.taskState(taskId).collectAsState()
    val logs by viewModel.logs.collectAsState()
    val progress = remember(logs) { latestPipelineProgress(logs) }
    val activeProgress = progress?.takeIf { task?.state?.isTerminal != true }
    val networkConnected = rememberNetworkConnected()
    val metrics = rememberTaskRuntimeMetrics()
    val createLogDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri -> if (uri != null) viewModel.exportLog(taskId, uri) }

    LaunchedEffect(task?.state) {
        if (task?.state == TaskState.CREATED) viewModel.start(taskId)
    }
    LaunchedEffect(taskIdStr) { viewModel.observeTaskLog(taskId) }
    LaunchedEffect(task?.state) {
        if (task?.state == TaskState.COMPLETED) onCompleted(taskIdStr)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("分析", style = MaterialTheme.typography.titleLarge)
        Text(task?.inputDisplayName ?: taskIdStr, style = MaterialTheme.typography.bodyMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val state = task?.state
            // Cross-fade the status label as the stage/state changes so it never pops.
            Crossfade(
                targetState = activeProgress?.label() ?: state?.displayText ?: "正在加载任务",
                label = "statusLabel",
                modifier = Modifier.weight(1f),
            ) { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            NetworkStatus(connected = networkConnected)
        }

        val state = task?.state
        AnimatedVisibility(
            visible = state != null && !state.isTerminal,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (activeProgress?.fraction != null) {
                // Animate the fraction so the bar glides instead of jumping between updates.
                val animatedFraction by animateFloatAsState(
                    targetValue = activeProgress.fraction,
                    animationSpec = tween(durationMillis = 400),
                    label = "progress",
                )
                LinearProgressIndicator(
                    progress = { animatedFraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        ResourceMonitor(metrics)
        AnimatedVisibility(
            visible = state is TaskState && state != TaskState.COMPLETED && state.isTerminal,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) { state?.let { StateMessage(it) } }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state != null && state.isCancellable) {
                Button(
                    onClick = { viewModel.cancel(taskId) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("取消") }
            }
            if (state == TaskState.FAILED || state == TaskState.INTERRUPTED || state == TaskState.CANCELLED) {
                Button(onClick = { viewModel.retry(taskId) }) { Text("重试") }
            }
            task?.let { currentTask ->
                Button(onClick = { createLogDocument.launch(TaskArtifactNames.logName(currentTask)) }) {
                    Text("导出日志")
                }
            }
        }
        AnimatedVisibility(
            visible = viewModel.logExportResult.collectAsState().value != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            viewModel.logExportResult.collectAsState().value?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        TerminalLogPanel(logs = logs, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun ResourceMonitor(metrics: RuntimeMetrics) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
        Text(
            "任务 CPU ${metrics.task.cpuPercent}%   任务内存 ${metrics.task.memoryMb} MB   系统可用 ${metrics.availableMemoryMb} MB",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun TerminalLogPanel(logs: List<String>, modifier: Modifier = Modifier) {
    val entries = remember(logs) { collapseRepeatedWarnings(logs) }
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size, entries.size) {
        if (entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex)
    }

    Column(
        modifier = modifier
            .background(TerminalPalette.background, MaterialTheme.shapes.medium)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "实时终端日志  |  ${logs.size} 行",
            style = MaterialTheme.typography.labelMedium,
            color = TerminalPalette.header,
            fontFamily = FontFamily.Monospace,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            itemsIndexed(entries, key = { index, entry -> "${entry.line.hashCode()}-$index-${entry.repetitions}" }) { _, entry ->
                TerminalLogLine(entry)
            }
        }
    }
}

@Composable
private fun TerminalLogLine(entry: TerminalLogEntry) {
    val record = parseLogRecord(entry.line)
    val severity = logSeverity(record.message)
    chineseLogSummary(record.message, severity)?.let { summary ->
        Text(
            text = "> $summary",
            style = MaterialTheme.typography.bodySmall,
            color = severity.color(),
            fontFamily = FontFamily.Monospace,
        )
    }
    val repeatSuffix = if (entry.repetitions > 1) "  (重复 ${entry.repetitions} 次)" else ""
    Text(
        text = "[${record.time}] ${record.message}$repeatSuffix",
        style = MaterialTheme.typography.bodySmall,
        color = severity.lineColor(),
        fontFamily = FontFamily.Monospace,
    )
}

private data class TerminalLogEntry(val line: String, val repetitions: Int = 1)

private data class LogRecord(val time: String, val message: String)

private data class PipelineProgress(val displayText: String, val fraction: Float?)

private fun PipelineProgress.label(): String = fraction?.let {
    "$displayText (${(it * 100).roundToInt()}%)"
} ?: displayText

private enum class LogSeverity { NORMAL, WARNING, ERROR }

private fun collapseRepeatedWarnings(logs: List<String>): List<TerminalLogEntry> {
    val collapsed = mutableListOf<TerminalLogEntry>()
    logs.forEach { line ->
        val message = parseLogRecord(line).message
        val previous = collapsed.lastOrNull()
        if (logSeverity(message) == LogSeverity.WARNING && previous != null &&
            parseLogRecord(previous.line).message == message
        ) {
            collapsed[collapsed.lastIndex] = TerminalLogEntry(line, previous.repetitions + 1)
        } else {
            collapsed += TerminalLogEntry(line)
        }
    }
    return collapsed
}

private fun parseLogRecord(line: String): LogRecord {
    val match = EPOCH_LOG.matchEntire(line)
    if (match != null) {
        val time = match.groupValues[1].toLongOrNull()?.let { epoch ->
            SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(epoch))
        } ?: "--:--:--"
        return LogRecord(time, match.groupValues[2])
    }
    val readable = READABLE_LOG.matchEntire(line)
    return if (readable != null) LogRecord(readable.groupValues[1], readable.groupValues[2])
    else LogRecord("--:--:--", line)
}

/** Reads persisted pipeline events, so progress remains visible after backgrounding. */
private fun latestPipelineProgress(logs: List<String>): PipelineProgress? {
    val message = logs.asReversed()
        .asSequence()
        .map { parseLogRecord(it).message }
        .firstOrNull { it.startsWith(PROGRESS_PREFIX) }
        ?: return null
    val body = message.removePrefix(PROGRESS_PREFIX).trim()
    val percent = PROGRESS_PERCENT.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val stage = body.substringBefore(" (").trim()
    return PipelineProgress(stage, percent?.coerceIn(0, 100)?.div(100f))
}

private fun chineseLogSummary(message: String, severity: LogSeverity): String? {
    val lower = message.lowercase()
    if (message.startsWith("正在") || message.startsWith("检测到") || message.startsWith("分析") ||
        message.startsWith("原生库") || message.startsWith("结果") || message.startsWith("任务") ||
        message.startsWith("已")
    ) return null
    return when {
        severity == LogSeverity.WARNING && "linker" in lower -> "链接器兼容性警告，通常不影响本次构建"
        severity == LogSeverity.WARNING -> "构建过程出现警告"
        severity == LogSeverity.ERROR -> "构建或分析出现错误"
        "cloning into" in lower || "receiving objects" in lower || "git clone" in lower -> "正在联网下载 blutter 源码"
        "fetching" in lower || "downloading" in lower || "downloaded" in lower || "git fetch" in lower ->
            "正在联网下载依赖或源码"
        "cmake" in lower -> "正在生成编译配置"
        "ninja" in lower || "clang" in lower || "c++" in lower || "linking" in lower ->
            if ("dartvm" in lower || "runtime/" in lower) "正在编译 Dart VM" else "正在编译 blutter 引擎"
        "extract" in lower || "unzip" in lower -> "正在解压 APK 文件"
        "dart version" in lower || "snapshot" in lower -> "正在识别 Dart 版本和快照信息"
        "running analysis" in lower || "analyzing" in lower -> "正在反编译并生成分析结果"
        "packaging" in lower || "zip" in lower -> "正在打包分析结果"
        else -> null
    }
}

private fun logSeverity(message: String): LogSeverity {
    val lower = message.lowercase()
    return when {
        "[warn]" in lower || "warning:" in lower -> LogSeverity.WARNING
        "[error]" in lower || "fatal error" in lower || "error:" in lower || "failed" in lower -> LogSeverity.ERROR
        else -> LogSeverity.NORMAL
    }
}

private fun LogSeverity.color(): Color = when (this) {
    LogSeverity.NORMAL -> TerminalPalette.normalMessage
    LogSeverity.WARNING -> TerminalPalette.warningMessage
    LogSeverity.ERROR -> TerminalPalette.errorMessage
}

private fun LogSeverity.lineColor(): Color = when (this) {
    LogSeverity.NORMAL -> TerminalPalette.normalLine
    LogSeverity.WARNING -> TerminalPalette.warningLine
    LogSeverity.ERROR -> TerminalPalette.errorLine
}

@Composable
private fun NetworkStatus(connected: Boolean) {
    val color = if (connected) TerminalPalette.networkOk else TerminalPalette.networkDown
    Surface(color = color, shape = RoundedCornerShape(4.dp)) {
        Text(
            if (connected) "网络已连接" else "网络未连接",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

@Composable
private fun rememberNetworkConnected(): Boolean {
    val context = LocalContext.current
    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    val connected by produceState(connectivityManager.isConnected(), connectivityManager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { value = true }
            override fun onLost(network: Network) { value = connectivityManager.isConnected() }
        }
        connectivityManager.registerDefaultNetworkCallback(callback)
        try {
            awaitCancellation()
        } finally {
            connectivityManager.unregisterNetworkCallback(callback)
        }
    }
    return connected
}

@Composable
private fun rememberTaskRuntimeMetrics(): RuntimeMetrics {
    val context = LocalContext.current
    val activityManager = remember(context) {
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    }
    val metrics by produceState(readRuntimeMetrics(activityManager), activityManager) {
        while (true) {
            delay(1_000)
            TaskRuntimeMetricsMonitor.refresh()
            value = readRuntimeMetrics(activityManager)
        }
    }
    return metrics
}

private data class RuntimeMetrics(
    val task: TaskRuntimeMetrics,
    val availableMemoryMb: Long,
)

private fun readRuntimeMetrics(activityManager: ActivityManager): RuntimeMetrics {
    val memoryInfo = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
    return RuntimeMetrics(
        task = TaskRuntimeMetricsMonitor.metrics.value,
        availableMemoryMb = memoryInfo.availMem / 1024L / 1024L,
    )
}

private fun ConnectivityManager.isConnected(): Boolean {
    val network = activeNetwork ?: return false
    val capabilities = getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@Composable
private fun StateMessage(state: TaskState) {
    when (state) {
        TaskState.FAILED -> Text("分析失败", color = MaterialTheme.colorScheme.error)
        TaskState.CANCELLED -> Text("已取消", color = MaterialTheme.colorScheme.error)
        TaskState.INTERRUPTED -> Text("进程被中断", color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

private val EPOCH_LOG = Regex("""^\[(\d{10,})]\s+(.*)$""")
private val READABLE_LOG = Regex("""^\[([0-2]\d:[0-5]\d:[0-5]\d(?:\.\d+)?)\]\s+(.*)$""")
private const val PROGRESS_PREFIX = "进度："
private val PROGRESS_PERCENT = Regex("""\((\d{1,3})%\)$""")
