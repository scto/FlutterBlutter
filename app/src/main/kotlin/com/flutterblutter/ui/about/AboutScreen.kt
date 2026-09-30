package com.flutterblutter.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun AboutScreen() {
    val sections = listOf(
        AboutSection(
            "开发初衷",
            listOf("Blutter 面向需要在 Android 手机上分析 Flutter APK 的使用场景。", "原始工作流通常需要在 Termux 中手动准备依赖、输入命令和管理输出文件；本应用把这些步骤整理为可视化任务流程。"),
        ),
        AboutSection(
            "分析流程",
            listOf("选择 APK 或已安装应用", "识别 Flutter 架构、Dart 版本与快照信息", "匹配已缓存引擎，或联网准备对应版本的引擎", "提取原生库并执行 Blutter 分析", "生成汇编、对象信息、Frida 脚本、日志与 ZIP 结果"),
        ),
        AboutSection(
            "技术架构",
            listOf("界面：Kotlin + Jetpack Compose", "文件访问：Android 存储访问框架，支持目录 APK 与已安装应用", "任务：前台服务、持久化任务记录、WakeLock 与可恢复的构建目录", "分析：内置 Mini Termux rootfs，包含 Proot、Python、Git、CMake、Ninja、Clang、ICU、Capstone 与 fmt", "引擎：统一按需构建；缺失版本通过 blutter-termux 工作流下载源码并在手机上编译、缓存"),
        ),
        AboutSection(
            "当前边界",
            listOf("仅支持 arm64-v8a，最低 Android 8。", "动态引擎构建需要联网和足够存储空间，首次构建耗时取决于设备性能。", "新 Dart 版本会自动尝试构建；若 Dart VM 或上游 Blutter 接口有破坏性变化，仍可能需要同步适配。"),
        ),
        AboutSection(
            "反馈与联系",
            listOf("反馈邮箱：hcwljs@gmail.com"),
        ),
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text("关于 Blutter", style = MaterialTheme.typography.titleLarge)
            }
        }
        items(sections) { section ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(section.title, style = MaterialTheme.typography.titleMedium)
                    section.paragraphs.forEach { paragraph ->
                        Text(paragraph, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private data class AboutSection(val title: String, val paragraphs: List<String>)
