package com.flutterblutter.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AnalysisErrorCodeTest {

    @Test
    fun `all codes round-trip through their string codes`() {
        val codes = AnalysisErrorCode.entries
        assertThat(codes).hasSize(21)
        for (code in codes) {
            val resolved = AnalysisErrorCode.fromCode(code.code)
            assertThat(resolved).isEqualTo(code)
        }
    }

    @Test
    fun `unknown code resolves to null`() {
        assertThat(AnalysisErrorCode.fromCode("NOPE")).isNull()
    }
}
