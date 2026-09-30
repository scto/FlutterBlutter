package com.flutterblutter.ui.tasks

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flutterblutter.container
import com.flutterblutter.core.model.TaskId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TasksViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    val tasks = c.taskStore.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun delete(taskId: TaskId) {
        viewModelScope.launch {
            c.taskStore.delete(taskId)
            c.taskDirectoryManager.delete(taskId)
        }
    }
}
