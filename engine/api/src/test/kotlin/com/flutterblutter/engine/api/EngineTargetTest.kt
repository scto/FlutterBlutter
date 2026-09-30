package com.flutterblutter.engine.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EngineTargetTest {
    @Test
    fun `known Dart minor versions share upstream compatibility group`() {
        assertThat(compatibleVersionGroup("3.6.1")).isEqualTo("3.6")
        assertThat(compatibleVersionGroup("3.6.2")).isEqualTo("3.6")
        assertThat(compatibleVersionGroup("3.0.2")).isEqualTo("3.0_aa")
        assertThat(compatibleVersionGroup("3.0.7")).isEqualTo("3.0_90")
    }

    @Test
    fun `new Dart versions use exact version`() {
        assertThat(compatibleVersionGroup("3.12.1")).isEqualTo("3.12.1")
        assertThat(compatibleVersionGroup("4.0.0")).isEqualTo("4.0.0")
    }

    @Test
    fun `cache key separates pointer modes and ABI`() {
        val compressed = EngineTarget("3.6.2", null, "arm64-v8a", true)
        val uncompressed = compressed.copy(compressedPointers = false)
        assertThat(compressed.compatibilityKey).isEqualTo("3.6-arm64-v8a-compressed")
        assertThat(uncompressed.compatibilityKey).isNotEqualTo(compressed.compatibilityKey)
    }
}
