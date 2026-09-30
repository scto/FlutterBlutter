package com.flutterblutter.engine.jni

import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.roundToInt

/**
 * Tracks the whole local process tree started for a Mini Termux command. The
 * compiler and Blutter run below Proot, so Android's app-process counters do
 * not describe the resource use users care about during analysis.
 */
object TaskRuntimeMetricsMonitor {
    private val roots = mutableSetOf<Int>()
    private val lock = Any()
    private var previousCpuTicks: Long? = null
    private var previousElapsedMs: Long? = null
    private val clockTicksPerSecond = runCatching {
        Os.sysconf(OsConstants._SC_CLK_TCK).coerceAtLeast(1L)
    }.getOrDefault(DEFAULT_CLOCK_TICKS_PER_SECOND)

    private val _metrics = MutableStateFlow(TaskRuntimeMetrics())
    val metrics = _metrics.asStateFlow()

    fun onProcessStarted(pid: Int) = synchronized(lock) {
        roots += pid
        previousCpuTicks = null
        previousElapsedMs = null
        refreshLocked()
    }

    fun onProcessFinished(pid: Int) = synchronized(lock) {
        roots -= pid
        if (roots.isEmpty()) {
            previousCpuTicks = null
            previousElapsedMs = null
            _metrics.value = TaskRuntimeMetrics()
        } else {
            refreshLocked()
        }
    }

    /** Samples all live Proot descendants. Call once per UI refresh interval. */
    fun refresh() = synchronized(lock) { refreshLocked() }

    private fun refreshLocked() {
        val tree = processTree(roots)
        roots.retainAll(tree)
        if (tree.isEmpty()) {
            _metrics.value = TaskRuntimeMetrics()
            previousCpuTicks = null
            previousElapsedMs = null
            return
        }

        val processStats = tree.mapNotNull(::readProcessStat)
        val cpuTicks = processStats.sumOf { it.cpuTicks }
        val now = android.os.SystemClock.elapsedRealtime()
        val cpuPercent = previousCpuTicks?.let { previous ->
            val elapsed = (now - (previousElapsedMs ?: now)).coerceAtLeast(1L)
            ((cpuTicks - previous).coerceAtLeast(0L) * 100_000.0 / (elapsed * clockTicksPerSecond))
                .roundToInt()
                .coerceAtLeast(0)
        } ?: 0
        previousCpuTicks = cpuTicks
        previousElapsedMs = now

        val memoryKb = tree.sumOf(::readProcessMemoryKb)
        _metrics.value = TaskRuntimeMetrics(
            cpuPercent = cpuPercent,
            memoryMb = memoryKb / 1024L,
            processCount = tree.size,
        )
    }

    private fun processTree(rootPids: Set<Int>): Set<Int> {
        if (rootPids.isEmpty()) return emptySet()
        val parents = File("/proc").listFiles().orEmpty()
            .mapNotNull { directory -> directory.name.toIntOrNull()?.let { pid -> readProcessStat(pid)?.parentPid?.let { pid to it } } }
            .groupBy({ it.second }, { it.first })
        val result = rootPids.toMutableSet()
        val pending = ArrayDeque(rootPids)
        while (pending.isNotEmpty()) {
            parents[pending.removeFirst()].orEmpty().forEach { child ->
                if (result.add(child)) pending.addLast(child)
            }
        }
        return result
    }

    private fun readProcessMemoryKb(pid: Int): Long {
        // PSS apportions shared native libraries across processes. RSS is an
        // intentionally conservative fallback on Android builds that restrict smaps_rollup.
        val rollup = File("/proc/$pid/smaps_rollup")
        val pss = runCatching {
            rollup.useLines { lines -> lines.firstOrNull { it.startsWith("Pss:") } }
                ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
        }.getOrNull()
        if (pss != null) return pss
        return runCatching {
            File("/proc/$pid/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmRSS:") } }
                ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
                ?: 0L
        }.getOrDefault(0L)
    }

    internal fun readProcessStat(pid: Int): ProcStat? = runCatching {
        parseProcStat(File("/proc/$pid/stat").readText())
    }.getOrNull()

    internal fun parseProcStat(stat: String): ProcStat? {
        val closingName = stat.lastIndexOf(')')
        if (closingName < 0) return null
        val fields = stat.substring(closingName + 1).trim().split(Regex("\\s+"))
        // Fields after comm begin at field 3: ppid=4, utime=14, stime=15.
        if (fields.size < 13) return null
        val parentPid = fields[1].toIntOrNull() ?: return null
        val userTicks = fields[11].toLongOrNull() ?: return null
        val systemTicks = fields[12].toLongOrNull() ?: return null
        return ProcStat(parentPid, userTicks + systemTicks)
    }

    internal data class ProcStat(val parentPid: Int, val cpuTicks: Long)

    private const val DEFAULT_CLOCK_TICKS_PER_SECOND = 100L
}

data class TaskRuntimeMetrics(
    val cpuPercent: Int = 0,
    val memoryMb: Long = 0,
    val processCount: Int = 0,
)
