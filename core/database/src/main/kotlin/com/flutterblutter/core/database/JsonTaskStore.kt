package com.flutterblutter.core.database

import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File

/**
 * File-backed JSON implementation of [TaskStore].
 *
 * - One JSON file per task under [rootDir]/{id}.json
 * - An in-memory cache mirrors the on-disk state and drives [observe] Flows
 * - All mutations are serialized with [mutex]
 *
 * This stands in for Room (document §12) without annotation processing; the field
 * set and recovery semantics are identical.
 */
class JsonTaskStore(
    private val rootDir: File,
) : TaskStore {

    private val mutex = Mutex()
    private val cache = MutableStateFlow<Map<String, AnalysisTask>>(emptyMap())

    init {
        if (!rootDir.exists()) rootDir.mkdirs()
        loadAll()
    }

    private fun fileFor(id: TaskId): File = File(rootDir, "${id.value}.json")

    private fun loadAll() {
        val loaded = rootDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.mapNotNull { runCatching { parseTask(it.readText()) }.getOrNull() }
            ?: emptyList()
        cache.value = loaded.associateBy { it.id.toString() }
    }

    override fun observeAll(): Flow<List<AnalysisTask>> =
        cache.map { map -> map.values.sortedByDescending { it.createdAt } }

    override fun observe(id: TaskId): Flow<AnalysisTask?> =
        cache.map { map -> map[id.toString()] }

    override suspend fun upsert(task: AnalysisTask) = mutex.withLock {
        val record = task.toRecord()
        File(rootDir, "${task.id.value}.json").writeText(serialize(record))
        cache.value = cache.value + (task.id.toString() to task)
    }

    override suspend fun update(id: TaskId, block: (AnalysisTask) -> AnalysisTask) = mutex.withLock {
        val current = cache.value[id.toString()] ?: return@withLock
        val updated = block(current)
        File(rootDir, "${id.value}.json").writeText(serialize(updated.toRecord()))
        cache.value = cache.value + (id.toString() to updated)
    }

    override suspend fun delete(id: TaskId) = mutex.withLock {
        fileFor(id).delete()
        cache.value = cache.value - id.toString()
    }

    override suspend fun reconcileInterrupted() = mutex.withLock {
        val interrupted = cache.value.values.filter { !it.state.isTerminal && it.state != TaskState.CREATED }
        for (task in interrupted) {
            val reconciled = task.copy(
                state = TaskState.INTERRUPTED,
                finishedAt = System.currentTimeMillis(),
                errorCode = task.errorCode ?: com.flutterblutter.core.model.AnalysisErrorCode.PROCESS_INTERRUPTED,
                errorMessage = task.errorMessage ?: "App process was killed during analysis"
            )
            File(rootDir, "${task.id.value}.json").writeText(serialize(reconciled.toRecord()))
        }
        if (interrupted.isNotEmpty()) {
            cache.value = cache.value + interrupted.associate { it.id.toString() to it.copy(
                state = TaskState.INTERRUPTED,
                finishedAt = System.currentTimeMillis(),
                errorCode = it.errorCode ?: com.flutterblutter.core.model.AnalysisErrorCode.PROCESS_INTERRUPTED,
                errorMessage = it.errorMessage ?: "App process was killed during analysis"
            ) }
        }
    }

    // --- JSON serialization (org.json, bundled in android.jar) ---

    private fun serialize(r: TaskRecord): String = JSONObject().apply {
        put("id", r.id)
        put("state", r.state)
        put("inputType", r.inputType)
        put("inputDisplayName", r.inputDisplayName)
        putOpt("sourceUri", r.sourceUri)
        putOpt("packageName", r.packageName)
        putOpt("versionName", r.versionName)
        putOpt("dartVersion", r.dartVersion)
        putOpt("engineVersion", r.engineVersion)
        put("createdAt", r.createdAt)
        putOpt("startedAt", r.startedAt)
        putOpt("finishedAt", r.finishedAt)
        put("workDir", r.workDir)
        putOpt("zipPath", r.zipPath)
        putOpt("errorCode", r.errorCode)
        putOpt("errorMessage", r.errorMessage)
        putOpt("lastLogLine", r.lastLogLine)
    }.toString()

    private fun parseTask(text: String): AnalysisTask {
        val o = JSONTokener(text).nextValue() as JSONObject
        return TaskRecord(
            id = o.getString("id"),
            state = o.getString("state"),
            inputType = o.getString("inputType"),
            inputDisplayName = o.getString("inputDisplayName"),
            sourceUri = o.optStringNullable("sourceUri"),
            packageName = o.optStringNullable("packageName"),
            versionName = o.optStringNullable("versionName"),
            dartVersion = o.optStringNullable("dartVersion"),
            engineVersion = o.optStringNullable("engineVersion"),
            createdAt = o.getLong("createdAt"),
            startedAt = o.optLongNullable("startedAt"),
            finishedAt = o.optLongNullable("finishedAt"),
            workDir = o.getString("workDir"),
            zipPath = o.optStringNullable("zipPath"),
            errorCode = o.optStringNullable("errorCode"),
            errorMessage = o.optStringNullable("errorMessage"),
            lastLogLine = o.optStringNullable("lastLogLine"),
        ).toDomain()
    }
}

// --- org.json nullable helpers (avoid platform-null warnings) ---

private fun JSONObject.optStringNullable(key: String): String? =
    if (has(key) && !isNull(key)) optString(key, "") else null

private fun JSONObject.optLongNullable(key: String): Long? =
    if (has(key) && !isNull(key)) getLong(key) else null
