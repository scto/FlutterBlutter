package com.flutterblutter.core.model

/**
 * Pipeline stages (document §10.1). Used for progress reporting and the stage
 * text shown in the notification and Analysis screen.
 */
enum class PipelineStage(val displayText: String) {
    RESOLVE_INPUT("解析输入"),
    INSPECT_APK("检查 APK"),
    EXTRACT_LIBRARIES("提取原生库"),
    DETECT_DART_VERSION("检测 Dart 版本"),
    CHECK_ENGINE_COMPATIBILITY("检查引擎兼容性"),
    INSTALL_TOOLCHAIN("准备内置编译环境"),
    FETCH_BLUTTER_SOURCE("更新 blutter 源码"),
    FETCH_DART_SOURCE("下载 Dart 源码"),
    BUILD_DART_VM("编译 Dart VM"),
    BUILD_BLUTTER("编译 blutter 引擎"),
    NATIVE_ANALYZE("运行 blutter 分析"),
    VALIDATE_OUTPUTS("校验输出"),
    CREATE_REPORT("生成报告"),
    BUILD_ZIP("打包结果 ZIP"),
}

/**
 * Which part of an APK (or split) a native library was found in (§2.4 / §8.1).
 *
 * @param apkPath absolute path of the APK/base or split APK containing the entry
 * @param zipEntryPath the ZIP entry path inside that APK, e.g. lib/arm64-v8a/libapp.so
 */
data class ApkPart(
    val apkPath: String,
    val zipEntryPath: String,
)

/**
 * Result of two-phase Flutter detection (§8.1).
 */
enum class FlutterStatus {
    /** arm64-v8a libflutter.so + libapp.so found. Ready to analyze. */
    FLUTTER_ARM64,

    /** Flutter libs present but not for arm64-v8a (§2 demo supports arm64 only). */
    FLUTTER_ABI_UNSUPPORTED,

    /** Only one of the two libs present, or otherwise incomplete (§2). */
    FLUTTER_SUSPECTED_INCOMPLETE,

    /** Clearly not a Flutter app. */
    NOT_FLUTTER,

    /** APK could not be parsed as a ZIP / is unreadable. */
    UNPARSEABLE,
}

/**
 * The deep inspection result for a single target APK (§6).
 */
data class FlutterInspection(
    val status: FlutterStatus,
    val abi: String?,
    val flutterSoSource: ApkPart?,
    val appSoSource: ApkPart?,
    val dartVersion: String?,
    val diagnostics: List<String>,
    val snapshotHash: String? = null,
    val snapshotFlags: List<String> = emptyList(),
    val compressedPointers: Boolean = true,
) {
    val isAnalyzable: Boolean get() = status == FlutterStatus.FLUTTER_ARM64
}
