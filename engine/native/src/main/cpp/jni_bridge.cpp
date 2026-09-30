// jni_bridge.cpp — thin JNI bridge from Kotlin to the blutter C ABI.
//
// This file only marshals types and forwards to blutter_analyze() (see
// blutter_engine.h). It deliberately holds no business logic (§9.2).
//
// Until the native blutter core is linked (M0), blutter_analyze() is a stub that
// returns BL_RESULT_UNSUPPORTED_VERSION. Kotlin surfaces that honestly as an
// unavailable engine instead of creating placeholder decompilation output.

#include <jni.h>
#include <string>
#include "blutter_engine.h"

namespace {
    // M0 TODO: replace this stub with a call into the real blutter core.
    // For now, return UNSUPPORTED_VERSION so Kotlin reports engine unavailable.
    bl_result_code blutter_analyze(const bl_analysis_options* /*options*/,
                                   bl_log_callback /*log*/,
                                   bl_progress_callback /*progress*/,
                                   bl_cancel_callback /*is_cancelled*/) {
        return BL_RESULT_UNSUPPORTED_VERSION;
    }
} // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_flutterblutter_engine_jni_NativeBridge_nativeAnalyze(
        JNIEnv* env, jclass /*clazz*/,
        jstring /*libDir*/, jstring /*outputDir*/, jboolean /*noAnalysis*/,
        jobject /*logCallback*/, jobject /*progressCallback*/, jobject /*cancelCallback*/) {
    // Stub: M0 will wire JNI callbacks (string marshalling, callback invocation,
    // cooperative cancel via a Java-side atomic flag). Returns the ABI code as jint.
    return static_cast<jint>(BL_RESULT_UNSUPPORTED_VERSION);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flutterblutter_engine_jni_NativeBridge_nativeEngineVersion(
        JNIEnv* env, jclass /*clazz*/) {
    return env->NewStringUTF("jni-shell-unimplemented");
}
