package com.flutterblutter

import android.app.Application
import com.flutterblutter.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point. Owns the [AppContainer] (manual DI) and runs the
 * interrupted-task reconciliation (§10.3) once at startup.
 */
class FlutterBlutterApp : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        container = AppContainer(this)
        // §10.3: convert any RUNNING tasks left over from a killed process to INTERRUPTED.
        appScope.launch { container.taskStore.reconcileInterrupted() }
    }

    companion object {
        @Volatile private var instance: FlutterBlutterApp? = null
        fun get(): FlutterBlutterApp = instance!!
    }
}

/** Convenience accessor for the AppContainer from any Android component. */
val Application.container: AppContainer get() = (this as FlutterBlutterApp).container
