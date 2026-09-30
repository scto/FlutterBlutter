package com.flutterblutter.ui.apkpicker

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.flutterblutter.core.common.formatFileSize
import com.flutterblutter.core.model.AnalysisInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
@OptIn(ExperimentalMaterialApi::class)
fun ApkPickerScreen(
    onApkSelected: (AnalysisInput.DirectoryApk) -> Unit,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    var treeUri by remember {
        mutableStateOf(prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse))
    }
    var currentDir by remember { mutableStateOf<DocumentFile?>(null) }
    var backStack by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var items by remember { mutableStateOf<List<ApkPickerItem>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var refreshRequest by remember { mutableStateOf(0) }

    val pickTree = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
        treeUri = uri
        currentDir = DocumentFile.fromTreeUri(context, uri)
        backStack = emptyList()
        query = ""
    }

    LaunchedEffect(treeUri) {
        val uri = treeUri ?: return@LaunchedEffect
        if (currentDir == null) {
            currentDir = DocumentFile.fromTreeUri(context, uri)
        }
    }

    LaunchedEffect(currentDir?.uri, refreshRequest) {
        val dir = currentDir
        if (dir == null) {
            items = emptyList()
            isLoading = false
        } else {
            isLoading = true
            items = withContext(Dispatchers.IO) { dir.toPickerItems() }
            isLoading = false
        }
    }

    val filteredItems by remember(items, query) {
        derivedStateOf {
            val normalizedQuery = query.trim().lowercase()
            if (normalizedQuery.isEmpty()) {
                items
            } else {
                items.filter { it.name.lowercase().contains(normalizedQuery) }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (backStack.isNotEmpty()) {
                IconButton(onClick = {
                    currentDir = backStack.last()
                    backStack = backStack.dropLast(1)
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回上级")
                }
            } else {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("选择 APK", style = MaterialTheme.typography.titleLarge)
                currentDir?.name?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(onClick = { pickTree.launch(null) }) {
                Text(if (treeUri == null) "授权目录" else "切换")
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "清空搜索")
                    }
                }
            },
            placeholder = { Text("搜索当前目录") },
        )

        if (treeUri == null) {
            Button(onClick = { pickTree.launch(null) }) {
                Text("选择 APK 所在目录")
            }
        } else {
            Text(
                if (isLoading) "正在读取目录..." else "当前目录 ${filteredItems.count { it.isApk }} 个 APK",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val pullRefreshState = rememberPullRefreshState(
            refreshing = isLoading,
            onRefresh = { if (currentDir != null) refreshRequest += 1 },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pullRefresh(pullRefreshState),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredItems, key = { it.uri.toString() }) { item ->
                    ApkPickerRow(
                        item = item,
                        onClick = {
                            if (item.isDirectory) {
                                currentDir?.let { backStack = backStack + it }
                                currentDir = item.document
                                query = ""
                            } else if (item.isApk) {
                                val root = treeUri ?: return@ApkPickerRow
                                onApkSelected(
                                    AnalysisInput.DirectoryApk(
                                        treeUriString = root.toString(),
                                        documentUriString = item.uri.toString(),
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            PullRefreshIndicator(
                refreshing = isLoading,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun ApkPickerRow(item: ApkPickerItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                if (item.isDirectory) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.isDirectory) {
                    Text(
                        item.sizeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun DocumentFile.toPickerItems(): List<ApkPickerItem> =
    listFiles()
        .mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            val isDirectory = doc.isDirectory
            val isApk = !isDirectory && name.endsWith(".apk", ignoreCase = true)
            if (!isDirectory && !isApk) return@mapNotNull null
            ApkPickerItem(
                name = name,
                uri = doc.uri,
                document = doc,
                isDirectory = isDirectory,
                isApk = isApk,
                sizeBytes = doc.length(),
            )
        }
        .sortedWith(
            compareByDescending<ApkPickerItem> { it.isDirectory }
                .thenBy { it.name.lowercase() },
        )

private data class ApkPickerItem(
    val name: String,
    val uri: Uri,
    val document: DocumentFile,
    val isDirectory: Boolean,
    val isApk: Boolean,
    val sizeBytes: Long,
) {
    val sizeLabel: String
        get() = formatFileSize(sizeBytes)
}

private const val PREFS_NAME = "apk_picker"
private const val KEY_TREE_URI = "tree_uri"
