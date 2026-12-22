// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.boot

import android.content.Context
import app.AppState
import app.AsteriskApplication
import app.modes.isRootRunMode
import engine.proxy.ProxyEngineStatus
import engine.root.publication.refreshRootBootPackagePaths
import engine.stats.ProxyTrafficStatsRuntime
import engine.stats.ProxyTrafficStatsRuntimeStore
import engine.stats.ProxyTrafficStatsService
import features.logs.AndroidAppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

private const val LogTag = "TrafficStatsRestore"
private val restorationLock = Mutex()

/** Boot, updates and ROOT runtime events restore only an existing proxy's notification. */
internal fun Context.restoreTrafficStats(
    boot: Boolean = false,
    packageUpdated: Boolean = false,
): Job? {
    val application = applicationContext as AsteriskApplication
    val state = application.stateStore.state.value
    // VPN starts restore their notification through the VPN engine, without any ROOT probe.
    if (!state.runMode.isRootRunMode()) return null
    if (boot && !state.enableRootBootScript) return null
    return application.appScope.launch(Dispatchers.IO) {
        try {
            val finished = withTimeoutOrNull(8.seconds) {
                restorationLock.withLock {
                    application.restoreRootTrafficStats(packageUpdated)
                }
            }
            if (finished == null) AndroidAppLogger.warn(LogTag, "Traffic notification restore timed out")
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            AndroidAppLogger.warn(LogTag, "Traffic notification restore failed type=${error.javaClass.simpleName}")
        }
    }
}

private suspend fun AsteriskApplication.restoreRootTrafficStats(packageUpdated: Boolean) {
    val states = stateStore.state
    restoreRootTrafficStatsNotification(
        currentState = { states.value },
        readStatus = { proxyEngine.readRootStatus(it.runMode) },
        runtimeFor = { _, runMode -> ProxyTrafficStatsRuntimeStore.read(this, runMode) },
        reconcile = { ProxyTrafficStatsService.reconcile(this, it) },
    )
    if (!packageUpdated) return

    // A start or boot script refresh can publish a new configuration while we wait.
    proxyEngine.withLifecycleLock {
        val current = states.value
        if (current.runMode.isRootRunMode() && current.enableRootBootScript) {
            refreshRootBootPackagePaths()
        }
    }
}

internal suspend fun restoreRootTrafficStatsNotification(
    currentState: () -> AppState,
    readStatus: suspend (AppState) -> ProxyEngineStatus,
    runtimeFor: suspend (AppState, Int) -> ProxyTrafficStatsRuntime?,
    reconcile: (ProxyTrafficStatsRuntime?) -> Unit,
) {
    val snapshot = currentState()
    if (!snapshot.runMode.isRootRunMode()) return
    if (!snapshot.enableTrafficStatsNotification) {
        reconcile(null)
        return
    }
    val status = readStatus(snapshot)
    val runtime = if (status.running) runtimeFor(snapshot, status.runMode ?: snapshot.runMode) else null
    // Discard a stale result if the user changed settings during the status request.
    if (currentState() != snapshot) return
    reconcile(runtime)
}
