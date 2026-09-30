package com.flutterblutter.ui.navigation

/**
 * Navigation routes (document §5 / §14 pages).
 *
 * Main screens: Home, APK picker, InstalledApps, TargetConfirmation,
 * Analysis (live log + cancel), Result. Tasks is reachable from Home too.
 *
 * Feature pages live in :app for the skeleton (decision: core layer kept complete,
 * features merged). The AnalysisEngine interface boundary is preserved regardless.
 */
object Routes {
    const val HOME = "home"
    const val APK_PICKER = "apk_picker"
    const val INSTALLED_APPS = "installed_apps"
    const val TARGET_CONFIRMATION = "target_confirmation/{inputKey}"
    const val ANALYSIS = "analysis/{taskId}"
    const val RESULT = "result/{taskId}"
    const val TASKS = "tasks"
    const val ABOUT = "about"

    fun targetConfirmation(inputKey: String) = "target_confirmation/$inputKey"
    fun analysis(taskId: String) = "analysis/$taskId"
    fun result(taskId: String) = "result/$taskId"
}
