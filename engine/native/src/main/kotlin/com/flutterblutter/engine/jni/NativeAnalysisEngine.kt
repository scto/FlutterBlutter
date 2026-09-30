package com.flutterblutter.engine.jni

import com.flutterblutter.core.model.AnalysisResult
import com.flutterblutter.core.model.AnalysisResultCode
import com.flutterblutter.core.model.PipelineStage
import com.flutterblutter.engine.api.AnalysisEngine
import com.flutterblutter.engine.api.AnalysisOptions
import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.LogLevel
import com.flutterblutter.engine.api.ProgressCallback
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * JNI-backed engine adapter.
 *
 * The current native library is only a loadable shell: it does not yet link the
 * real blutter core, so nativeAnalyze returns UNSUPPORTED_VERSION. Keeping this
 * adapter as the default avoids producing fake decompilation artifacts.
 */
class NativeAnalysisEngine : AnalysisEngine {

    override val engineVersion: String
        get() = if (NativeBridge.isAvailable) {
            NativeBridge.engineVersionOrFallback()
        } else {
            "native-engine-missing"
        }

    override fun isSupported(dartVersion: String?): Boolean = NativeBridge.hasRealCore

    override suspend fun analyze(
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ): AnalysisResult {
        coroutineContext.ensureActive()
        if (!NativeBridge.hasRealCore) {
            onLog.onLog(LogLevel.ERROR, "Real blutter core is not linked in this build.")
            return AnalysisResult(
                AnalysisResultCode.UNSUPPORTED_VERSION,
                "当前构建只有 JNI 外壳，未链接真实 blutter 核心，无法执行反编译。",
            )
        }

        onProgress.onProgress(PipelineStage.CHECK_ENGINE_COMPATIBILITY, 0.0)
        onLog.onLog(LogLevel.INFO, "Using JNI engine $engineVersion")

        val code = NativeBridge.nativeAnalyze(
            libDir = options.libDir,
            outputDir = options.outputDir,
            noAnalysis = options.noAnalysis,
            logCallback = onLog,
            progressCallback = onProgress,
            cancelCallback = null,
        )
        coroutineContext.ensureActive()

        return when (code) {
            0 -> AnalysisResult(AnalysisResultCode.OK)
            1 -> AnalysisResult(AnalysisResultCode.CANCELLED, "analysis cancelled")
            2 -> AnalysisResult(
                AnalysisResultCode.UNSUPPORTED_VERSION,
                "当前 APK 已检测到 Flutter native 库，但本构建的 JNI 层还没有链接真实 blutter 核心。",
            )
            3 -> AnalysisResult(AnalysisResultCode.INVALID_INPUT, "invalid native analysis input")
            4 -> AnalysisResult(AnalysisResultCode.IO_ERROR, "native analysis I/O error")
            else -> AnalysisResult(AnalysisResultCode.INTERNAL_ERROR, "native analysis failed: code=$code")
        }
    }
}
