package com.flutterblutter.core.model

/**
 * The 16 analysis error codes (document §15).
 *
 * The UI maps these to actionable user-facing next steps, never to raw C++/native
 * exceptions. Each carries a stable string code for persistence.
 */
enum class AnalysisErrorCode(val code: String) {
    INPUT_URI_DENIED("INPUT_URI_DENIED"),
    APK_INVALID("APK_INVALID"),
    APK_TOO_LARGE("APK_TOO_LARGE"),
    ZIP_BOMB_SUSPECTED("ZIP_BOMB_SUSPECTED"),
    NOT_FLUTTER("NOT_FLUTTER"),
    ARM64_LIB_NOT_FOUND("ARM64_LIB_NOT_FOUND"),
    LIBAPP_NOT_FOUND("LIBAPP_NOT_FOUND"),
    DART_VERSION_UNKNOWN("DART_VERSION_UNKNOWN"),
    ENGINE_UNSUPPORTED("ENGINE_UNSUPPORTED"),
    NETWORK_UNAVAILABLE("NETWORK_UNAVAILABLE"),
    TOOLCHAIN_INSTALL_FAILED("TOOLCHAIN_INSTALL_FAILED"),
    SOURCE_FETCH_FAILED("SOURCE_FETCH_FAILED"),
    ENGINE_BUILD_FAILED("ENGINE_BUILD_FAILED"),
    ENGINE_EXECUTION_BLOCKED("ENGINE_EXECUTION_BLOCKED"),
    INSUFFICIENT_STORAGE("INSUFFICIENT_STORAGE"),
    NATIVE_INIT_FAILED("NATIVE_INIT_FAILED"),
    NATIVE_ANALYSIS_FAILED("NATIVE_ANALYSIS_FAILED"),
    NATIVE_CANCELLED("NATIVE_CANCELLED"),
    ZIP_CREATE_FAILED("ZIP_CREATE_FAILED"),
    EXPORT_FAILED("EXPORT_FAILED"),
    PROCESS_INTERRUPTED("PROCESS_INTERRUPTED");

    companion object {
        fun fromCode(code: String): AnalysisErrorCode? =
            entries.firstOrNull { it.code == code }
    }
}
