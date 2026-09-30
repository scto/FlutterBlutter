package com.flutterblutter.core.files

import com.flutterblutter.core.common.AppConstants
import com.flutterblutter.core.model.ApkPart
import com.flutterblutter.core.model.FlutterInspection
import com.flutterblutter.core.model.FlutterStatus
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

/**
 * Two-phase Flutter detection (document §8.1).
 *
 * Phase 1 — read only the ZIP central directory (cheap): locate
 *   lib/arm64-v8a/libflutter.so and lib/arm64-v8a/libapp.so, and note other ABIs.
 * Phase 2 — deep check on the selected target: ELF magic, ELF machine = AArch64,
 *   Dart version string.
 *
 * APKs are untrusted input; all reads are defensive (§8.2): Zip Slip, bad ZIPs,
 * oversized entries, abnormal compression ratios are handled by the caller and by
 * [LibraryExtractor].
 */
class ApkZipInspector(private val dartInfoProbe: DartInfoProbe = ElfDartInfoProbe()) {

    /**
     * Phase 1 only: inspect an APK's central directory and classify it.
     * Cheap — does not decompress anything.
     */
    fun inspectPhase1(apkPath: String): FlutterInspection {
        val diagnostics = mutableListOf<String>()
        try {
            ZipFile(apkPath).use { zip ->
                val entries = zip.entries().toList()
                val libEntries = entries.filter { it.name.startsWith("lib/") && it.name.endsWith(".so") }

                val arm64Flutter = findLib(libEntries, AppConstants.ARM64_ABI, AppConstants.LIBFLUTTER)
                val arm64App = findLib(libEntries, AppConstants.ARM64_ABI, AppConstants.LIBAPP)

                if (arm64Flutter != null && arm64App != null) {
                    val partFlutter = ApkPart(apkPath, arm64Flutter.name)
                    val partApp = ApkPart(apkPath, arm64App.name)
                    return FlutterInspection(
                        status = FlutterStatus.FLUTTER_ARM64,
                        abi = AppConstants.ARM64_ABI,
                        flutterSoSource = partFlutter,
                        appSoSource = partApp,
                        dartVersion = null, // resolved in phase 2
                        diagnostics = diagnostics,
                    )
                }

                // Maybe Flutter but wrong ABI / incomplete.
                val anyFlutter = libEntries.any { it.name.endsWith("/${AppConstants.LIBFLUTTER}") }
                val anyApp = libEntries.any { it.name.endsWith("/${AppConstants.LIBAPP}") }
                val otherAbis = libEntries
                    .map { it.name.split("/").getOrNull(1) }
                    .filterNotNull().distinct()
                    .filter { it != AppConstants.ARM64_ABI }

                val status = when {
                    anyFlutter && anyApp && otherAbis.isNotEmpty() -> {
                        diagnostics.add("Flutter libs present but only for ABI(s): $otherAbis")
                        FlutterStatus.FLUTTER_ABI_UNSUPPORTED
                    }
                    anyFlutter || anyApp -> {
                        diagnostics.add("Only one of libflutter.so/libapp.so present (incomplete)")
                        FlutterStatus.FLUTTER_SUSPECTED_INCOMPLETE
                    }
                    else -> FlutterStatus.NOT_FLUTTER
                }
                return FlutterInspection(
                    status = status,
                    abi = otherAbis.firstOrNull(),
                    flutterSoSource = null,
                    appSoSource = null,
                    dartVersion = null,
                    diagnostics = diagnostics,
                )
            }
        } catch (e: Exception) {
            diagnostics.add("Failed to read APK ZIP: ${e.message}")
            return FlutterInspection(
                status = FlutterStatus.UNPARSEABLE,
                abi = null,
                flutterSoSource = null,
                appSoSource = null,
                dartVersion = null,
                diagnostics = diagnostics,
            )
        }
    }

    /**
     * Phase 2: deep-check the already-located libs and extract Dart version.
     * @param inspection must be [FlutterStatus.FLUTTER_ARM64] from phase 1.
     */
    fun inspectPhase2(inspection: FlutterInspection): FlutterInspection {
        if (inspection.status != FlutterStatus.FLUTTER_ARM64) return inspection
        val diagnostics = inspection.diagnostics.toMutableList()
        val dartInfo = runCatching {
            val appPart = requireNotNull(inspection.appSoSource)
            val flutterPart = requireNotNull(inspection.flutterSoSource)
            dartInfoProbe.probe(
                libApp = readEntry(appPart),
                libFlutter = readEntry(flutterPart),
            )
        }.onFailure {
            diagnostics.add("Dart info extraction failed: ${it.message ?: it::class.java.simpleName}")
        }.getOrNull()
        return inspection.copy(
            dartVersion = dartInfo?.version,
            snapshotHash = dartInfo?.snapshotHash,
            snapshotFlags = dartInfo?.flags.orEmpty(),
            compressedPointers = dartInfo?.flags?.contains("compressed-pointers") ?: true,
            diagnostics = diagnostics.apply {
                dartInfo?.version?.let { add("Detected Dart version: $it") }
                    ?: add("Dart version not found in libflutter.so")
                dartInfo?.arch?.let { add("Target: ${dartInfo.osName ?: "unknown"} $it") }
                dartInfo?.snapshotHash?.let { add("Snapshot hash: $it") }
                if (!dartInfo?.flags.isNullOrEmpty()) {
                    add("Snapshot flags: ${dartInfo.flags.joinToString(" ")}")
                }
                if (!dartInfo?.engineIds.isNullOrEmpty()) {
                    add("Flutter engine hash: ${dartInfo.engineIds.joinToString(", ")}")
                }
            }.toList(),
        )
    }

    private fun readEntry(part: ApkPart): ByteArray {
        ZipFile(part.apkPath).use { zip ->
            val entry = zip.getEntry(part.zipEntryPath)
                ?: throw IllegalStateException("ZIP entry ${part.zipEntryPath} not found")
            val size = entry.size
            if (size > AppConstants.MAX_SINGLE_FILE_BYTES) {
                throw SecurityException("Entry ${part.zipEntryPath} exceeds single-file size cap")
            }
            zip.getInputStream(entry).use { input ->
                return input.readBytesLimited(AppConstants.MAX_SINGLE_FILE_BYTES)
            }
        }
    }

    private fun findLib(libEntries: List<java.util.zip.ZipEntry>, abi: String, name: String): java.util.zip.ZipEntry? {
        val target = "lib/$abi/$name"
        return libEntries.firstOrNull { it.name == target }
    }
}

data class DartInfo(
    val version: String?,
    val snapshotHash: String?,
    val flags: List<String>,
    val arch: String?,
    val osName: String?,
    val engineIds: List<String>,
)

/** Strategy interface for Dart metadata detection (§8.3, ported from blutter.py). */
fun interface DartInfoProbe {
    fun probe(libApp: ByteArray, libFlutter: ByteArray): DartInfo
}

/**
 * Extracts the same metadata as blutter-termux/extract_dart_info.py:
 * _kDartVmSnapshotData from libapp.so plus engine/version data from libflutter.so.
 */
class ElfDartInfoProbe : DartInfoProbe {
    override fun probe(libApp: ByteArray, libFlutter: ByteArray): DartInfo {
        val appElf = Elf64LittleEndian(libApp)
        val flutterElf = Elf64LittleEndian(libFlutter)
        val snapshot = extractSnapshot(appElf)
        val flutter = extractFlutterInfo(flutterElf)
        return DartInfo(
            version = flutter.version,
            snapshotHash = snapshot.hash,
            flags = snapshot.flags,
            arch = flutter.arch,
            osName = "android",
            engineIds = flutter.engineIds,
        )
    }

    private fun extractSnapshot(elf: Elf64LittleEndian): SnapshotInfo {
        val symbol = elf.findDynamicSymbol("_kDartVmSnapshotData")
            ?: return SnapshotInfo(hash = null, flags = emptyList())
        if (symbol.size <= 128) return SnapshotInfo(hash = null, flags = emptyList())
        val offset = elf.virtualAddressToOffset(symbol.value) ?: symbol.value
        val hashStart = offset + 20
        if (hashStart < 0 || hashStart + 32 > elf.size) {
            return SnapshotInfo(hash = null, flags = emptyList())
        }
        val hash = elf.ascii(hashStart, 32).takeIf { it.length == 32 }
        val flagsStart = hashStart + 32
        val flagsData = elf.asciiUntilNul(flagsStart, 256).trim()
        val flags = flagsData.split(Regex("\\s+")).filter { it.isNotBlank() }
        return SnapshotInfo(hash = hash, flags = flags)
    }

    private fun extractFlutterInfo(elf: Elf64LittleEndian): FlutterLibInfo {
        val rodata = elf.sectionData(".rodata") ?: return FlutterLibInfo(emptyList(), null, elf.arch)
        val engineIds = findSha1Strings(rodata)
        val stableMarker = " (stable) (".toByteArray(StandardCharsets.US_ASCII)
        val stablePos = rodata.indexOf(stableMarker)
        val version = if (stablePos >= 0) {
            val start = rodata.lastIndexOf(0, stablePos - 1) + 1
            rodata.asciiRange(start, stablePos).takeIf { it.isNotBlank() }
        } else {
            null
        }
        return FlutterLibInfo(engineIds, version, elf.arch)
    }

    private fun findSha1Strings(data: ByteArray): List<String> {
        val result = mutableListOf<String>()
        var index = 0
        while (index + 42 <= data.size) {
            if (data[index] == 0.toByte() && data[index + 41] == 0.toByte()) {
                val start = index + 1
                val end = start + 40
                if ((start until end).all { data[it].isLowerHexAscii() }) {
                    result.add(data.asciiRange(start, end))
                    index += 42
                    continue
                }
            }
            index++
        }
        return result.distinct()
    }

    private data class SnapshotInfo(val hash: String?, val flags: List<String>)
    private data class FlutterLibInfo(val engineIds: List<String>, val version: String?, val arch: String?)
}

private class Elf64LittleEndian(private val bytes: ByteArray) {
    val size: Long get() = bytes.size.toLong()
    val arch: String?

    private val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val programHeaders: List<ProgramHeader>
    private val sections: List<SectionHeader>
    private val sectionNames: ByteArray

    init {
        require(bytes.size >= 64) { "ELF too small" }
        require(bytes[0] == 0x7f.toByte() && bytes[1] == 'E'.code.toByte() &&
            bytes[2] == 'L'.code.toByte() && bytes[3] == 'F'.code.toByte()) { "Not an ELF file" }
        require(bytes[4] == 2.toByte()) { "Only 64-bit ELF is supported" }
        require(bytes[5] == 1.toByte()) { "Only little-endian ELF is supported" }

        arch = when (u16(18)) {
            183 -> "arm64"
            62 -> "x64"
            50 -> "ia64"
            else -> null
        }

        val phoff = u64(32)
        val shoff = u64(40)
        val phentsize = u16(54)
        val phnum = u16(56)
        val shentsize = u16(58)
        val shnum = u16(60)
        val shstrndx = u16(62)

        programHeaders = (0 until phnum).mapNotNull { i ->
            val offset = phoff + i.toLong() * phentsize
            if (offset + 56 > bytes.size) return@mapNotNull null
            ProgramHeader(
                type = u32(offset),
                offset = u64(offset + 8),
                vaddr = u64(offset + 16),
                filesz = u64(offset + 32),
                memsz = u64(offset + 40),
            )
        }

        sections = (0 until shnum).mapNotNull { i ->
            val offset = shoff + i.toLong() * shentsize
            if (offset + 64 > bytes.size) return@mapNotNull null
            SectionHeader(
                nameOffset = u32(offset),
                type = u32(offset + 4),
                address = u64(offset + 16),
                offset = u64(offset + 24),
                size = u64(offset + 32),
                link = u32(offset + 40),
                entrySize = u64(offset + 56),
            )
        }

        sectionNames = sections.getOrNull(shstrndx)?.let { sectionBytes(it) } ?: ByteArray(0)
    }

    fun findDynamicSymbol(name: String): Symbol? {
        val dynsym = sections.firstOrNull { sectionName(it) == ".dynsym" } ?: return null
        val dynstr = sections.getOrNull(dynsym.link) ?: return null
        val dynstrData = sectionBytes(dynstr)
        val entrySize = dynsym.entrySize.takeIf { it > 0 } ?: 24L
        val count = (dynsym.size / entrySize).toInt()
        for (i in 0 until count) {
            val offset = dynsym.offset + i.toLong() * entrySize
            if (offset + 24 > bytes.size) break
            val symbolName = dynstrData.cString(u32(offset))
            if (symbolName == name) {
                return Symbol(value = u64(offset + 8), size = u64(offset + 16))
            }
        }
        return null
    }

    fun virtualAddressToOffset(vaddr: Long): Long? {
        return programHeaders.firstOrNull { ph ->
            ph.type == PT_LOAD && vaddr >= ph.vaddr && vaddr < ph.vaddr + ph.memsz
        }?.let { ph -> ph.offset + (vaddr - ph.vaddr) }
    }

    fun sectionData(name: String): ByteArray? {
        val section = sections.firstOrNull { sectionName(it) == name } ?: return null
        return sectionBytes(section)
    }

    fun ascii(offset: Long, length: Int): String {
        val start = offset.toInt()
        val end = (start + length).coerceAtMost(bytes.size)
        if (start !in 0..bytes.size || end < start) return ""
        return bytes.asciiRange(start, end)
    }

    fun asciiUntilNul(offset: Long, maxLength: Int): String {
        val start = offset.toInt()
        if (start !in 0 until bytes.size) return ""
        val hardEnd = (start + maxLength).coerceAtMost(bytes.size)
        val end = bytes.indexOf(0, start).takeIf { it in start until hardEnd } ?: hardEnd
        return bytes.asciiRange(start, end)
    }

    private fun sectionName(section: SectionHeader): String = sectionNames.cString(section.nameOffset)

    private fun sectionBytes(section: SectionHeader): ByteArray {
        val start = section.offset
        val end = start + section.size
        if (start < 0 || end > bytes.size || end < start) return ByteArray(0)
        return bytes.copyOfRange(start.toInt(), end.toInt())
    }

    private fun u16(offset: Long): Int = buffer.getShort(offset.toInt()).toInt() and 0xffff
    private fun u32(offset: Long): Int = buffer.getInt(offset.toInt())
    private fun u64(offset: Long): Long = buffer.getLong(offset.toInt())

    data class Symbol(val value: Long, val size: Long)
    private data class ProgramHeader(
        val type: Int,
        val offset: Long,
        val vaddr: Long,
        val filesz: Long,
        val memsz: Long,
    )
    private data class SectionHeader(
        val nameOffset: Int,
        val type: Int,
        val address: Long,
        val offset: Long,
        val size: Long,
        val link: Int,
        val entrySize: Long,
    )

    private companion object {
        const val PT_LOAD: Int = 1
    }
}

private fun java.io.InputStream.readBytesLimited(maxBytes: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) throw SecurityException("Input exceeds $maxBytes bytes")
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private fun ByteArray.cString(offset: Int): String {
    if (offset !in indices) return ""
    val end = indexOf(0, offset).takeIf { it >= 0 } ?: size
    return asciiRange(offset, end)
}

private fun ByteArray.indexOf(value: Int, startIndex: Int = 0): Int {
    val target = value.toByte()
    for (i in startIndex.coerceAtLeast(0) until size) {
        if (this[i] == target) return i
    }
    return -1
}

private fun ByteArray.lastIndexOf(value: Int, startIndex: Int): Int {
    val target = value.toByte()
    for (i in startIndex.coerceAtMost(size - 1) downTo 0) {
        if (this[i] == target) return i
    }
    return -1
}

private fun ByteArray.indexOf(pattern: ByteArray): Int {
    if (pattern.isEmpty() || pattern.size > size) return -1
    for (i in 0..(size - pattern.size)) {
        var matched = true
        for (j in pattern.indices) {
            if (this[i + j] != pattern[j]) {
                matched = false
                break
            }
        }
        if (matched) return i
    }
    return -1
}

private fun ByteArray.asciiRange(start: Int, end: Int): String =
    String(this, start, (end - start).coerceAtLeast(0), StandardCharsets.ISO_8859_1)

private fun Byte.isLowerHexAscii(): Boolean =
    (this in '0'.code.toByte()..'9'.code.toByte()) ||
        (this in 'a'.code.toByte()..'f'.code.toByte())
