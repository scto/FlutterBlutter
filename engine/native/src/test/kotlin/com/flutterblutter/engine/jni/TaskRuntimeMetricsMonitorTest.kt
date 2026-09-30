package com.flutterblutter.engine.jni

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TaskRuntimeMetricsMonitorTest {
    @Test
    fun `parses proc stat even when the command name contains spaces`() {
        val stat = "1234 (clang worker) R 99 1 2 3 4 5 6 7 8 9 432 68 0 0 0 0 0 0"

        val parsed = TaskRuntimeMetricsMonitor.parseProcStat(stat)

        assertThat(parsed?.parentPid).isEqualTo(99)
        assertThat(parsed?.cpuTicks).isEqualTo(500L)
    }

    @Test
    fun `rejects malformed proc stat`() {
        assertThat(TaskRuntimeMetricsMonitor.parseProcStat("not a stat record")).isNull()
    }
}
