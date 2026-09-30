package com.flutterblutter.ui.confirmation

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flutterblutter.container
import com.flutterblutter.core.model.AnalysisInput
import com.flutterblutter.core.model.FlutterInspection
import com.flutterblutter.core.model.FlutterStatus
import com.flutterblutter.core.model.InputType
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState
import com.flutterblutter.core.model.AnalysisTask
import com.flutterblutter.ui.InputHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.flutterblutter.analysis.PersistedAnalysisRequest
import java.io.File

class TargetConfirmationViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    private val _state = MutableStateFlow<UiState?>(null)
    val state: StateFlow<UiState?> = _state.asStateFlow()

    private var pending: PendingTarget? = null

    fun load(inputKey: String) {
        val input = InputHolder.take(inputKey) ?: run {
            _state.value = UiState.Error("输入已失效"); return
        }
        _state.value = UiState.Loading
        viewModelScope.launch {
            val result = resolveAndInspect(input)
            val target = result?.let { inspection -> resolvedTarget(input, inspection) }
            pending = target
            _state.value = target?.let {
                UiState.Loaded(
                    displayName = it.displayName,
                    status = it.inspection.status,
                    dartVersion = it.inspection.dartVersion,
                    diagnostics = it.inspection.diagnostics,
                    engineVersion = c.analysisEngine.engineVersion,
                    engineReady = c.analysisEngine.isSupported(it.inspection.dartVersion),
                )
            } ?: UiState.Error("无法解析 APK")
        }
    }

    fun startTask(route: (TaskId) -> Unit) {
        val target = pending ?: return
        val input = target.input
        val inspection = target.inspection
        if (inspection.status != FlutterStatus.FLUTTER_ARM64) return
        viewModelScope.launch {
            val taskId = TaskId.random()
            c.taskDirectoryManager.create(taskId)
            val persistedInspection = persistSourceApk(taskId, input, inspection)
            val now = System.currentTimeMillis()
            val task = AnalysisTask(
                id = taskId,
                state = TaskState.CREATED,
                inputType = inputType(input),
                inputDisplayName = target.displayName,
                sourceUri = sourceUri(input),
                packageName = target.packageName,
                versionName = target.versionName,
                dartVersion = persistedInspection.dartVersion,
                engineVersion = c.analysisEngine.engineVersion,
                createdAt = now,
                startedAt = null,
                finishedAt = null,
                workDir = c.taskDirectoryManager.taskRoot(taskId).absolutePath,
                zipPath = null,
                errorCode = null,
                errorMessage = null,
                lastLogLine = null,
            )
            c.taskRequestStore.save(taskId, PersistedAnalysisRequest(input, persistedInspection))
            c.taskStore.upsert(task)
            route(taskId)
        }
    }

    private suspend fun persistSourceApk(
        taskId: TaskId,
        input: AnalysisInput,
        inspection: FlutterInspection,
    ): FlutterInspection = withContext(Dispatchers.IO) {
        if (input is AnalysisInput.InstalledApp) return@withContext inspection
        val sourcePath = inspection.appSoSource?.apkPath ?: inspection.flutterSoSource?.apkPath
            ?: return@withContext inspection
        val source = File(sourcePath)
        val target = c.taskDirectoryManager.sourceApkFile(taskId)
        source.copyTo(target, overwrite = true)
        source.parentFile?.deleteRecursively()
        inspection.copy(
            appSoSource = inspection.appSoSource?.copy(apkPath = target.absolutePath),
            flutterSoSource = inspection.flutterSoSource?.copy(apkPath = target.absolutePath),
        )
    }

    private suspend fun resolveAndInspect(input: AnalysisInput): FlutterInspection? = withContext(Dispatchers.IO) {
        // Resolve to a private APK file, then run phase-1 detection (§8.1).
        val apkFile = when (input) {
            is AnalysisInput.InstalledApp -> {
                val paths = c.installedAppLocator.apkPaths(input.packageName)
                // A Flutter app can keep its native libraries in a split APK. Prefer an
                // analyzable split, but keep a real detection result for unsupported apps.
                val inspections = paths.map { c.apkInspector.inspectPhase1(it) }
                inspections.firstOrNull { it.status == FlutterStatus.FLUTTER_ARM64 }
                    ?.let { c.apkInspector.inspectPhase2(it) }
                    ?: inspections.firstOrNull { it.status != FlutterStatus.NOT_FLUTTER }
                    ?: inspections.firstOrNull()
            }
            is AnalysisInput.ApkUri -> {
                val taskId = TaskId.random()
                val dir = c.taskDirectoryManager.create(taskId)
                val file = c.safApkSource.copyApkUriToPrivate(Uri.parse(input.uriString), dir)
                file?.let { c.apkInspector.inspectPhase2(c.apkInspector.inspectPhase1(it.absolutePath)) }
            }
            is AnalysisInput.DirectoryApk -> {
                val taskId = TaskId.random()
                val dir = c.taskDirectoryManager.create(taskId)
                val file = c.safApkSource.copyApkUriToPrivate(Uri.parse(input.documentUriString), dir)
                file?.let { c.apkInspector.inspectPhase2(c.apkInspector.inspectPhase1(it.absolutePath)) }
            }
        }
        apkFile
    }

    private fun resolvedTarget(input: AnalysisInput, inspection: FlutterInspection): PendingTarget {
        val packageName = resolvePackageName(input, inspection)
        val applicationName = resolveApplicationName(input, inspection)
        val fallbackName = sourceFileName(input)
        val displayName = when {
            !packageName.isNullOrBlank() && !applicationName.isNullOrBlank() && applicationName != packageName ->
                "$packageName - $applicationName"
            !packageName.isNullOrBlank() -> packageName
            !applicationName.isNullOrBlank() -> applicationName
            else -> fallbackName
        }
        return PendingTarget(
            input = input,
            inspection = inspection,
            displayName = displayName,
            packageName = packageName,
            versionName = resolveVersionName(input, inspection),
        )
    }

    private fun sourceUri(input: AnalysisInput): String? = when (input) {
        is AnalysisInput.ApkUri -> input.uriString
        is AnalysisInput.DirectoryApk -> input.documentUriString
        is AnalysisInput.InstalledApp -> null
    }

    private fun inputType(input: AnalysisInput): InputType = when (input) {
        is AnalysisInput.InstalledApp -> InputType.INSTALLED_APP
        is AnalysisInput.ApkUri -> InputType.APK_URI
        is AnalysisInput.DirectoryApk -> InputType.DIRECTORY_APK
    }

    private fun resolvePackageName(input: AnalysisInput, inspection: FlutterInspection): String? = when (input) {
        is AnalysisInput.InstalledApp -> input.packageName
        else -> packageInfoFor(inspection)?.packageName
    }

    private fun resolveVersionName(input: AnalysisInput, inspection: FlutterInspection): String? = when (input) {
        is AnalysisInput.InstalledApp -> runCatching {
            getApplication<Application>().packageManager.getPackageInfo(input.packageName, 0).versionName
        }.getOrNull()
        else -> packageInfoFor(inspection)?.versionName
    }

    private fun resolveApplicationName(input: AnalysisInput, inspection: FlutterInspection): String? {
        val packageManager = getApplication<Application>().packageManager
        return when (input) {
            is AnalysisInput.InstalledApp -> runCatching {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(input.packageName, 0),
                ).toString()
            }.getOrNull()
            else -> {
                val sourcePath = inspection.appSoSource?.apkPath ?: inspection.flutterSoSource?.apkPath
                    ?: return null
                val applicationInfo = packageInfoFor(inspection)?.applicationInfo ?: return null
                applicationInfo.sourceDir = sourcePath
                applicationInfo.publicSourceDir = sourcePath
                runCatching { packageManager.getApplicationLabel(applicationInfo).toString() }.getOrNull()
            }
        }
    }

    private fun sourceFileName(input: AnalysisInput): String = when (input) {
        is AnalysisInput.InstalledApp -> input.packageName
        is AnalysisInput.ApkUri -> Uri.parse(input.uriString).lastPathSegment
        is AnalysisInput.DirectoryApk -> Uri.parse(input.documentUriString).lastPathSegment
    }?.substringAfterLast('/')?.substringAfterLast(':') ?: "APK"

    private fun packageInfoFor(inspection: FlutterInspection): android.content.pm.PackageInfo? {
        val apkPath = inspection.appSoSource?.apkPath ?: inspection.flutterSoSource?.apkPath ?: return null
        return runCatching {
            getApplication<Application>().packageManager.getPackageArchiveInfo(apkPath, 0)
        }.getOrNull()
    }

    private data class PendingTarget(
        val input: AnalysisInput,
        val inspection: FlutterInspection,
        val displayName: String,
        val packageName: String?,
        val versionName: String?,
    )

    sealed interface UiState {
        data object Loading : UiState
        data class Loaded(
            val displayName: String,
            val status: FlutterStatus,
            val dartVersion: String?,
            val diagnostics: List<String>,
            val engineVersion: String,
            val engineReady: Boolean,
        ) : UiState
        data class Error(val message: String) : UiState
    }
}
