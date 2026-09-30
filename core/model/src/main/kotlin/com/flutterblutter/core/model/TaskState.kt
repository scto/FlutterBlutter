package com.flutterblutter.core.model

/**
 * The 12-state task state machine (document §6 / §10.1).
 *
 * Transitions are directional and persisted; the Activity never owns the truth.
 * See [TaskState.isTerminal] and [TaskState.canTransitionTo] for the guard rules.
 */
enum class TaskState {
    CREATED,
    RESOLVING_INPUT,
    INSPECTING_APK,
    DETECTING_DART,
    PREPARING_ENGINE,
    READY,
    RUNNING,
    PACKAGING,
    WAITING_EXPORT,
    COMPLETED,
    FAILED,
    CANCELLED,
    INTERRUPTED;

    /** Human-readable stage text for the notification and Analysis/Tasks screens. */
    val displayText: String
        get() = when (this) {
            CREATED -> "已创建"
            RESOLVING_INPUT -> "解析输入"
            INSPECTING_APK -> "检查 APK"
            DETECTING_DART -> "检测 Dart 版本"
            PREPARING_ENGINE -> "准备分析引擎"
            READY -> "就绪"
            RUNNING -> "分析中"
            PACKAGING -> "打包结果"
            WAITING_EXPORT -> "等待导出"
            COMPLETED -> "已完成"
            FAILED -> "失败"
            CANCELLED -> "已取消"
            INTERRUPTED -> "已中断"
        }
    /** Terminal states need no further work (§10.3 recovery rules). */
    val isTerminal: Boolean
        get() = this in TERMINAL

    /** Whether a task in this state is safe to cancel. */
    val isCancellable: Boolean
        get() = this in CANCELLABLE

    /**
     * Validate a proposed transition. Guards against illegal jumps (e.g. back from
     * a terminal state). Returns true if [to] is a legal successor of this state.
     */
    fun canTransitionTo(to: TaskState): Boolean = to in ALLOWED_TRANSITIONS[this].orEmpty()

    companion object {
        val TERMINAL = setOf(COMPLETED, FAILED, CANCELLED, INTERRUPTED)
        val CANCELLABLE = setOf(
            CREATED, RESOLVING_INPUT, INSPECTING_APK, DETECTING_DART,
            PREPARING_ENGINE, READY, RUNNING, PACKAGING,
        )

        /**
         * Allowed forward transitions. The pipeline (§10.1) is linear; FAILURE/CANCEL/
         * INTERRUPT are reachable from any non-terminal state.
         */
        private val PIPELINE = listOf(
            CREATED, RESOLVING_INPUT, INSPECTING_APK, DETECTING_DART,
            PREPARING_ENGINE, READY, RUNNING, PACKAGING, WAITING_EXPORT, COMPLETED,
        )

        private val ALLOWED_TRANSITIONS: Map<TaskState, Set<TaskState>> = buildMap {
            // Linear forward steps
            for (i in 0 until PIPELINE.size - 1) {
                val from = PIPELINE[i]
                val next = PIPELINE[i + 1]
                // from -> next, plus any non-terminal can drop out to FAILED/CANCELLED/INTERRUPTED
                put(from, setOf(next, FAILED, CANCELLED, INTERRUPTED))
            }
            // WAITING_EXPORT -> COMPLETED (export finished) is the last linear step; also allow
            // re-export by returning to WAITING_EXPORT after COMPLETED is handled at the task level.
            put(WAITING_EXPORT, setOf(COMPLETED, FAILED, CANCELLED, INTERRUPTED))
            // Terminal states have no outgoing transitions.
        }
    }
}
