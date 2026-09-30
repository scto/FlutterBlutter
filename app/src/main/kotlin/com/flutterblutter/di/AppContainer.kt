package com.flutterblutter.di

import android.content.Context
import com.flutterblutter.core.common.DefaultDispatcherProvider
import com.flutterblutter.core.common.DispatcherProvider
import com.flutterblutter.core.database.JsonTaskStore
import com.flutterblutter.core.database.TaskStore
import com.flutterblutter.core.files.ApkZipInspector
import com.flutterblutter.core.files.InstalledAppApkLocator
import com.flutterblutter.core.files.LibraryExtractor
import com.flutterblutter.core.files.SafApkSource
import com.flutterblutter.core.files.SafDirectoryScanner
import com.flutterblutter.core.files.SpaceChecker
import com.flutterblutter.core.files.TaskDirectoryManager
import com.flutterblutter.core.files.ZipExporter
import com.flutterblutter.engine.api.AnalysisEngine
import com.flutterblutter.engine.jni.CliBlutterEngine
import com.flutterblutter.engine.jni.NativeBridge
import com.flutterblutter.analysis.TaskRequestStore
import java.io.File

/**
 * Application-scoped manual DI container (replaces Hilt — see build note).
 *
 * All singletons live here; ViewModels/Services receive their dependencies through
 * constructors. The container wires the real subsystems (files, store, inspector)
 * to the [AnalysisEngine]. The default engine is the CLI blutter engine running
 * inside the bundled Mini Termux/Proot environment.
 */
class AppContainer(context: Context) {

    val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()

    val taskDirectoryManager: TaskDirectoryManager = TaskDirectoryManager(context)
    val spaceChecker: SpaceChecker = SpaceChecker()
    val apkInspector: ApkZipInspector = ApkZipInspector()
    val libraryExtractor: LibraryExtractor = LibraryExtractor()
    val safApkSource: SafApkSource = SafApkSource(context)
    val safDirectoryScanner: SafDirectoryScanner = SafDirectoryScanner(context)
    val installedAppLocator: InstalledAppApkLocator =
        InstalledAppApkLocator(context.packageManager)
    val zipExporter: ZipExporter = ZipExporter()

    val taskStore: TaskStore = JsonTaskStore(File(context.filesDir, "task_records"))
    val taskRequestStore: TaskRequestStore = TaskRequestStore(taskDirectoryManager)

    val analysisEngine: AnalysisEngine = CliBlutterEngine(context)

    /** Whether the native engine is present and should be preferred. */
    val nativeEngineAvailable: Boolean get() = analysisEngine.isSupported("3.12.1") || NativeBridge.hasRealCore
}
