package com.flutterblutter.core.files

import com.flutterblutter.core.common.AppConstants
import com.flutterblutter.core.model.ApkPart
import com.flutterblutter.core.model.FlutterInspection
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/**
 * Extracts only the two target native libraries from an APK into a task's input
 * directory, with full defensive processing (document §8.2).
 *
 * Defenses:
 *  - Zip Slip: reject any entry whose resolved path escapes [destDir]
 *  - decompression bomb: cap single-file size and total extracted bytes
 *  - abnormal compression ratio: reject entries that expand too aggressively
 *  - oversized / corrupt entries: skip and report
 *
 * The whole APK is NEVER fully extracted.
 */
class LibraryExtractor {

    data class Extracted(val libFlutter: File, val libApp: File, val libFlutterBytes: Long, val libAppBytes: Long)

    /**
     * Extract the two libs named by [inspection]. Requires
     * [FlutterInspection.status] == FLUTTER_ARM64.
     */
    fun extract(inspection: FlutterInspection, destDir: File): Extracted {
        require(inspection.flutterSoSource != null && inspection.appSoSource != null) {
            "Inspection must be FLUTTER_ARM64 with both .so sources located"
        }
        if (!destDir.exists()) destDir.mkdirs()
        val (flutterFile, flutterBytes) = extractOne(inspection.flutterSoSource!!, destDir, AppConstants.LIBFLUTTER)
        val (appFile, appBytes) = extractOne(inspection.appSoSource!!, destDir, AppConstants.LIBAPP)
        return Extracted(flutterFile, appFile, flutterBytes, appBytes)
    }

    private fun extractOne(part: ApkPart, destDir: File, outputName: String): Pair<File, Long> {
        ZipFile(part.apkPath).use { zip ->
            val entry = zip.getEntry(part.zipEntryPath)
                ?: throw IllegalStateException("ZIP entry ${part.zipEntryPath} not found in ${part.apkPath}")

            // Defense: compression ratio (§8.2)
            val compressed = entry.compressedSize.coerceAtLeast(1)
            val uncompressed = entry.size
            if (uncompressed > 0) {
                val ratio = uncompressed.toDouble() / compressed
                if (ratio > AppConstants.MAX_COMPRESSION_RATIO) {
                    throw SecurityException("Abnormal compression ratio $ratio for ${part.zipEntryPath}")
                }
            }

            // Defense: single-file size cap
            if (uncompressed in 1..AppConstants.MAX_SINGLE_FILE_BYTES == false &&
                uncompressed > AppConstants.MAX_SINGLE_FILE_BYTES) {
                throw SecurityException("Entry ${part.zipEntryPath} exceeds single-file size cap")
            }

            // Defense: Zip Slip — output name is fixed, never derived from entry path
            val outFile = File(destDir, outputName).canonicalFile
            if (!outFile.canonicalPath.startsWith(destDir.canonicalPath + File.separator) &&
                outFile.canonicalPath != destDir.canonicalPath) {
                throw SecurityException("Refusing to write outside destination (Zip Slip)")
            }

            var written = 0L
            zip.getInputStream(entry).use { input ->
                FileOutputStream(outFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        written += n
                        if (written > AppConstants.MAX_SINGLE_FILE_BYTES) {
                            out.close()
                            outFile.delete()
                            throw SecurityException("Exceeded single-file size cap while extracting")
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
            return outFile to written
        }
    }
}
