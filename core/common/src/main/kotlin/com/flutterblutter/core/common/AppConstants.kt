package com.flutterblutter.core.common

/**
 * Project-wide constants (document §2 / §4 / §11).
 */
object AppConstants {
    // Native library targets (§2 / §8.1)
    const val ARM64_ABI = "arm64-v8a"
    const val LIBFLUTTER = "libflutter.so"
    const val LIBAPP = "libapp.so"
    val ARM64_LIB_PATHS = listOf(
        "lib/$ARM64_ABI/$LIBFLUTTER",
        "lib/$ARM64_ABI/$LIBAPP",
    )

    // Per-task directory layout (§11)
    const val TASKS_DIR = "tasks"
    const val INPUT_DIR = "input"
    const val OUTPUT_DIR = "output"
    const val LOGS_DIR = "logs"
    const val LOG_FILE = "task.log"
    const val REPORT_FILE = "report.json"
    const val ZIP_PART_FILE = "result.zip.part"
    const val ZIP_FILE = "result.zip"

    // Default result contents produced by blutter (§2)
    const val ASM_DIR = "asm"
    const val OBJS_TXT = "objs.txt"
    const val PP_TXT = "pp.txt"
    const val BLUTTER_FRIDA_JS = "blutter_frida.js"

    // Defensive limits (§8.2)
    const val MAX_SINGLE_FILE_BYTES = 512L * 1024L * 1024L         // 512 MB
    const val MAX_TOTAL_EXTRACT_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB
    const val MAX_COMPRESSION_RATIO = 100.0
    const val MAX_NAME_LENGTH = 1024
    const val SAF_DIRECTORY_SCAN_CAP = 1000

    // Conservative space estimate (§11): libapp + libflutter + max(500MB, libapp × 8)
    const val SPACE_BASELINE_BYTES = 500L * 1024L * 1024L
    const val SPACE_LIBAPP_MULTIPLIER = 8L

    // UI log retention (§9.3 / §14): keep only the most recent lines in Compose state
    const val UI_LOG_LINE_CAP = 2000
}
