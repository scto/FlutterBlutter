package com.flutterblutter.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.TaskState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TasksScreen(
    onOpenResult: (taskId: String) -> Unit,
    onOpenAnalysis: (taskId: String) -> Unit,
    viewModel: TasksViewModel = viewModel(),
) {
    val tasks by viewModel.tasks.collectAsState(emptyList())
    var taskPendingDeletion by remember { mutableStateOf<AnalysisTask?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("任务记录", style = MaterialTheme.typography.titleLarge)
        if (tasks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    Icons.Filled.History,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
                Text(
                    "暂无任务",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    "分析过的 APK 会出现在这里，方便随时查看结果或重新分析",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 32.dp, end = 32.dp),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(tasks, key = { it.id.toString() }) { task ->
                Card(
                    onClick = {
                        if (task.state == TaskState.COMPLETED) onOpenResult(task.id.toString())
                        else onOpenAnalysis(task.id.toString())
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.inputDisplayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stateText(task),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = stateColor(task.state),
                                )
                            }
                            if (task.state.isTerminal) {
                                IconButton(onClick = { taskPendingDeletion = task }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "删除任务")
                                }
                            }
                        }
                        Text(
                            formatTime(task.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    taskPendingDeletion?.let { task ->
        AlertDialog(
            onDismissRequest = { taskPendingDeletion = null },
            title = { Text("删除任务记录") },
            text = { Text("将删除任务日志、已提取文件和分析结果，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(task.id)
                    taskPendingDeletion = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { taskPendingDeletion = null }) { Text("取消") }
            },
        )
    }
}

private fun stateText(task: AnalysisTask): String = buildString {
    append(task.state.displayText)
    task.dartVersion?.let { append(" · Dart $it") }
    if (task.state == TaskState.COMPLETED && task.zipPath == null) {
        append(" · 已导出并清理本机文件")
    }
    task.errorMessage?.let { append(" · $it") }
}

@Composable
private fun stateColor(state: TaskState) = if (state.isTerminal && state != TaskState.COMPLETED)
    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

private fun formatTime(epoch: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(epoch))
