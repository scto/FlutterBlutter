package com.flutterblutter.core.database

import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.TaskId
import kotlinx.coroutines.flow.Flow

/**
 * Persistence boundary for analysis tasks (document §12).
 *
 * Replaces Room with a file-backed JSON store so the build avoids annotation
 * processing. The schema/semantics match the design doc.
 */
interface TaskStore {
    /** Observe all tasks, newest first. */
    fun observeAll(): Flow<List<AnalysisTask>>

    /** Observe a single task by id. Emits null when absent. */
    fun observe(id: TaskId): Flow<AnalysisTask?>

    /** Upsert a task record. */
    suspend fun upsert(task: AnalysisTask)

    /** Update a subset of mutable fields without replacing the whole record. */
    suspend fun update(id: TaskId, block: (AnalysisTask) -> AnalysisTask)

    /** Delete a task record (and signal callers to clean its working directory). */
    suspend fun delete(id: TaskId)

    /**
     * Recovery hook (§10.3): convert any non-terminal RUNNING tasks to INTERRUPTED.
     * Called once at process start.
     */
    suspend fun reconcileInterrupted()
}
