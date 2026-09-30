package com.flutterblutter.core.files

import android.content.Context
import android.os.StatFs
import com.flutterblutter.core.common.AppConstants
import java.io.File

/**
 * Checks available storage against the conservative space estimate (§11):
 *   required = libapp.so + libflutter.so + max(500MB, libapp.so × 8)
 */
class SpaceChecker {

    fun hasEnoughSpaceForEngineBuild(context: Context): Boolean =
        availableBytes(context.filesDir) >= ENGINE_BUILD_MIN_BYTES

    /**
     * @param libAppSizeBytes  size of the extracted libapp.so
     * @param libFlutterSizeBytes size of the extracted libflutter.so
     * @return true if the device's writable storage has enough free space
     */
    fun hasEnoughSpace(context: Context, libAppSizeBytes: Long, libFlutterSizeBytes: Long): Boolean {
        val required = estimateRequiredBytes(libAppSizeBytes, libFlutterSizeBytes)
        val available = availableBytes(context.filesDir)
        return available >= required
    }

    fun estimateRequiredBytes(libAppSizeBytes: Long, libFlutterSizeBytes: Long): Long {
        val baseline = AppConstants.SPACE_BASELINE_BYTES
        val scaled = libAppSizeBytes * AppConstants.SPACE_LIBAPP_MULTIPLIER
        return libAppSizeBytes + libFlutterSizeBytes + maxOf(baseline, scaled)
    }

    private fun availableBytes(at: File): Long = runCatching {
        StatFs(at.absolutePath).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    private companion object {
        const val ENGINE_BUILD_MIN_BYTES = 3L * 1024L * 1024L * 1024L
    }
}
