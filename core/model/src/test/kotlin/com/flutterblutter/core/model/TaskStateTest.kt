package com.flutterblutter.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TaskStateTest {

    @Test
    fun `terminal states are recognised`() {
        assertThat(TaskState.COMPLETED.isTerminal).isTrue()
        assertThat(TaskState.FAILED.isTerminal).isTrue()
        assertThat(TaskState.CANCELLED.isTerminal).isTrue()
        assertThat(TaskState.INTERRUPTED.isTerminal).isTrue()
        assertThat(TaskState.CREATED.isTerminal).isFalse()
        assertThat(TaskState.RUNNING.isTerminal).isFalse()
    }

    @Test
    fun `only non-terminal pipeline states are cancellable`() {
        assertThat(TaskState.CREATED.isCancellable).isTrue()
        assertThat(TaskState.RUNNING.isCancellable).isTrue()
        assertThat(TaskState.PACKAGING.isCancellable).isTrue()
        // Terminal states cannot be cancelled again.
        assertThat(TaskState.COMPLETED.isCancellable).isFalse()
        assertThat(TaskState.INTERRUPTED.isCancellable).isFalse()
    }

    @Test
    fun `linear pipeline forward transitions are allowed`() {
        assertThat(TaskState.CREATED.canTransitionTo(TaskState.RESOLVING_INPUT)).isTrue()
        assertThat(TaskState.RESOLVING_INPUT.canTransitionTo(TaskState.INSPECTING_APK)).isTrue()
        assertThat(TaskState.DETECTING_DART.canTransitionTo(TaskState.PREPARING_ENGINE)).isTrue()
        assertThat(TaskState.PREPARING_ENGINE.canTransitionTo(TaskState.READY)).isTrue()
        assertThat(TaskState.RUNNING.canTransitionTo(TaskState.PACKAGING)).isTrue()
        assertThat(TaskState.WAITING_EXPORT.canTransitionTo(TaskState.COMPLETED)).isTrue()
    }

    @Test
    fun `any non-terminal state can drop out to failed or interrupted`() {
        assertThat(TaskState.RUNNING.canTransitionTo(TaskState.FAILED)).isTrue()
        assertThat(TaskState.RUNNING.canTransitionTo(TaskState.CANCELLED)).isTrue()
        assertThat(TaskState.RUNNING.canTransitionTo(TaskState.INTERRUPTED)).isTrue()
    }

    @Test
    fun `backward and illegal transitions are rejected`() {
        assertThat(TaskState.RUNNING.canTransitionTo(TaskState.READY)).isFalse()
        assertThat(TaskState.COMPLETED.canTransitionTo(TaskState.RUNNING)).isFalse()
        assertThat(TaskState.FAILED.canTransitionTo(TaskState.COMPLETED)).isFalse()
    }
}
