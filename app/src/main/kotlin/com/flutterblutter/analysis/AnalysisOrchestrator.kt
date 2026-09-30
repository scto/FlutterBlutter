package com.flutterblutter.analysis

import com.flutterblutter.core.common.DispatcherProvider
import com.flutterblutter.core.files.ApkZipInspector
import com.flutterblutter.core.files.LibraryExtractor
import com.flutterblutter.core.files.SpaceChecker
import com.flutterblutter.core.files.TaskDirectoryManager
import com.flutterblutter.core.files.ZipExporter
import com.flutterblutter.core.model.AnalysisErrorCode
import com.flutterblutter.core.model.AnalysisInput
import com.flutterblutter.core.model.AnalysisResult
import com.flutterblutter.core.model.AnalysisResultCode
import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.FlutterInspection
import com.flutterblutter.core.model.FlutterStatus
import com.flutterblutter.core.model.PipelineStage
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState
import com.flutterblutter.core.database.TaskStore
import com.flutterblutter.engine.api.AnalysisEngine
import com.flutterblutter.engine.api.AnalysisOptions
import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.ProgressCallback
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.flutterblutter.core.files.TaskArtifactNames
import kotlin.coroutines.coroutineContext

/**
 * Runs the full analysis pipeline for one task (document §10.1):
 *
 * ResolveInput → InspectApk → ExtractLibraries → DetectDartVersion →
 * CheckEngineCompatibility → NativeAnalyze → ValidateOutputs → CreateReport → BuildZip
 *
 * Each stage updates the task state machine in [TaskStore] and appends to the log.
 * The orchestrator is cooperative-cancel safe (§2.7): between stages it checks the
 * coroutine context and, once the engine runs, it forwards cancellation via the
 * engine's own contract.
 *
 * @param onState called after each state transition (for notifications / UI)
 * @param onLog appended to the task log file AND emitted to [logFlow] for the UI
 */
class AnalysisOrchestrator(
    private val taskDirectoryManager: TaskDirectoryManager,
    private val apkInspector: ApkZipInspector,
    private val libraryExtractor: LibraryExtractor,
    private val spaceChecker: SpaceChecker,
    private val zipExporter: ZipExporter,
    private val taskStore: TaskStore,
    private val engine: AnalysisEngine,
    private val dispatcherProvider: DispatcherProvider,
    private val context: android.content.Context,
) {
    private val _logFlow = MutableSharedFlow<String>(replay = 256, extraBufferCapacity = 512)
    val logFlow: SharedFlow<String> = _logFlow.asSharedFlow()

    /**
     * @param input resolved input source
     * @param inspection phase-2 inspection result (must be FLUTTER_ARM64)
     */
    suspend fun run(
        task: AnalysisTask,
        input: AnalysisInput,
        inspection: FlutterInspection,
        onState: (TaskId, TaskState) -> Unit,
        onLog: (TaskId, String) -> Unit,
        onStage: (TaskId, String) -> Unit = { _, _ -> },
    ): AnalysisResult = coroutineScope {
        val id = task.id
        val logFile = taskDirectoryManager.logFile(id)
        val logWriter = PrintWriter(logFile.bufferedWriter(Charsets.UTF_8), true)
        val logTimeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        try {
            fun log(msg: String) {
                val safeMessage = displayLogMessage(msg)
                logWriter.println("[${logTimeFormat.format(Date())}] $safeMessage")
                onLog(id, safeMessage)
                _logFlow.tryEmit(safeMessage)
            }

            withContext(dispatcherProvider.io) {
                // Extract the two .so into input/
                val extracted = transitionWith(id, TaskState.RESOLVING_INPUT, onState) {
                    log("正在从 APK 解压 Flutter 原生库")
                    libraryExtractor.extract(inspection, taskDirectoryManager.inputDir(id))
                }
                log("原生库已解压：libflutter.so=${extracted.libFlutterBytes}B，libapp.so=${extracted.libAppBytes}B")
                coroutineContext.ensureActive()

                transition(id, TaskState.INSPECTING_APK, onState) { log("APK 结构检查完成") }
                coroutineContext.ensureActive()

                transition(id, TaskState.DETECTING_DART, onState) {
                    log("检测到 Dart 版本：${inspection.dartVersion ?: "未知"}")
                    inspection.snapshotHash?.let { log("检测到快照标识：$it") }
                }
                coroutineContext.ensureActive()

                // Space check (§11)
                if (!spaceChecker.hasEnoughSpace(context, extracted.libAppBytes, extracted.libFlutterBytes)) {
                    fail(id, AnalysisErrorCode.INSUFFICIENT_STORAGE, "Not enough free storage", onState) { log(it) }
                    return@withContext AnalysisResult(AnalysisResultCode.IO_ERROR, "insufficient storage")
                }

                if (!engine.isSupported(inspection.dartVersion) && !spaceChecker.hasEnoughSpaceForEngineBuild(context)) {
                    fail(id, AnalysisErrorCode.INSUFFICIENT_STORAGE, "首次构建引擎至少需要 3 GB 可用空间", onState) { log(it) }
                    return@withContext AnalysisResult(AnalysisResultCode.IO_ERROR, "insufficient storage for engine build")
                }

                val options = AnalysisOptions(
                    libDir = taskDirectoryManager.inputDir(id).absolutePath,
                    outputDir = taskDirectoryManager.outputDir(id).absolutePath,
                    dartVersion = inspection.dartVersion,
                    snapshotHash = inspection.snapshotHash,
                    abi = inspection.abi ?: "arm64-v8a",
                    compressedPointers = inspection.compressedPointers,
                    noAnalysis = false,
                )
                val logCallback = LogCallback { level, message ->
                    log("[${level.name}] $message")
                }
                val progressCallback = ProgressCallback { stage, frac ->
                    val p = frac?.let { " (${(it * 100).toInt()}%)" } ?: ""
                    val text = "${stage.displayText}$p"
                    // Keep foreground notification and in-app terminal aligned. The log
                    // survives backgrounding, so users can see build progress on return.
                    log("进度：$text")
                    onStage(id, text)
                }

                transition(id, TaskState.PREPARING_ENGINE, onState) { log("正在准备 Dart 分析引擎") }
                val prepare = try {
                    engine.prepare(options, logCallback, progressCallback)
                } catch (e: com.flutterblutter.engine.api.EnginePrepareException) {
                    // Structured classification (item #4): the code is explicit.
                    fail(id, e.code, e.message, onState) { log(it) }
                    return@withContext AnalysisResult(AnalysisResultCode.INTERNAL_ERROR, e.message)
                }
                if (prepare.code == AnalysisResultCode.CANCELLED) {
                    transition(id, TaskState.CANCELLED, onState) { log("任务已取消") }
                    return@withContext prepare
                }
                if (prepare.code != AnalysisResultCode.OK) {
                    // Legacy free-text path: keep a last-resort classification.
                    fail(id, AnalysisErrorCode.ENGINE_BUILD_FAILED, prepare.message ?: "engine preparation failed", onState) { log(it) }
                    return@withContext prepare
                }
                taskStore.update(id) { it.copy(engineVersion = engine.engineVersion) }

                // READY
                transition(id, TaskState.READY, onState) { log("分析引擎已就绪：${engine.engineVersion}") }
                coroutineContext.ensureActive()

                // RUNNING — call the configured analysis engine.
                transition(id, TaskState.RUNNING, onState) { log("正在反编译并生成分析结果") }
                val result = engine.analyze(
                    options,
                    onLog = logCallback,
                    onProgress = progressCallback,
                )

                if (result.code == AnalysisResultCode.CANCELLED) {
                    transition(id, TaskState.CANCELLED, onState) { log("任务已取消") }
                    return@withContext result
                }
                if (result.code != AnalysisResultCode.OK) {
                    fail(id, mapToErrorCode(result.code), result.message ?: "engine error", onState) { log(it) }
                    return@withContext result
                }
                coroutineContext.ensureActive()

                // VALIDATE_OUTPUTS (§16.3)
                val outputDir = taskDirectoryManager.outputDir(id)
                if (!outputDir.exists() || outputDir.listFiles().isNullOrEmpty()) {
                    fail(id, AnalysisErrorCode.NATIVE_ANALYSIS_FAILED, "Engine produced no output", onState) { log(it) }
                    return@withContext AnalysisResult(AnalysisResultCode.IO_ERROR, "no output")
                }
                log("分析结果校验完成")

                // CREATE_REPORT
                val report = JSONObject().apply {
                    put("taskId", id.toString())
                    put("engineVersion", engine.engineVersion)
                    put("dartVersion", inspection.dartVersion ?: "unknown")
                    put("inputDisplayName", task.inputDisplayName)
                    put("createdAt", task.createdAt)
                    put("finishedAt", System.currentTimeMillis())
                }
                taskDirectoryManager.reportFile(id).writeText(report.toString(2))
                log("分析报告已生成")

                // PACKAGING / BUILD_ZIP (§10.3 atomic)
                transition(id, TaskState.PACKAGING, onState) { log("正在打包分析结果") }
                val zip = File(taskDirectoryManager.taskRoot(id), TaskArtifactNames.zipName(task))
                val build = zipExporter.build(id, outputDir, taskDirectoryManager.reportFile(id), logFile, zip)
                build.fold(
                    onSuccess = { res -> log("结果压缩包已生成：${res.entries.size} 个文件，${res.totalBytes}B") },
                    onFailure = { e ->
                        fail(id, AnalysisErrorCode.ZIP_CREATE_FAILED, e.message ?: "zip failed", onState) { log(it) }
                        return@withContext AnalysisResult(AnalysisResultCode.IO_ERROR, e.message)
                    },
                )

                // WAITING_EXPORT → COMPLETED
                transition(id, TaskState.WAITING_EXPORT, onState) { log("结果已就绪，可以导出") }
                taskStore.update(id) { it.copy(zipPath = zip.absolutePath) }
                transition(id, TaskState.COMPLETED, onState) { log("分析完成") }
                AnalysisResult(AnalysisResultCode.OK)
            }
        } catch (cancelled: CancellationException) {
            val message = "任务已取消，已请求停止后台进程"
            logWriter.println("[${logTimeFormat.format(Date())}] $message")
            onLog(id, message)
            _logFlow.tryEmit(message)
            withContext(NonCancellable) {
                taskStore.update(id) { current ->
                    if (!current.state.isTerminal) current.copy(
                        state = TaskState.CANCELLED,
                        finishedAt = System.currentTimeMillis(),
                        errorCode = null,
                        errorMessage = null,
                        lastLogLine = message,
                    ) else current
                }
            }
            onState(id, TaskState.CANCELLED)
            AnalysisResult(AnalysisResultCode.CANCELLED, "已取消")
        } finally {
            logWriter.flush(); logWriter.close()
        }
    }

    /** Avoid exposing Mini Termux's virtual filesystem layout in user-facing logs. */
    private fun displayLogMessage(message: String): String {
        if (message.startsWith("Cloning into ")) return "正在下载 blutter 源码"
        return message
            .replace(MINI_TERMUX_PATH, "内置编译环境")
            .replace(TERMUX_NAME, "内置编译环境")
    }

    private suspend fun transition(
        id: TaskId, to: TaskState, onState: (TaskId, TaskState) -> Unit,
        beforeLog: (String) -> Unit,
    ) {
        taskStore.update(id) { it.copy(state = to, startedAt = it.startedAt ?: System.currentTimeMillis(),
            lastLogLine = to.displayText) }
        beforeLog(to.displayText)
        onState(id, to)
    }

    private suspend fun <T> transitionWith(
        id: TaskId, to: TaskState, onState: (TaskId, TaskState) -> Unit,
        action: () -> T,
    ): T {
        transition(id, to, onState) {}
        return action()
    }

    private suspend fun fail(
        id: TaskId, code: AnalysisErrorCode, message: String,
        onState: (TaskId, TaskState) -> Unit, log: (String) -> Unit,
    ) {
        log("FAILED ($code): $message")
        taskStore.update(id) {
            it.copy(state = TaskState.FAILED, finishedAt = System.currentTimeMillis(),
                errorCode = code, errorMessage = message, lastLogLine = "FAILED: $message")
        }
        onState(id, TaskState.FAILED)
    }

    private fun mapToErrorCode(code: AnalysisResultCode): AnalysisErrorCode = when (code) {
        AnalysisResultCode.CANCELLED -> AnalysisErrorCode.NATIVE_CANCELLED
        AnalysisResultCode.UNSUPPORTED_VERSION -> AnalysisErrorCode.ENGINE_UNSUPPORTED
        AnalysisResultCode.INVALID_INPUT -> AnalysisErrorCode.NATIVE_ANALYSIS_FAILED
        AnalysisResultCode.IO_ERROR -> AnalysisErrorCode.NATIVE_ANALYSIS_FAILED
        AnalysisResultCode.INTERNAL_ERROR -> AnalysisErrorCode.NATIVE_ANALYSIS_FAILED
        AnalysisResultCode.OK -> error("OK should not be mapped to an error")
    }

    private companion object {
        val MINI_TERMUX_PATH = Regex("""/data/data/com\.termux/files/(?:home|usr)(?:/[^\s'\"]*)?""")
        val TERMUX_NAME = Regex("""(?:^|[\s'\"])(?:com\.termux)(?=[\s/'\"]|$)""")
    }
}
