package com.flutterblutter.engine.jni

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.flutterblutter.core.model.AnalysisErrorCode
import com.flutterblutter.engine.api.EngineBuildEvent
import com.flutterblutter.engine.api.EngineBuildStage
import com.flutterblutter.engine.api.EngineDescriptor
import com.flutterblutter.engine.api.EngineManager
import com.flutterblutter.engine.api.EnginePrepareException
import com.flutterblutter.engine.api.EngineOrigin
import com.flutterblutter.engine.api.EngineTarget
import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.LogLevel
import com.flutterblutter.engine.api.compatibleVersionGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

class DefaultEngineManager(
    private val context: Context,
    private val runtime: MiniTermuxRuntime = MiniTermuxRuntime(context),
) : EngineManager {
    private val buildMutex = Mutex()
    private val sourceDir: File get() = runtime.actualPath("/data/data/com.termux/files/home/blutter-termux")
    private val cacheDir: File get() = runtime.actualPath("/data/data/com.termux/files/home/.blutter-engines")

    override fun resolve(target: EngineTarget): EngineDescriptor? {
        val compiled = compiledEngines()
        return compiled.firstOrNull { it.dartVersion == target.dartVersion && matchesTarget(it, target) }
            ?: compiled.firstOrNull { matchesTarget(it, target) }
    }

    override suspend fun ensureEngine(
        target: EngineTarget,
        libDir: String,
        onEvent: (EngineBuildEvent) -> Unit,
        onLog: LogCallback,
    ): EngineDescriptor = buildMutex.withLock {
        resolve(target)?.let { return@withLock it }
        require(target.abi == "arm64-v8a" || target.abi == "arm64") {
            "Mini Termux compiler currently supports arm64 only"
        }

        onEvent(EngineBuildEvent(EngineBuildStage.INSTALL_TOOLCHAIN, 0.0, "正在准备内置编译环境"))
        try {
            runtime.ensureInstalled { fraction ->
                onEvent(EngineBuildEvent(EngineBuildStage.INSTALL_TOOLCHAIN, fraction, "正在解压内置编译环境"))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw EnginePrepareException(
                AnalysisErrorCode.TOOLCHAIN_INSTALL_FAILED,
                "内置编译环境安装失败：${error.message ?: error::class.java.simpleName}",
                error,
            )
        }
        onEvent(EngineBuildEvent(EngineBuildStage.INSTALL_TOOLCHAIN, 1.0, "内置编译环境已就绪"))

        val workspace = File(libDir).parentFile ?: File(libDir)
        if (!hasNetworkConnection()) {
            throw EnginePrepareException(AnalysisErrorCode.NETWORK_UNAVAILABLE, "当前没有可用网络连接")
        }
        val mirrors = GitHubMirrorSelector().availableMirrors(onLog)
        if (mirrors.isEmpty()) {
            throw EnginePrepareException(
                AnalysisErrorCode.SOURCE_FETCH_FAILED,
                "无法连接 GitHub 或已配置的下载通道，请检查网络后重试",
            )
        }
        prepareBlutterSource(workspace, mirrors, onEvent, onLog)

        val output = File(workspace, "engine-bootstrap-output").apply {
            deleteRecursively()
            mkdirs()
        }
        onEvent(EngineBuildEvent(EngineBuildStage.FETCH_DART_SOURCE, null, "正在获取 Dart ${target.dartVersion} 源码"))
        val stageLog = LogCallback { level, message ->
            onLog.onLog(level, message)
            classifyBuildLine(message)?.let(onEvent)
        }
        val exit = try {
            runtime.run(
                listOf(
                    "$PREFIX/bin/python3",
                    "$SOURCE_PATH/blutter.py",
                    "/workspace/input",
                    "/workspace/${output.name}",
                ),
                workspace,
                stageLog,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw EnginePrepareException(
                AnalysisErrorCode.ENGINE_BUILD_FAILED,
                "blutter 引擎编译无法启动：${error.message ?: error::class.java.simpleName}",
                error,
            )
        }
        if (exit != 0) {
            throw EnginePrepareException(AnalysisErrorCode.ENGINE_BUILD_FAILED, "blutter 引擎编译失败，退出码 $exit")
        }

        val generated = File(sourceDir, "bin").listFiles()
            .orEmpty()
            .mapNotNull { file -> GENERATED_ENGINE.matchEntire(file.name)?.let { it.groupValues[1] to file } }
            .filter { (version, _) -> compatibleVersionGroup(version) == compatibleVersionGroup(target.dartVersion) }
            .maxByOrNull { (_, file) -> file.lastModified() }
            ?: throw EnginePrepareException(
                AnalysisErrorCode.ENGINE_BUILD_FAILED,
                "编译完成但未找到 Dart ${target.dartVersion} 引擎",
            )

        cacheDir.mkdirs()
        val key = target.compatibilityKey.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destination = File(cacheDir, "blutter_$key")
        val partial = File(cacheDir, "${destination.name}.part")
        generated.second.copyTo(partial, overwrite = true)
        partial.setExecutable(true, false)
        if (partial.length() <= 0L) {
            throw EnginePrepareException(AnalysisErrorCode.ENGINE_BUILD_FAILED, "生成的 blutter 引擎为空")
        }
        if (destination.exists()) destination.delete()
        if (!partial.renameTo(destination)) {
            throw EnginePrepareException(AnalysisErrorCode.ENGINE_BUILD_FAILED, "无法注册新引擎")
        }

        val descriptor = EngineDescriptor(
            id = "compiled-${generated.first}-${target.compatibilityKey}",
            dartVersion = generated.first,
            compatibilityKey = target.compatibilityKey,
            origin = EngineOrigin.COMPILED,
            executablePath = destination.absolutePath,
            sourceCommit = readSourceCommit(),
        )
        writeDescriptor(descriptor, target.compressedPointers)
        output.deleteRecursively()
        cleanupBuildArtifacts(generated.first, generated.second)
        onEvent(EngineBuildEvent(EngineBuildStage.BUILD_BLUTTER, 1.0, "Dart ${target.dartVersion} 引擎已缓存"))
        descriptor
    }

    override suspend fun execute(
        engine: EngineDescriptor,
        libAppPath: String,
        outputDir: String,
        onLog: LogCallback,
    ): Int {
        val executable = File(engine.executablePath)
        executable.setExecutable(true, false)
        val workspace = File(libAppPath).parentFile?.parentFile ?: File(libAppPath).parentFile
        return runtime.run(
            listOf(
                runtime.virtualPath(executable),
                "-i", "/workspace/input/${File(libAppPath).name}",
                "-o", "/workspace/output",
            ),
            requireNotNull(workspace),
            onLog,
        )
    }

    private suspend fun prepareBlutterSource(
        workspace: File,
        mirrors: List<GitHubMirror>,
        onEvent: (EngineBuildEvent) -> Unit,
        onLog: LogCallback,
    ) {
        onEvent(EngineBuildEvent(EngineBuildStage.FETCH_BLUTTER_SOURCE, null, "正在更新 blutter-termux"))
        var lastFailure: Throwable? = null
        for (mirror in mirrors) {
            onLog.onLog(LogLevel.INFO, "正在通过 ${mirror.label} 获取 blutter-termux 源码")
            try {
                runtime.configureGitHubMirror(mirror)
                if (File(sourceDir, ".git").isDirectory) {
                    // Origin remains canonical; the private insteadOf rule chooses the mirror.
                    checkCommand(listOf("$PREFIX/bin/git", "-C", SOURCE_PATH, "remote", "set-url", "origin", BLUTTER_REPOSITORY), workspace, onLog)
                    checkCommand(listOf("$PREFIX/bin/git", "-C", SOURCE_PATH, "fetch", "--depth", "1", "origin", "main"), workspace, onLog)
                    checkCommand(listOf("$PREFIX/bin/git", "-C", SOURCE_PATH, "reset", "--hard", "origin/main"), workspace, onLog)
                } else {
                    sourceDir.deleteRecursively()
                    sourceDir.parentFile?.mkdirs()
                    checkCommand(listOf("$PREFIX/bin/git", "clone", "--depth", "1", BLUTTER_REPOSITORY, SOURCE_PATH), workspace, onLog)
                }
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastFailure = error
                onLog.onLog(LogLevel.WARN, "${mirror.label} 获取失败，正在尝试下一条通道")
                if (!File(sourceDir, ".git").isDirectory) sourceDir.deleteRecursively()
            }
        }
        throw EnginePrepareException(
            AnalysisErrorCode.SOURCE_FETCH_FAILED,
            "所有 GitHub 下载通道均无法获取 blutter-termux 源码",
            lastFailure,
        )
    }

    private suspend fun checkCommand(command: List<String>, workspace: File, onLog: LogCallback) {
        val exit = runtime.run(command, workspace, onLog)
        if (exit != 0) throw IllegalStateException("命令退出码 $exit")
    }

    private fun hasNetworkConnection(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun compiledEngines(): List<EngineDescriptor> = cacheDir.listFiles().orEmpty()
        .filter { it.extension == "json" }
        .mapNotNull { file -> runCatching { parseDescriptor(file.readText()) }.getOrNull() }
        .filter { File(it.executablePath).isFile }

    private fun matchesTarget(descriptor: EngineDescriptor, target: EngineTarget): Boolean =
        compatibleVersionGroup(descriptor.dartVersion) == compatibleVersionGroup(target.dartVersion) &&
            descriptor.compatibilityKey.endsWith(if (target.compressedPointers) "-compressed" else "-uncompressed")

    private fun classifyBuildLine(line: String): EngineBuildEvent? {
        if ("Cloning into" in line || "Receiving objects" in line || "remote:" in line) {
            return EngineBuildEvent(EngineBuildStage.FETCH_DART_SOURCE, null, line)
        }
        val ninja = NINJA_PROGRESS.find(line)
        if (ninja != null) {
            val current = ninja.groupValues[1].toDoubleOrNull() ?: return null
            val total = ninja.groupValues[2].toDoubleOrNull()?.takeIf { it > 0 } ?: return null
            val stage = if ("dartvm" in line.lowercase() || "runtime/" in line.lowercase()) {
                EngineBuildStage.BUILD_DART_VM
            } else {
                EngineBuildStage.BUILD_BLUTTER
            }
            return EngineBuildEvent(stage, current / total, line)
        }
        return when {
            "dartvm" in line.lowercase() -> EngineBuildEvent(EngineBuildStage.BUILD_DART_VM, null, line)
            "blutter" in line.lowercase() && ("building" in line.lowercase() || "linking" in line.lowercase()) ->
                EngineBuildEvent(EngineBuildStage.BUILD_BLUTTER, null, line)
            else -> null
        }
    }

    private fun writeDescriptor(descriptor: EngineDescriptor, compressedPointers: Boolean) {
        val json = JSONObject().apply {
            put("id", descriptor.id)
            put("dartVersion", descriptor.dartVersion)
            put("compatibilityKey", descriptor.compatibilityKey)
            put("origin", descriptor.origin.name)
            put("executablePath", descriptor.executablePath)
            putOpt("sourceCommit", descriptor.sourceCommit)
            put("compressedPointers", compressedPointers)
        }
        File(descriptor.executablePath + ".json").writeText(json.toString())
    }

    private fun parseDescriptor(text: String): EngineDescriptor {
        val json = JSONObject(text)
        return EngineDescriptor(
            id = json.getString("id"),
            dartVersion = json.getString("dartVersion"),
            compatibilityKey = json.getString("compatibilityKey"),
            origin = EngineOrigin.valueOf(json.getString("origin")),
            executablePath = json.getString("executablePath"),
            sourceCommit = json.optString("sourceCommit").takeIf { it.isNotBlank() },
        )
    }

    private fun readSourceCommit(): String? {
        val head = File(sourceDir, ".git/HEAD").takeIf { it.isFile }?.readText()?.trim() ?: return null
        if (!head.startsWith("ref: ")) return head
        return File(sourceDir, ".git/${head.removePrefix("ref: ")}").takeIf { it.isFile }?.readText()?.trim()
    }

    private fun cleanupBuildArtifacts(version: String, generatedEngine: File) {
        generatedEngine.delete()
        File(sourceDir, "dartsdk/v$version").deleteRecursively()
        File(sourceDir, "build").listFiles().orEmpty()
            .filter { version in it.name }
            .forEach(File::deleteRecursively)
        val dartLib = "dartvm${version}_android_arm64"
        File(sourceDir, "packages/lib/lib$dartLib.a").delete()
        File(sourceDir, "packages/lib/cmake/$dartLib").deleteRecursively()
        File(sourceDir, "packages/include/$dartLib").deleteRecursively()
    }

    companion object {
        private const val PREFIX = MiniTermuxRuntime.TERMUX_PREFIX
        private const val SOURCE_PATH = "/data/data/com.termux/files/home/blutter-termux"
        private const val BLUTTER_REPOSITORY = "https://github.com/dedshit/blutter-termux.git"
        private val GENERATED_ENGINE = Regex("""^blutter_dartvm(\d+\.\d+\.\d+)_android_arm64(?:_.*)?$""")
        private val NINJA_PROGRESS = Regex("""\[(\d+)/(\d+)]""")
    }
}
