package com.flutterblutter.core.files

import com.flutterblutter.core.model.FlutterStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ApkZipInspectorTunNetTest {

    @Test
    fun `detects TunNet sample dart metadata when local sample is present`() {
        val sample = File("D:/blutterandroid/TunNet_0.1.7.apk")
        assumeTrue("local TunNet sample APK is not present", sample.isFile)

        val inspector = ApkZipInspector()
        val phase1 = inspector.inspectPhase1(sample.absolutePath)
        val phase2 = inspector.inspectPhase2(phase1)

        assertThat(phase2.status).isEqualTo(FlutterStatus.FLUTTER_ARM64)
        assertThat(phase2.abi).isEqualTo("arm64-v8a")
        assertThat(phase2.dartVersion).isEqualTo("3.12.1")
        assertThat(phase2.snapshotHash).isEqualTo("ace654289f5abc240509fc941453ebc5")
        assertThat(phase2.compressedPointers).isTrue()
        assertThat(phase2.diagnostics.joinToString("\n")).contains("Snapshot hash: ace654289f5abc240509fc941453ebc5")
        assertThat(phase2.diagnostics.joinToString("\n")).contains("compressed-pointers")
        assertThat(phase2.diagnostics.joinToString("\n")).contains("Target: android arm64")
    }
}
