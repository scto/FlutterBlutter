package com.flutterblutter.engine.jni

import com.flutterblutter.engine.api.LogLevel
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MiniTermuxRuntimeTest {
    @Test
    fun `git transfer output sent on stderr is informational`() {
        assertThat(MiniTermuxRuntime.stderrLogLevel("Receiving objects:  55% (1527/2881)"))
            .isEqualTo(LogLevel.INFO)
        assertThat(MiniTermuxRuntime.stderrLogLevel("remote: Counting objects: 100% (2881/2881), done."))
            .isEqualTo(LogLevel.INFO)
    }

    @Test
    fun `actual stderr warning remains a warning`() {
        assertThat(MiniTermuxRuntime.stderrLogLevel("warning: refs/tags/3.12.1 is not a commit!"))
            .isEqualTo(LogLevel.WARN)
    }
}
