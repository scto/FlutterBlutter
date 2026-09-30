package com.flutterblutter.engine.jni

import android.content.Context
import com.flutterblutter.core.common.AppConstants
import com.flutterblutter.core.model.AnalysisResult
import com.flutterblutter.core.model.AnalysisResultCode
import com.flutterblutter.core.model.PipelineStage
import com.flutterblutter.engine.api.AnalysisEngine
import com.flutterblutter.engine.api.AnalysisOptions
import com.flutterblutter.engine.api.EngineBuildStage
import com.flutterblutter.engine.api.EngineManager
import com.flutterblutter.engine.api.EngineTarget
import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.LogLevel
import com.flutterblutter.engine.api.ProgressCallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

class CliBlutterEngine(
    private val context: Context,
    private val engineManager: EngineManager = DefaultEngineManager(context),
) : AnalysisEngine {
    @Volatile
    private var selectedEngineId: String? = null

    override val engineVersion: String get() = selectedEngineId ?: "blutter-auto"

    override fun isSupported(dartVersion: String?): Boolean {
        if (dartVersion == null) return false
        return engineManager.resolve(EngineTarget(dartVersion, null, "arm64-v8a", true)) != null
    }

    override suspend fun prepare(
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ): AnalysisResult = withContext(Dispatchers.IO) {
        val target = options.toTarget()
            ?: return@withContext AnalysisResult(AnalysisResultCode.UNSUPPORTED_VERSION, "无法识别 Dart 版本")
        try {
            ensureTarget(target, options, onLog, onProgress)
            AnalysisResult(AnalysisResultCode.OK)
        } catch (cancelled: CancellationException) {
            AnalysisResult(AnalysisResultCode.CANCELLED, "已取消")
        } catch (e: com.flutterblutter.engine.api.EnginePrepareException) {
            // Already structured — propagate as-is.
            throw e
        } catch (error: Exception) {
            onLog.onLog(LogLevel.ERROR, error.message ?: error::class.java.simpleName)
            // Stage-specific failures are wrapped by EngineManager. Reaching this
            // branch means the manager hit an unexpected build error.
            throw com.flutterblutter.engine.api.EnginePrepareException(
                code = com.flutterblutter.core.model.AnalysisErrorCode.ENGINE_BUILD_FAILED,
                message = error.message ?: "引擎准备失败",
                cause = error,
            )
        }
    }

    override suspend fun analyze(
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ): AnalysisResult = withContext(Dispatchers.IO) {
        val version = options.dartVersion
            ?: return@withContext AnalysisResult(AnalysisResultCode.UNSUPPORTED_VERSION, "无法识别 Dart 版本")
        val libApp = File(options.libDir, AppConstants.LIBAPP)
        if (!libApp.isFile) return@withContext AnalysisResult(AnalysisResultCode.INVALID_INPUT, "libapp.so not found")
        val target = requireNotNull(options.toTarget())

        try {
            val descriptor = ensureTarget(target, options, onLog, onProgress)
            coroutineContext.ensureActive()
            prepareFridaTemplate()
            File(options.outputDir).mkdirs()
            onProgress.onProgress(PipelineStage.NATIVE_ANALYZE, 0.0)
            onLog.onLog(LogLevel.INFO, "使用 ${descriptor.id} 分析 Dart $version")
            val exit = engineManager.execute(descriptor, libApp.absolutePath, options.outputDir, onLog)
            coroutineContext.ensureActive()
            if (exit == 0) {
                onProgress.onProgress(PipelineStage.VALIDATE_OUTPUTS, 1.0)
                AnalysisResult(AnalysisResultCode.OK)
            } else {
                AnalysisResult(AnalysisResultCode.INTERNAL_ERROR, "blutter 退出码 $exit")
            }
        } catch (cancelled: CancellationException) {
            AnalysisResult(AnalysisResultCode.CANCELLED, "已取消")
        } catch (error: IllegalArgumentException) {
            AnalysisResult(AnalysisResultCode.UNSUPPORTED_VERSION, error.message)
        } catch (error: Exception) {
            onLog.onLog(LogLevel.ERROR, error.message ?: error::class.java.simpleName)
            AnalysisResult(AnalysisResultCode.INTERNAL_ERROR, error.message ?: "引擎准备失败")
        }
    }

    private suspend fun ensureTarget(
        target: EngineTarget,
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ) = engineManager.ensureEngine(target, options.libDir, { event ->
        val stage = when (event.stage) {
            EngineBuildStage.INSTALL_TOOLCHAIN -> PipelineStage.INSTALL_TOOLCHAIN
            EngineBuildStage.FETCH_BLUTTER_SOURCE -> PipelineStage.FETCH_BLUTTER_SOURCE
            EngineBuildStage.FETCH_DART_SOURCE -> PipelineStage.FETCH_DART_SOURCE
            EngineBuildStage.BUILD_DART_VM -> PipelineStage.BUILD_DART_VM
            EngineBuildStage.BUILD_BLUTTER -> PipelineStage.BUILD_BLUTTER
        }
        onProgress.onProgress(stage, event.fraction)
        event.message?.let { onLog.onLog(LogLevel.INFO, it) }
    }, onLog).also { selectedEngineId = it.id }

    private fun AnalysisOptions.toTarget(): EngineTarget? = dartVersion?.let {
        EngineTarget(it, snapshotHash, abi, compressedPointers)
    }

    private fun prepareFridaTemplate() {
        val engineDir = File(context.filesDir, "engine").apply { mkdirs() }
        context.assets.open("blutter/frida.template.js").use { input ->
            File(engineDir, "frida.template.js").outputStream().use(input::copyTo)
        }
    }
}
