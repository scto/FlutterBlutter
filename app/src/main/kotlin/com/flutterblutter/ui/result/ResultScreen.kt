package com.flutterblutter.ui.result

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flutterblutter.core.common.formatFileSize
import com.flutterblutter.core.files.TaskArtifactNames
import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.core.model.TaskId
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ResultScreen(
    taskIdStr: String,
    onExported: () -> Unit,
    viewModel: ResultViewModel = viewModel(),
) {
    val taskId = TaskId.fromString(taskIdStr)
    val task by viewModel.task(taskId).collectAsState(initial = null)
    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) viewModel.export(taskId, uri, onExported) }
    val createLogDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri -> if (uri != null) viewModel.exportLog(taskId, uri) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("分析结果", style = MaterialTheme.typography.titleLarge)
        val currentTask = task
        if (currentTask == null) {
            Text("正在读取任务结果...")
            return@Column
        }

        Text(currentTask.inputDisplayName, style = MaterialTheme.typography.titleMedium)
        currentTask.versionName?.let {
            Text("应用版本：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ResultSummary(currentTask)

        val zip = currentTask.zipPath?.let(::File)
        if (zip != null && zip.isFile) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("分析已完成", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        "${zip.name}  ·  ${formatFileSize(zip.length())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Button(
                onClick = { createDoc.launch(TaskArtifactNames.zipName(currentTask)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Text("导出分析结果", modifier = Modifier.padding(start = 8.dp))
            }
            Text(
                "导出成功后将自动清理本机任务文件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { createLogDoc.launch(TaskArtifactNames.logName(currentTask)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("导出任务日志") }
            viewModel.exportResult(taskId)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            viewModel.logExportMsg.collectAsState().value?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = if (currentTask.state == com.flutterblutter.core.model.TaskState.COMPLETED) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    if (currentTask.state == com.flutterblutter.core.model.TaskState.COMPLETED) {
                        "结果已导出，本机分析文件已清理"
                    } else {
                        "没有找到可导出的结果文件"
                    },
                    modifier = Modifier.padding(14.dp),
                    color = if (currentTask.state == com.flutterblutter.core.model.TaskState.COMPLETED) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                )
            }
        }
    }
}

@Composable
private fun ResultSummary(task: AnalysisTask) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ResultDetail("Dart 版本", task.dartVersion ?: "未识别")
            ResultDetail("分析引擎", engineLabel(task.engineVersion))
            ResultDetail("完成时间", formatTime(task.finishedAt ?: task.createdAt))
        }
    }
}

@Composable
private fun ResultDetail(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun engineLabel(engineVersion: String?): String = when {
    engineVersion.isNullOrBlank() -> "未知"
    engineVersion.startsWith("compiled-") -> "本机自动构建的 Dart 引擎"
    else -> engineVersion
}

private fun formatTime(epoch: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(epoch))
