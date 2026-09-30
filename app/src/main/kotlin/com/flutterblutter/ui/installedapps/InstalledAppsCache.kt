package com.flutterblutter.ui.installedapps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object InstalledAppsCache {
    private val mutex = Mutex()
    private var cachedApps: List<AppSummary>? = null

    fun snapshot(): List<AppSummary> = cachedApps.orEmpty()

    suspend fun load(context: Context, forceRefresh: Boolean = false): List<AppSummary> =
        mutex.withLock {
            if (!forceRefresh) {
                cachedApps?.let { return@withLock it }
            }
            withContext(Dispatchers.Default) {
                val appContext = context.applicationContext
                val pm = appContext.packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { appInfo ->
                        appInfo.packageName != appContext.packageName && !appInfo.isSystemApp()
                    }
                    .map {
                        AppSummary(
                            packageName = it.packageName,
                            label = pm.getApplicationLabel(it).toString(),
                            icon = runCatching {
                                pm.getApplicationIcon(it)
                                    .toBitmap(width = 96, height = 96)
                                    .asImageBitmap()
                            }.getOrNull(),
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .also { cachedApps = it }
            }
        }

    private fun ApplicationInfo.isSystemApp(): Boolean =
        flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
}
