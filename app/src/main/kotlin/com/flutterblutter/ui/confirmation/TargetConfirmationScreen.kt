package com.flutterblutter.ui.confirmation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flutterblutter.core.model.FlutterStatus
import com.flutterblutter.ui.confirmation.TargetConfirmationViewModel.UiState

@Composable
fun TargetConfirmationScreen(
    inputKey: String,
    onStartAnalysis: (taskId: String) -> Unit,
    viewModel: TargetConfirmationViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(inputKey) { viewModel.load(inputKey) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("目标确认", style = MaterialTheme.typography.titleLarge)
        when (val s = state) {
            is UiState.Loading -> CircularProgressIndicator()
            is UiState.Loaded -> LoadedTarget(s, viewModel, onStartAnalysis)
            is UiState.Error -> Text("无法解析输入：${s.message}", color = MaterialTheme.colorScheme.error)
            null -> Unit
        }
    }
}

@Composable
private fun ColumnScope.LoadedTarget(
    target: UiState.Loaded,
    viewModel: TargetConfirmationViewModel,
    onStartAnalysis: (taskId: String) -> Unit,
) {
    Text(
        target.displayName,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = if (target.status == FlutterStatus.FLUTTER_ARM64) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                statusText(target.status, target.dartVersion, target.engineReady),
                style = MaterialTheme.typography.titleSmall,
                color = statusColor(target.status, target.engineReady),
            )
            target.dartVersion?.let { Text("Dart 版本：$it") }
            Text(targetHint(target.status, target.engineReady))
        }
    }

    Text("识别详情", style = MaterialTheme.typography.titleSmall)
    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(target.diagnostics) { item ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    diagnosticText(item),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Button(
        onClick = { viewModel.startTask { taskId -> onStartAnalysis(taskId.toString()) } },
        enabled = target.status == FlutterStatus.FLUTTER_ARM64 && target.dartVersion != null,
    ) { Text("开始分析") }
}

private fun diagnosticText(raw: String): String = when {
    raw.startsWith("Detected Dart version:") -> "已识别 Dart 版本：${raw.substringAfter(':').trim()}"
    raw.startsWith("Target:") -> "目标平台：${raw.substringAfter(':').trim()}"
    raw.startsWith("Snapshot hash:") -> "快照标识：${raw.substringAfter(':').trim()}"
    raw.startsWith("Snapshot flags:") -> "快照特性：${raw.substringAfter(':').trim()}"
    raw.startsWith("Flutter engine hash:") -> "Flutter 引擎标识：${raw.substringAfter(':').trim()}"
    else -> "检测信息：$raw"
}

@Composable
private fun statusText(status: FlutterStatus, dartVersion: String?, engineReady: Boolean): String = when (status) {
    FlutterStatus.FLUTTER_ARM64 -> when {
        engineReady -> "Flutter 应用（arm64-v8a）可以分析"
        dartVersion != null -> "Flutter 应用（arm64-v8a）可以分析"
        else -> "已识别 Flutter 应用，等待引擎信息"
    }
    FlutterStatus.FLUTTER_ABI_UNSUPPORTED -> "Flutter 应用，但不含 arm64-v8a 原生库"
    FlutterStatus.FLUTTER_SUSPECTED_INCOMPLETE -> "疑似 Flutter 应用，但文件不完整"
    FlutterStatus.NOT_FLUTTER -> "这不是 Flutter 应用"
    FlutterStatus.UNPARSEABLE -> "无法解析这个 APK"
}

@Composable
private fun statusColor(status: FlutterStatus, engineReady: Boolean) = when (status) {
    FlutterStatus.FLUTTER_ARM64 -> if (engineReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.error
}

private fun targetHint(status: FlutterStatus, engineReady: Boolean): String = when (status) {
    FlutterStatus.FLUTTER_ARM64 -> if (engineReady) {
        "分析引擎已就绪，可直接开始分析"
    } else {
        "开始后将自动联网准备对应的分析引擎"
    }
    FlutterStatus.NOT_FLUTTER -> "Blutter 仅支持分析使用 Flutter/Dart AOT 构建的 arm64-v8a APK。"
    FlutterStatus.FLUTTER_ABI_UNSUPPORTED -> "当前仅支持 arm64-v8a 架构的 Flutter APK。"
    FlutterStatus.FLUTTER_SUSPECTED_INCOMPLETE -> "请重新选择完整 APK，或从已安装应用中选择该应用。"
    FlutterStatus.UNPARSEABLE -> "该文件不是有效 APK，或当前没有读取权限。"
}
