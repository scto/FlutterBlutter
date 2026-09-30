// blutter_engine.h — stable C ABI for the FlutterBlutter analysis engine.
//
// Mirrors the design document §9.2. This is the single integration surface for the
// native blutter fork (M0): the Kotlin side calls blutter_analyze() through a thin
// JNI bridge (jni_bridge.cpp). The bridge only marshals types; it holds no business
// logic.
//
// Until M0 lands, jni_bridge.cpp returns UNSUPPORTED_VERSION and Kotlin reports
// the engine as unavailable.

#ifndef FLUTTERBLUTTER_BLUTTER_ENGINE_H
#define FLUTTERBLUTTER_BLUTTER_ENGINE_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef enum {
    BL_LOG_DEBUG = 0,
    BL_LOG_INFO = 1,
    BL_LOG_WARN = 2,
    BL_LOG_ERROR = 3,
} bl_log_level;

typedef enum {
    BL_RESULT_OK = 0,
    BL_RESULT_CANCELLED = 1,
    BL_RESULT_UNSUPPORTED_VERSION = 2,
    BL_RESULT_INVALID_INPUT = 3,
    BL_RESULT_IO_ERROR = 4,
    BL_RESULT_INTERNAL_ERROR = 5,
} bl_result_code;

typedef enum {
    BL_STAGE_RESOLVE_INPUT = 0,
    BL_STAGE_INSPECT_APK = 1,
    BL_STAGE_EXTRACT_LIBRARIES = 2,
    BL_STAGE_DETECT_DART_VERSION = 3,
    BL_STAGE_CHECK_ENGINE_COMPATIBILITY = 4,
    BL_STAGE_NATIVE_ANALYZE = 5,
    BL_STAGE_VALIDATE_OUTPUTS = 6,
    BL_STAGE_CREATE_REPORT = 7,
    BL_STAGE_BUILD_ZIP = 8,
} bl_stage;

typedef struct {
    const char* lib_dir;     // directory with extracted libflutter.so + libapp.so
    const char* output_dir;  // directory for asm/, objs.txt, pp.txt, blutter_frida.js
    int no_analysis;         // skip disassembly (version/detection only)
} bl_analysis_options;

// Log callback: level + zero-terminated UTF-8 message.
typedef void (*bl_log_callback)(bl_log_level level, const char* message);

// Progress callback: stage + optional fraction in [0,1] (negative = indeterminate).
typedef void (*bl_progress_callback)(bl_stage stage, double fraction);

// Cancellation callback: return non-zero to request cancellation (§2.7 cooperative cancel).
typedef int (*bl_cancel_callback)(void);

// Run blutter analysis. The native layer must poll the cancel callback at safe
// points and return BL_RESULT_CANCELLED promptly. Thread-safe single-flight usage
// is enforced by the Kotlin dispatcher (only one RUNNING task at a time, §9.3).
bl_result_code blutter_analyze(const bl_analysis_options* options,
                               bl_log_callback log,
                               bl_progress_callback progress,
                               bl_cancel_callback is_cancelled);

#ifdef __cplusplus
}
#endif

#endif // FLUTTERBLUTTER_BLUTTER_ENGINE_H
