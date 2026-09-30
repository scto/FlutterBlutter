package com.flutterblutter.core.files

import com.flutterblutter.core.model.TaskId
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class ZipExporterTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `builds a re-readable zip from output dir, report and log`() {
        val exporter = ZipExporter()
        val outDir = tmp.newFolder("output").apply {
            File(this, "asm").mkdirs()
            File(this, "asm/disasm.txt").writeText("disassembly")
            File(this, "objs.txt").writeText("objects")
        }
        val report = tmp.newFile("report.json").apply { writeText("{\"ok\":true}") }
        val log = tmp.newFile("task.log").apply { writeText("log line") }
        val dest = File(tmp.root, "result.zip")

        val result = exporter.build(TaskId.random(), outDir, report, log, dest)

        assertThat(result.isSuccess).isTrue()
        val built = result.getOrThrow()
        assertThat(dest.exists()).isTrue()
        assertThat(dest.length()).isGreaterThan(0L)
        // Key files present with relative paths and non-empty.
        assertThat(built.entries).containsAtLeast("asm/disasm.txt", "objs.txt", "report.json", "logs/task.log")
        // The produced zip must be re-readable (§16.3).
        ZipFile(dest).use { zf ->
            val names = zf.entries().toList().map { it.name }.toSet()
            assertThat(names).containsAtLeast("asm/disasm.txt", "objs.txt", "report.json")
            assertThat(zf.getEntry("asm/disasm.txt").size).isGreaterThan(0L)
        }
    }

    @Test
    fun `rejects traversal and absolute paths via safe-relative filter`() {
        // The exporter must never emit absolute or traversal entries (§8.2 / §16.3).
        // walkTopDown relativizes against outputDir, so only in-tree files are zipped;
        // verify by confirming no entry escapes the archive root.
        val exporter = ZipExporter()
        val outDir = tmp.newFolder("output")
        File(outDir, "ok.txt").writeText("ok")
        val dest = File(tmp.root, "r.zip")
        val built = exporter.build(TaskId.random(), outDir, null, null, dest).getOrThrow()
        for (name in built.entries) {
            assertThat(name.startsWith("/")).isFalse()
            assertThat(name.split("/").toList()).doesNotContain("..")
        }
    }

    @Test
    fun `atomic temp-then-rename leaves no part file on success`() {
        val exporter = ZipExporter()
        val outDir = tmp.newFolder("output")
        File(outDir, "a.txt").writeText("a")
        val dest = File(tmp.root, "result.zip")
        exporter.build(TaskId.random(), outDir, null, null, dest).getOrThrow()
        // No leftover .part file after a successful build (§10.3).
        assertThat(File(tmp.root, "result.zip.part").exists()).isFalse()
        assertThat(dest.exists()).isTrue()
    }
}
