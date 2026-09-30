package com.flutterblutter.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flutterblutter.R
import com.flutterblutter.ui.theme.Sizing
import com.flutterblutter.ui.theme.Spacing
import com.flutterblutter.ui.theme.pressScale

@Composable
fun HomeScreen(
    onNavigateApkPicker: () -> Unit,
    onNavigateInstalledApps: () -> Unit,
    onNavigateTasks: () -> Unit,
    onNavigateAbout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Brand hero: a gradient banner derived from the theme primary color, so it
        // stays coherent under both Material You dynamic color and the static palette.
        HeroHeader()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            HomeEntry(
                icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                label = stringResource(R.string.home_entry_pick_apk),
                description = "浏览目录中的 APK 文件",
                accentColor = Color(0xFF027DFD),
                onClick = onNavigateApkPicker,
            )
            HomeEntry(
                icon = Icons.Filled.Apps,
                label = stringResource(R.string.home_entry_installed),
                description = "从设备已安装的应用中选择",
                accentColor = Color(0xFF7B61FF),
                onClick = onNavigateInstalledApps,
            )
            HomeEntry(
                icon = Icons.Filled.History,
                label = stringResource(R.string.home_entry_tasks),
                description = "查看历史分析与结果",
                accentColor = Color(0xFF00A8A8),
                onClick = onNavigateTasks,
            )
            HomeEntry(
                icon = Icons.Filled.Info,
                label = stringResource(R.string.home_entry_about),
                description = "了解本应用的工作原理",
                accentColor = Color(0xFFE8923C),
                onClick = onNavigateAbout,
            )
        }
    }
}

@Composable
private fun HeroHeader() {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(modifier = Modifier.padding(horizontal = Spacing.xl)) {
            Text(
                text = "Blutter",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = cs.onBackground,
            )
            Text(
                text = "在手机上本地分析 Flutter APK",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

@Composable
private fun HomeEntry(
    icon: ImageVector,
    label: String,
    description: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interactionSource),
        shape = RoundedCornerShape(Sizing.cardCorner),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            // Tinted rounded icon container gives each entry a distinct color identity.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(accentColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(Sizing.iconSm),
                    tint = accentColor,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
