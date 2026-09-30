package com.flutterblutter.engine.api

enum class EngineOrigin { PACKAGED, COMPILED }

data class EngineTarget(
    val dartVersion: String,
    val snapshotHash: String?,
    val abi: String,
    val compressedPointers: Boolean,
) {
    val compatibilityKey: String
        get() = "${compatibleVersionGroup(dartVersion)}-${abi}-${if (compressedPointers) "compressed" else "uncompressed"}"
}

data class EngineDescriptor(
    val id: String,
    val dartVersion: String,
    val compatibilityKey: String,
    val origin: EngineOrigin,
    val executablePath: String,
    val sourceCommit: String?,
)

data class EngineBuildEvent(
    val stage: EngineBuildStage,
    val fraction: Double? = null,
    val message: String? = null,
)

enum class EngineBuildStage {
    INSTALL_TOOLCHAIN,
    FETCH_BLUTTER_SOURCE,
    FETCH_DART_SOURCE,
    BUILD_DART_VM,
    BUILD_BLUTTER,
}

interface EngineManager {
    fun resolve(target: EngineTarget): EngineDescriptor?

    suspend fun ensureEngine(
        target: EngineTarget,
        libDir: String,
        onEvent: (EngineBuildEvent) -> Unit,
        onLog: LogCallback,
    ): EngineDescriptor

    suspend fun execute(
        engine: EngineDescriptor,
        libAppPath: String,
        outputDir: String,
        onLog: LogCallback,
    ): Int
}

fun compatibleVersionGroup(version: String): String {
    val parts = version.split(".")
    val major = parts.getOrNull(0)?.toIntOrNull() ?: return version
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: return version
    val patch = parts.getOrNull(2)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
    return when {
        major == 3 && minor == 0 && patch <= 2 -> "3.0_aa"
        major == 3 && minor == 0 -> "3.0_90"
        major == 3 && minor in 1..10 -> "3.$minor"
        else -> version
    }
}
