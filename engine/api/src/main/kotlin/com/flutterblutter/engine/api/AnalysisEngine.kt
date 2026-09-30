package com.flutterblutter.engine.api

import com.flutterblutter.core.model.AnalysisResult
import com.flutterblutter.core.model.PipelineStage

/**
 * Engine-agnostic analysis contract (document §9).
 *
 * UI and domain code depend ONLY on this interface — never on the JNI/native
 * implementation. The native engine (M0) plugs in behind it; until the real core
 * is linked, implementations must return an explicit unsupported result.
 *
 * Implementations MUST support cooperative cancellation: they should poll the
 * coroutine context's job for activity between stages and return
 * [AnalysisResultCode.CANCELLED] promptly (§2.7). JNI cannot be auto-stopped by a
 * coroutine cancel, so the native bridge checks a `std::atomic_bool cancelled` flag.
 */
interface AnalysisEngine {

    /** Human-readable engine version, persisted with each task (§12 engineVersion). */
    val engineVersion: String

    /**
     * Whether this engine can analyze the given Dart version. The demo supports a
     * single validated Dart version first (§1 / §17 M0).
     */
    fun isSupported(dartVersion: String?): Boolean

    /** Download/build and cache the engine when it is not already available. */
    suspend fun prepare(
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ): AnalysisResult = AnalysisResult(com.flutterblutter.core.model.AnalysisResultCode.OK)

    /**
     * Run blutter analysis.
     *
     * @param options input/output directories and flags
     * @param onLog streamed log lines (bounded by the caller; §9.3)
     * @param onProgress stage + optional 0..1 fraction
     * @return final result code + message
     */
    suspend fun analyze(
        options: AnalysisOptions,
        onLog: LogCallback,
        onProgress: ProgressCallback,
    ): AnalysisResult
}

/** Options mirroring the C ABI `AnalysisOptions` (§9.2). */
data class AnalysisOptions(
    /** Directory containing extracted libflutter.so + libapp.so. */
    val libDir: String,
    /** Directory where blutter writes asm/, objs.txt, pp.txt, blutter_frida.js. */
    val outputDir: String,
    /** Dart snapshot version detected from the target APK. */
    val dartVersion: String? = null,
    /** Snapshot hash used when upstream Dart sources need a generated version.cc. */
    val snapshotHash: String? = null,
    /** Target ABI detected from the APK. */
    val abi: String = "arm64-v8a",
    /** Whether the target snapshot uses compressed pointers. */
    val compressedPointers: Boolean = true,
    /** If true, skip disassembly (version/detection only). */
    val noAnalysis: Boolean = false,
)

/** Streamed log line. */
fun interface LogCallback { fun onLog(level: LogLevel, message: String) }

/** Stage progress. [fraction] is 0.0..1.0 or null when indeterminate. */
fun interface ProgressCallback { fun onProgress(stage: PipelineStage, fraction: Double?) }

/** Log severity levels. */
enum class LogLevel { DEBUG, INFO, WARN, ERROR }

/**
 * Structured failure raised by [AnalysisEngine.prepare] (item #4).
 *
 * Carries a concrete [AnalysisErrorCode] so the orchestrator can classify the
 * failure directly, instead of pattern-matching on localized message strings.
 * Engines should throw this (with the most specific code) instead of returning
 * an [AnalysisResult] with a free-text message.
 */
class EnginePrepareException(
    val code: com.flutterblutter.core.model.AnalysisErrorCode,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
