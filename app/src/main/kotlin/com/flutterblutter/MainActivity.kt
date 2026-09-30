package com.flutterblutter

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flutterblutter.core.model.AnalysisInput
import com.flutterblutter.ui.InputHolder
import com.flutterblutter.ui.about.AboutScreen
import com.flutterblutter.ui.analysis.AnalysisScreen
import com.flutterblutter.ui.apkpicker.ApkPickerScreen
import com.flutterblutter.ui.confirmation.TargetConfirmationScreen
import com.flutterblutter.ui.home.HomeScreen
import com.flutterblutter.ui.installedapps.InstalledAppsScreen
import com.flutterblutter.ui.navigation.Routes
import com.flutterblutter.ui.result.ResultScreen
import com.flutterblutter.ui.tasks.TasksScreen
import com.flutterblutter.ui.theme.FlutterBlutterTheme

/** Shared transition duration for navigation pushes/pops (ms). */
private const val NAV_TRANSITION_MS = 280

class MainActivity : ComponentActivity() {

    /** Token emitted when a shared/opened APK intent should drive navigation. */
    private var pendingShareToken = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeShareIntent(intent)
        setContent {
            FlutterBlutterTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavGraph(
                        pendingShareToken = pendingShareToken,
                        onShareTokenConsumed = { pendingShareToken.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeShareIntent(intent)
    }

    /** Read ACTION_VIEW/ACTION_SEND: convert the APK Uri to ApkUri and route to confirmation. */
    private fun consumeShareIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return
        val uri = intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
        val input = AnalysisInput.ApkUri(uri.toString())
        pendingShareToken.value = InputHolder.put(input)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavGraph(
    pendingShareToken: androidx.compose.runtime.State<String?>,
    onShareTokenConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    // When a share/open intent lands, navigate to the confirmation page once.
    LaunchedEffect(pendingShareToken.value) {
        pendingShareToken.value?.let { key ->
            navController.navigate(Routes.targetConfirmation(key))
            onShareTokenConsumed()
        }
    }
    Scaffold { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            // Material-style forward navigation: new screen slides in from the right + fades in;
            // current screen slides out to the right + fades out on back.
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(NAV_TRANSITION_MS),
                ) + fadeIn(tween(NAV_TRANSITION_MS))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(NAV_TRANSITION_MS),
                ) + fadeOut(tween(NAV_TRANSITION_MS))
            },
            popEnterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(NAV_TRANSITION_MS),
                ) + fadeIn(tween(NAV_TRANSITION_MS))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(NAV_TRANSITION_MS),
                ) + fadeOut(tween(NAV_TRANSITION_MS))
            },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onNavigateApkPicker = { navController.navigate(Routes.APK_PICKER) },
                    onNavigateInstalledApps = { navController.navigate(Routes.INSTALLED_APPS) },
                    onNavigateTasks = { navController.navigate(Routes.TASKS) },
                    onNavigateAbout = { navController.navigate(Routes.ABOUT) },
                )
            }
            composable(Routes.APK_PICKER) {
                ApkPickerScreen(
                    onApkSelected = { input ->
                        val key = InputHolder.put(input)
                        navController.navigate(Routes.targetConfirmation(key))
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.INSTALLED_APPS) {
                InstalledAppsScreen(
                    onAppSelected = { app ->
                        val key = InputHolder.put(app)
                        navController.navigate(Routes.targetConfirmation(key))
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.TARGET_CONFIRMATION,
                arguments = listOf(navArgument("inputKey") { type = NavType.StringType }),
            ) { entry ->
                val inputKey = entry.arguments?.getString("inputKey") ?: return@composable
                TargetConfirmationScreen(
                    inputKey = inputKey,
                    onStartAnalysis = { taskId ->
                        // The confirmation input token is consumed once. Do not leave this
                        // screen behind Analysis, otherwise Back would reload an expired token.
                        navController.navigate(Routes.analysis(taskId)) {
                            popUpTo(Routes.TARGET_CONFIRMATION) { inclusive = true }
                        }
                    },
                )
            }
            composable(
                route = Routes.ANALYSIS,
                arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
            ) { entry ->
                val taskId = entry.arguments?.getString("taskId") ?: return@composable
                AnalysisScreen(taskIdStr = taskId, onCompleted = { id ->
                    navController.navigate(Routes.result(id)) {
                        popUpTo(Routes.HOME)
                    }
                })
            }
            composable(
                route = Routes.RESULT,
                arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
            ) { entry ->
                val taskId = entry.arguments?.getString("taskId") ?: return@composable
                ResultScreen(
                    taskIdStr = taskId,
                    onExported = {
                        navController.navigate(Routes.TASKS) {
                            popUpTo(Routes.HOME) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Routes.TASKS) {
                TasksScreen(
                    onOpenResult = { taskId -> navController.navigate(Routes.result(taskId)) },
                    onOpenAnalysis = { taskId -> navController.navigate(Routes.analysis(taskId)) },
                )
            }
            composable(Routes.ABOUT) { AboutScreen() }
        }
    }
}
