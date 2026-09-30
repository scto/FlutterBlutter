package com.flutterblutter.engine.jni

/**
 * Raw JNI surface (document §9.2 / §9.3).
 *
 * Thin bridge over libblutter_engine.so. M0 implements the real C ABI; until then
 * the native methods return UNSUPPORTED_VERSION. This object is intentionally
 * low-level; higher layers use [NativeAnalysisEngine].
 */
object NativeBridge {

    @Volatile private var loaded = false
    @Volatile private var loadFailed = false

    init {
        try {
            System.loadLibrary("blutter_engine")
            loaded = true
        } catch (e: UnsatisfiedLinkError) {
            // Acceptable: the stub .so may be absent in some build configs.
            loadFailed = true
        }
    }

    val isAvailable: Boolean get() = loaded
    val hasRealCore: Boolean
        get() = isAvailable && engineVersionOrFallback() != UNIMPLEMENTED_VERSION

    @JvmStatic external fun nativeAnalyze(
        libDir: String,
        outputDir: String,
        noAnalysis: Boolean,
        logCallback: Any?,
        progressCallback: Any?,
        cancelCallback: Any?,
    ): Int

    @JvmStatic external fun nativeEngineVersion(): String

    /** Safe version accessor (returns a fallback if the .so is not loaded). */
    fun engineVersionOrFallback(): String =
        if (loaded) try { nativeEngineVersion() } catch (_: Throwable) { UNIMPLEMENTED_VERSION } else "native-engine-missing"

    private const val UNIMPLEMENTED_VERSION = "jni-shell-unimplemented"
}
