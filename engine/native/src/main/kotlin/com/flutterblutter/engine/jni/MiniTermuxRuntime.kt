package com.flutterblutter.engine.jni

import android.content.Context
import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

class MiniTermuxRuntime(private val context: Context) {
    private val installBase = File(context.filesDir, "mini_termux/$TOOLCHAIN_ID")
    val rootDir = File(installBase, "root")
    val prefixDir = File(rootDir, TERMUX_PREFIX.removePrefix("/"))
    private val marker = File(installBase, ".installed")

    fun isInstalled(): Boolean = marker.readTextOrNull() == TOOLCHAIN_ID &&
        File(prefixDir, "bin/proot").isFile && File(prefixDir, "bin/clang++").isFile

    suspend fun ensureInstalled(onProgress: (Double?) -> Unit) = withContext(Dispatchers.IO) {
        if (isInstalled()) return@withContext
        val staging = File(installBase.parentFile, "$TOOLCHAIN_ID.installing")
        staging.deleteRecursively()
        val stagingRoot = File(staging, "root")
        val stagingPrefix = File(stagingRoot, TERMUX_PREFIX.removePrefix("/"))
        stagingPrefix.mkdirs()
        listOf("system", "apex", "vendor", "dev", "proc", "sys", "linkerconfig").forEach {
            File(stagingRoot, it).mkdirs()
        }
        File(stagingRoot, "linkerconfig/ld.config.txt").writeText(MINI_TERMUX_LINKER_CONFIG)

        context.assets.open(ROOTFS_ASSET).use { asset ->
            ZipInputStream(asset.buffered()).use { zip ->
                var entry = zip.nextEntry
                var extracted = 0L
                while (entry != null) {
                    coroutineContext.ensureActive()
                    val target = File(stagingPrefix, entry.name).canonicalFile
                    require(target.path.startsWith(stagingPrefix.canonicalPath + File.separator)) {
                        "Unsafe rootfs entry: ${entry.name}"
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { output -> zip.copyTo(output) }
                        extracted += target.length()
                        // ZipInputStream does not expose Unix mode bits on Android.
                        // The rootfs is private to this app, so restore execute access
                        // for all payload files to cover bin/, libexec/ and scripts.
                        target.setExecutable(true, false)
                    }
                    if (extracted % (32L * 1024L * 1024L) < 1024L * 1024L) onProgress(null)
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        restoreSymlinks(stagingPrefix)
        File(stagingRoot, "data/data/com.termux/files/home").mkdirs()
        File(stagingPrefix, "tmp").mkdirs()
        File(staging, ".installed").writeText(TOOLCHAIN_ID)

        installBase.deleteRecursively()
        check(staging.renameTo(installBase)) { "Unable to activate Mini Termux toolchain" }
        cleanupOldToolchains()
        onProgress(1.0)
    }

    /** Delete inactive versioned toolchains after activating the current rootfs. */
    private fun cleanupOldToolchains() {
        val parent = installBase.parentFile ?: return
        parent.listFiles { dir ->
            dir.isDirectory &&
                dir.name != TOOLCHAIN_ID &&
                dir.name.endsWith(".installing").not() &&
                !File(dir, ACTIVE_MARKER).exists()
        }?.forEach { runCatching { it.deleteRecursively() } }
    }

    suspend fun run(
        arguments: List<String>,
        workspace: File,
        onLog: LogCallback,
    ): Int = withContext(Dispatchers.IO) {
        check(isInstalled()) { "Mini Termux is not installed" }
        workspace.mkdirs()
        val proot = File(prefixDir, "bin/proot").apply { setExecutable(true, false) }
        val command = mutableListOf(
            proot.absolutePath,
            "--link2symlink",
            "-0",
            "-r", rootDir.absolutePath,
        )
        // Do not bind the host's /linkerconfig: recent Android releases deny
        // this mount to app UIDs. The rootfs instead contains its own valid
        // linker configuration for Termux executables.
        listOf("/system", "/apex", "/vendor", "/dev", "/proc", "/sys").forEach { path ->
            if (File(path).exists()) command += listOf("-b", path)
        }
        command += listOf(
            "-b", "${workspace.absolutePath}:/workspace",
            "-w", "/workspace",
            "$TERMUX_PREFIX/bin/env",
            "-i",
            "HOME=/data/data/com.termux/files/home",
            "PREFIX=$TERMUX_PREFIX",
            "TMPDIR=$TERMUX_PREFIX/tmp",
            "PATH=$TERMUX_PREFIX/bin",
            "LD_LIBRARY_PATH=$TERMUX_PREFIX/lib",
            "LANG=C.UTF-8",
            "PYTHONUNBUFFERED=1",
            "GIT_TERMINAL_PROMPT=0",
        )
        command += arguments

        val process = ProcessBuilder(command)
            .directory(workspace)
            .redirectErrorStream(false)
            .apply {
                environment()["LD_LIBRARY_PATH"] = File(prefixDir, "lib").absolutePath
                environment()["PROOT_TMP_DIR"] = File(installBase, "proot_tmp").apply { mkdirs() }.absolutePath
                environment()["PROOT_LOADER"] = File(prefixDir, "libexec/proot/loader").absolutePath
                File(prefixDir, "libexec/proot/loader32").takeIf { it.isFile }?.let {
                    environment()["PROOT_LOADER_32"] = it.absolutePath
                }
                environment()["PROOT_NO_SECCOMP"] = "1"
            }
            .start()
        val processPid = process.childPid()
        processPid?.let(TaskRuntimeMetricsMonitor::onProcessStarted)
        val activeMarker = File(installBase, ACTIVE_MARKER)
        try {
            activeMarker.writeText(System.currentTimeMillis().toString())
            coroutineScope {
                val stdout = async(Dispatchers.IO) {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { onLog.onLog(LogLevel.INFO, it) }
                    }
                }
                val stderr = async(Dispatchers.IO) {
                    process.errorStream.bufferedReader().useLines { lines ->
                        lines.forEach { line -> onLog.onLog(stderrLogLevel(line), line) }
                    }
                }
                val exit = runInterruptible(Dispatchers.IO) { process.waitFor() }
                stdout.await()
                stderr.await()
                exit
            }
        } finally {
            // Cooperative cancel (item #2): proot forks clang++/python/ninja etc.
            // Terminating only the top process leaks those children. Walk the whole
            // process tree and tear it down so cancelled builds free CPU and file handles.
            killProcessTree(process)
            processPid?.let(TaskRuntimeMetricsMonitor::onProcessFinished)
            activeMarker.delete()
        }
    }

    /**
     * Destroy a process and all of its descendants (graceful then forceful).
     *
     * `ProcessHandle` (Java 9) only ships on Android API 34+, so it is invoked by
     * reflection to keep this compiling on minSdk 26. On older Android we fall back
     * to destroying only the top-level process.
     */
    private fun killProcessTree(root: Process) {
        val handle = reflectiveToHandle(root)
        if (handle != null) {
            val toKill = reflectiveDescendants(handle) + handle
            toKill.forEach { h -> reflectiveCall(h, "destroy") }
            Thread.sleep(200)
            toKill.forEach { h -> reflectiveCall(h, "destroyForcibly") }
        }
        if (root.isAlive) runCatching { root.destroyForcibly() }
    }

    private fun reflectiveToHandle(process: Process): Any? {
        // Process.toHandle() exists on API 34+; resolve by reflection.
        return runCatching {
            process.javaClass.getMethod("toHandle").invoke(process)
        }.getOrNull()
    }

    private fun reflectiveDescendants(handle: Any): List<Any> {
        // ProcessHandle.descendants() returns a Stream<ProcessHandle>.
        return runCatching {
            val stream = handle.javaClass.getMethod("descendants").invoke(handle)
            val list = mutableListOf<Any>()
            stream?.let {
                val iterator = it.javaClass.getMethod("iterator").invoke(it)
                val hasNext = iterator.javaClass.getMethod("hasNext")
                val next = iterator.javaClass.getMethod("next")
                while (hasNext.invoke(iterator) as Boolean) {
                    next.invoke(iterator)?.let(list::add)
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun reflectiveCall(target: Any, method: String) {
        runCatching { target.javaClass.getMethod(method).invoke(target) }
    }

    /** Process.pid() is not exposed by Android's API 26 stubs, despite newer runtimes having it. */
    private fun Process.childPid(): Int? {
        val methodPid = runCatching {
            (javaClass.getMethod("pid").invoke(this) as Number).toInt()
        }.getOrNull()
        if (methodPid != null && methodPid > 0) return methodPid

        val fieldPid = runCatching {
            (javaClass.getDeclaredField("pid").apply { isAccessible = true }.get(this) as Number).toInt()
        }.getOrNull()
        if (fieldPid != null && fieldPid > 0) return fieldPid

        return PROCESS_PID.find(toString())?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun actualPath(virtualPath: String): File = File(rootDir, virtualPath.removePrefix("/"))

    fun virtualPath(actualFile: File): String {
        val relative = actualFile.canonicalFile.relativeTo(rootDir.canonicalFile).invariantSeparatorsPath
        return "/$relative"
    }

    /** The private Git rule also applies to Dart SDK clones launched by blutter.py. */
    internal fun configureGitHubMirror(mirror: GitHubMirror?) {
        val config = actualPath("/data/data/com.termux/files/home/.gitconfig")
        if (mirror == null || mirror.baseUrl == "https://github.com/") {
            config.delete()
            return
        }
        require(mirror.baseUrl.startsWith("https://") && !mirror.baseUrl.any { it == '\n' || it == '\r' || it == '"' }) {
            "Invalid GitHub mirror URL"
        }
        config.parentFile?.mkdirs()
        val content = """
            # Managed by FlutterBlutter. This rootfs belongs only to this app.
            [url "${mirror.baseUrl}"]
                insteadOf = https://github.com/
        """.trimIndent() + "\n"
        val partial = File(config.parentFile, "${config.name}.part")
        partial.writeText(content)
        if (config.exists() && !config.delete()) error("Unable to replace Mini Termux Git configuration")
        if (!partial.renameTo(config)) error("Unable to activate Mini Termux Git configuration")
    }

    private fun restoreSymlinks(prefix: File) {
        val manifest = File(prefix, "SYMLINKS.txt")
        if (!manifest.isFile) return
        manifest.forEachLine { line ->
            val split = line.indexOf(SYMLINK_SEPARATOR)
            if (split <= 0) return@forEachLine
            val targetText = line.substring(0, split)
            val linkText = line.substring(split + 1).removePrefix("./")
            val link = File(prefix, linkText)
            link.parentFile?.mkdirs()
            runCatching {
                if (link.exists() || java.nio.file.Files.isSymbolicLink(link.toPath())) link.delete()
                java.nio.file.Files.createSymbolicLink(link.toPath(), java.nio.file.Paths.get(targetText))
            }
        }
    }

    private fun File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()

    companion object {
        /** Git deliberately renders transfer progress on stderr; it is not a warning. */
        internal fun stderrLogLevel(line: String): LogLevel {
            val normalized = line.trimStart()
            return if (GIT_PROGRESS_PREFIXES.any(normalized::startsWith)) LogLevel.INFO else LogLevel.WARN
        }

        const val TOOLCHAIN_ID = "termux-aarch64-2026.08.04-r4"
        const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
        private const val ROOTFS_ASSET = "toolchain/mini-termux-rootfs.zip"
        private const val ACTIVE_MARKER = ".active"
        private const val SYMLINK_SEPARATOR = '\u2190'
        private val PROCESS_PID = Regex("""pid=(\\d+)""")
        private val GIT_PROGRESS_PREFIXES = listOf(
            "Cloning into ",
            "remote: Enumerating objects:",
            "remote: Counting objects:",
            "remote: Compressing objects:",
            "remote: Total ",
            "Receiving objects:",
            "Resolving deltas:",
            "Updating files:",
            "Updating index flags:",
        )
        private const val MINI_TERMUX_LINKER_CONFIG = """
            # Generated for FlutterBlutter's private Mini Termux rootfs.
            # A non-isolated namespace lets the compiler use its own libraries
            # while retaining Android's system and APEX runtime libraries.
            dir.termux = /data/data/com.termux/files/usr/

            [termux]
            namespace.default.isolated = false
            namespace.default.search.paths = /data/data/com.termux/files/usr/lib:/system/${'$'}{LIB}:/system_ext/${'$'}{LIB}:/product/${'$'}{LIB}:/vendor/${'$'}{LIB}:/odm/${'$'}{LIB}:/apex/com.android.runtime/${'$'}{LIB}/bionic
            namespace.default.permitted.paths = /data:/system:/system_ext:/product:/vendor:/odm:/apex
        """
    }
}
