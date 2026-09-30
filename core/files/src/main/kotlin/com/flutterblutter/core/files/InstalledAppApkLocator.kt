package com.flutterblutter.core.files

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/**
 * Locates the base + split APK paths for an installed app (document §7.1 / §2.4).
 *
 * Uses [ApplicationInfo.sourceDir] and [ApplicationInfo.splitSourceDirs]. Does NOT
 * run `pm path` or any shell (§7.1). A target `.so` may live in a split APK rather
 * than the base, so callers must scan every path returned here.
 */
class InstalledAppApkLocator(private val packageManager: PackageManager) {

    /** Returns base.apk followed by any split APKs, in scan order. */
    fun apkPaths(packageName: String): List<String> {
        val info = packageManager.getApplicationInfo(packageName, 0)
        val paths = mutableListOf<String>()
        info.sourceDir?.let { paths.add(it) }
        info.splitSourceDirs?.let { paths.addAll(it) }
        return paths.filter { it.isNotEmpty() }
    }
}
