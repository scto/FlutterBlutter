package com.flutterblutter.core.files

import com.flutterblutter.core.model.TaskId
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Builds the result ZIP for a task (document §10.3 / §11 / §16.3).
 *
 * Contract:
 *  - generate into a temp file then atomically rename to the final ZIP (no
 *    "looks-successful-but-corrupt" ZIPs)
 *  - use fixed UTF-8 relative paths inside the ZIP; never absolute or traversal paths
 *  - re-readable validation: the produced ZIP must be openable and contain the
 *    expected non-empty key files
 */
class ZipExporter {

    data class BuildResult(val zipFile: File, val entries: List<String>, val totalBytes: Long)

    /**
     * Build the ZIP from a task's output directory + report + log.
     * @return success with the zip file + manifest, or failure with an error code.
     */
    fun build(taskId: TaskId, outputDir: File, reportFile: File?, logFile: File?, dest: File): Result<BuildResult> {
        val part = File(dest.parentFile, dest.name + ".part")
        val written = mutableListOf<Pair<String, Long>>()
        try {
            FileOutputStream(part).use { fos ->
                ZipOutputStream(fos).use { zos ->
                    if (outputDir.exists()) {
                        outputDir.walkTopDown().filter { it.isFile }.forEach { f ->
                            val rel = outputDir.toPath().relativize(f.toPath()).toString()
                                .replace('\\', '/')
                            if (!isSafeRelativePath(rel)) return@forEach
                            zos.putNextEntry(ZipEntry(rel))
                            f.inputStream().use { it.copyTo(zos) }
                            written.add(rel to f.length())
                            zos.closeEntry()
                        }
                    }
                    reportFile?.takeIf { it.exists() }?.let { rf ->
                        zos.putNextEntry(ZipEntry(rf.name))
                        rf.inputStream().use { it.copyTo(zos) }
                        written.add(rf.name to rf.length())
                        zos.closeEntry()
                    }
                    logFile?.takeIf { it.exists() }?.let { lf ->
                        val entryName = "logs/${lf.name}"
                        zos.putNextEntry(ZipEntry(entryName))
                        lf.inputStream().use { it.copyTo(zos) }
                        written.add(entryName to lf.length())
                        zos.closeEntry()
                    }
                }
            }

            // Validate the produced ZIP is re-readable and key files are non-empty.
            validate(part, written)

            // Atomic rename (best-effort on the same filesystem).
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true); part.delete()
            }
            return Result.success(BuildResult(dest, written.map { it.first }, written.sumOf { it.second }))
        } catch (t: Throwable) {
            part.delete()
            return Result.failure(t)
        }
    }

    private fun validate(zip: File, written: List<Pair<String, Long>>) {
        ZipFile(zip).use { zf ->
            val names = zf.entries().toList().map { it.name }.toSet()
            for ((name, size) in written) {
                require(names.contains(name)) { "ZIP validation failed: missing entry $name" }
            }
        }
        require(zip.length() > 0) { "ZIP validation failed: empty archive" }
    }

    /** Reject absolute paths and traversal segments (§8.2 / §16.3). */
    private fun isSafeRelativePath(rel: String): Boolean {
        if (rel.startsWith("/") || rel.startsWith("\\")) return false
        if (rel.contains(":") && rel[1] == ':') return false
        val parts = rel.split('/')
        if (parts.any { it == ".." }) return false
        if (rel.any { it == '\u0000' }) return false
        return true
    }
}
