package com.flutterblutter.engine.jni

import com.flutterblutter.engine.api.LogCallback
import com.flutterblutter.engine.api.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.system.measureTimeMillis

/** Tests Git smart-HTTP endpoints rather than ordinary download pages. */
internal class GitHubMirrorSelector {
    suspend fun availableMirrors(onLog: LogCallback): List<GitHubMirror> = coroutineScope {
        onLog.onLog(LogLevel.INFO, "正在探测 GitHub 下载通道（${GitHubMirrorPolicy.candidates.size} 个）")
        GitHubMirrorPolicy.candidates.map { mirror ->
            async(Dispatchers.IO) { probe(mirror, onLog) }
        }.awaitAll()
            .filterNotNull()
            .sortedBy { it.elapsedMs }
            .also { available ->
                if (available.isEmpty()) {
                    onLog.onLog(LogLevel.WARN, "没有可用的 GitHub 下载通道")
                } else {
                    onLog.onLog(LogLevel.INFO, "已选择 GitHub 通道：${available.first().mirror.label}")
                }
            }
            .map { it.mirror }
    }

    private suspend fun probe(mirror: GitHubMirror, onLog: LogCallback): ProbeResult? = withContext(Dispatchers.IO) {
        var valid = false
        val elapsed = measureTimeMillis {
            runCatching {
                val connection = (URL(mirror.urlFor(PROBE_REPOSITORY)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/x-git-upload-pack-advertisement")
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                }
                try {
                    val status = connection.responseCode
                    if (status !in 200..299) return@runCatching
                    val contentType = connection.contentType.orEmpty()
                    val buffer = CharArray(BODY_SAMPLE_SIZE)
                    val body = connection.inputStream.bufferedReader().use { reader ->
                        val size = reader.read(buffer)
                        if (size > 0) String(buffer, 0, size) else ""
                    }
                    // A mirror is useful only when it advertises Git upload-pack.
                    valid = "git-upload-pack" in contentType || "git-upload-pack" in body
                } finally {
                    connection.disconnect()
                }
            }
        }
        if (valid) {
            onLog.onLog(LogLevel.INFO, "GitHub 通道可用：${mirror.label}，${elapsed} ms")
            ProbeResult(mirror, elapsed)
        } else {
            onLog.onLog(LogLevel.WARN, "GitHub 通道不可用：${mirror.label}")
            null
        }
    }

    private data class ProbeResult(val mirror: GitHubMirror, val elapsedMs: Long)

    private companion object {
        const val CONNECT_TIMEOUT_MS = 3_000
        const val READ_TIMEOUT_MS = 5_000
        const val BODY_SAMPLE_SIZE = 256
        const val PROBE_REPOSITORY = "https://github.com/dedshit/blutter-termux.git/info/refs?service=git-upload-pack"
    }
}

internal data class GitHubMirror(
    val label: String,
    val baseUrl: String,
) {
    fun urlFor(githubUrl: String): String = GitHubMirrorPolicy.urlFor(this, githubUrl)
}

/** Fixed, reviewed endpoints only. Do not accept arbitrary proxy addresses from the network. */
internal object GitHubMirrorPolicy {
    val candidates = listOf(
        GitHubMirror("GitHub 官方", "https://github.com/"),
        GitHubMirror("v6.gh-proxy.org", "https://v6.gh-proxy.org/https://github.com/"),
        GitHubMirror("ghproxy.imciel.com", "https://ghproxy.imciel.com/https://github.com/"),
        GitHubMirror("xget.xi-xu.me", "https://xget.xi-xu.me/gh/"),
        GitHubMirror("github-proxy.memory-echoes.cn", "https://github-proxy.memory-echoes.cn/https://github.com/"),
        GitHubMirror("gh.llkk.cc", "https://gh.llkk.cc/https://github.com/"),
        GitHubMirror("ghproxy.net", "https://ghproxy.net/https://github.com/"),
        GitHubMirror("gh-proxy.com", "https://gh-proxy.com/https://github.com/"),
    )

    fun urlFor(mirror: GitHubMirror, githubUrl: String): String {
        require(githubUrl.startsWith(GITHUB_BASE)) { "Only GitHub URLs can use a mirror" }
        return mirror.baseUrl + githubUrl.removePrefix(GITHUB_BASE)
    }

    private const val GITHUB_BASE = "https://github.com/"
}
