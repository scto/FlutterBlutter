package com.flutterblutter.analysis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.flutterblutter.MainActivity
import com.flutterblutter.R
import com.flutterblutter.container
import com.flutterblutter.core.model.TaskId
import com.flutterblutter.core.model.TaskState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * Foreground service owning the analysis pipeline (document §10.1 / §2.6).
 *
 * - persistent notification showing the current stage + a cancel action
 * - task continues after Activity exit
 * - process death → RUNNING is reconciled to INTERRUPTED at next startup (§10.3)
 * - WorkManager is NOT used for the core analysis (§10.2)
 *
 * Cancellation (§2.7): the orchestrator honors coroutine cancel; the native engine
 * (when present) polls a cooperative cancel flag.
 */
class AnalysisService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = mutableMapOf<TaskId, Job>()
    private var lastStageText: String = ""
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskIdStr = intent?.getStringExtra(EXTRA_TASK_ID) ?: return START_NOT_STICKY
        val taskId = runCatching { TaskId.fromString(taskIdStr) }.getOrNull() ?: return START_NOT_STICKY
        val action = intent.action

        when (action) {
            ACTION_CANCEL -> {
                running[taskId]?.cancel()
                markCancelled(taskId)
                return START_NOT_STICKY
            }
            ACTION_START -> startTask(taskId)
        }
        return START_STICKY
    }

    private fun startTask(taskId: TaskId) {
        if (running[taskId]?.isActive == true) return
        acquireWakeLock()
        startForeground(NOTIFICATION_ID, buildNotification("准备分析…", taskId))
        val c = application.container
        val request = c.taskRequestStore.load(taskId) ?: run { stopSelf(); return }
        val (input, inspection) = request

        val orchestrator = AnalysisOrchestrator(
            taskDirectoryManager = c.taskDirectoryManager,
            apkInspector = c.apkInspector,
            libraryExtractor = c.libraryExtractor,
            spaceChecker = c.spaceChecker,
            zipExporter = c.zipExporter,
            taskStore = c.taskStore,
            engine = c.analysisEngine,
            dispatcherProvider = c.dispatcherProvider,
            context = application,
        )

        val job = scope.launch {
            try {
                // Fetch current record synchronously for the orchestrator seed.
                val current = c.taskStore.observe(taskId).firstOrNull() ?: return@launch
                if (!current.state.isTerminal) {
                    orchestrator.run(
                        task = current,
                        input = input,
                        inspection = inspection,
                        onState = { _, state -> updateNotification(taskId, state) },
                        onLog = { _, line ->
                            if (line != lastStageText) { lastStageText = line }
                        },
                        onStage = { _, text -> updateNotificationText(taskId, text) },
                    )
                }
            } finally {
                stopForegroundCompat()
                releaseWakeLock()
                running.remove(taskId)
                stopSelf()
            }
        }
        running[taskId] = job
    }

    /** Persist cancellation immediately so the UI never waits on a blocking native process. */
    private fun markCancelled(taskId: TaskId) {
        val c = application.container
        scope.launch {
            c.taskStore.update(taskId) { task ->
                if (!task.state.isCancellable) task else task.copy(
                    state = TaskState.CANCELLED,
                    finishedAt = System.currentTimeMillis(),
                    errorCode = null,
                    errorMessage = null,
                    lastLogLine = "任务已取消，正在停止后台进程",
                )
            }
            updateNotification(taskId, TaskState.CANCELLED)
        }
    }

    private fun updateNotification(taskId: TaskId, state: TaskState) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIFICATION_ID, buildNotification(state.displayText, taskId))
    }

    private fun updateNotificationText(taskId: TaskId, text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text, taskId))
    }

    private fun buildNotification(text: String, taskId: TaskId): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AnalysisService::class.java)
                .setAction(ACTION_CANCEL).putExtra(EXTRA_TASK_ID, taskId.toString()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_delete, getString(R.string.notification_cancel), cancelIntent)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.analysis_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = getString(R.string.analysis_channel_desc) }
        mgr.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:blutter-analysis")
            .apply {
                setReferenceCounted(false)
                acquire(6L * 60L * 60L * 1000L)
            }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        const val ACTION_START = "com.flutterblutter.START"
        const val ACTION_CANCEL = "com.flutterblutter.CANCEL"
        private const val CHANNEL_ID = "analysis"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context, taskId: TaskId) {
            val intent = Intent(context, AnalysisService::class.java)
                .setAction(ACTION_START).putExtra(EXTRA_TASK_ID, taskId.toString())
            context.startForegroundService(intent)
        }

        fun cancel(context: Context, taskId: TaskId) {
            val intent = Intent(context, AnalysisService::class.java)
                .setAction(ACTION_CANCEL).putExtra(EXTRA_TASK_ID, taskId.toString())
            context.startService(intent)
        }
    }
}
