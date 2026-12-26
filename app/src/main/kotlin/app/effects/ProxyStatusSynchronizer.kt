// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.AppState
import features.settings.servicecontrol.ServiceControlSettings
import app.collectAppState
import app.modes.isRootRunMode
import data.AndroidAppStateStore
import engine.proxy.AndroidProxyEngine
import engine.proxy.ProxyEngineStatus
import engine.stats.ProxyTrafficStatsService
import features.logs.AndroidAppLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun ProxyStatusSynchronizer(
    stateStore: AndroidAppStateStore,
    proxyEngine: AndroidProxyEngine,
    updateAppState: ((AppState) -> AppState) -> Unit,
) {
    val appState by stateStore.collectAppState()
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, stateStore, proxyEngine) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            observeProxyStatus(
                states = stateStore.state,
                readStatus = { snapshot ->
                    try {
                        proxyEngine.status(snapshot.runMode, snapshot, restoreTrafficStats = true)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                },
                updateAppState = updateAppState,
            )
        }
    }

    LaunchedEffect(lifecycleOwner, stateStore, proxyEngine) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            combine(
                stateStore.state,
                proxyEngine.rootStatusWatchGeneration,
            ) { state, runtimeGeneration ->
                state.rootStatusWatchTarget(runtimeGeneration)
            }
                .distinctUntilChanged()
                .collectLatest { target ->
                    if (target == null) return@collectLatest
                    fun isCurrentTarget(): Boolean = stateStore.state.value.rootStatusWatchTarget(
                        proxyEngine.rootStatusWatchGeneration.value,
                    ) == target

                    fun applyStatus(status: ProxyEngineStatus) {
                        if (!isCurrentTarget()) return
                        updateAppState { state ->
                            reduceObservedProxyStatus(
                                currentState = state,
                                target = target,
                                status = status,
                                currentRuntimeGeneration = proxyEngine.rootStatusWatchGeneration.value,
                            )
                        }
                        if (status.running) {
                            proxyEngine.restoreTrafficStats(stateStore.state.value)
                        } else {
                            ProxyTrafficStatsService.reconcile(appContext, null)
                        }
                    }

                    while (isCurrentTarget()) {
                        try {
                            proxyEngine.observeRootStatus(target.runMode).collect { applyStatus(it) }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            AndroidAppLogger.warn(ProxyStatusWatchLogTag, "asteriskd status watch failed", error)
                        }
                        if (!isCurrentTarget()) break
                        val status = try {
                            proxyEngine.status(target.runMode, stateStore.state.value)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                        status?.let(::applyStatus)
                        if (!target.expectedRunning || !isCurrentTarget()) break
                        delay(RootStatusWatchRetryMillis.milliseconds)
                    }
                }
        }
    }

    LaunchedEffect(appContext, appState.enableTrafficStatsNotification) {
        if (!appState.enableTrafficStatsNotification) {
            ProxyTrafficStatsService.reconcile(appContext, null)
        }
    }
}

internal suspend fun observeProxyStatus(
    states: Flow<AppState>,
    readStatus: suspend (AppState) -> ProxyEngineStatus?,
    updateAppState: (((AppState) -> AppState) -> Unit),
) {
    states
        .distinctUntilChangedBy { state -> state.runMode to state.proxyRunning }
        .collect { snapshot ->
            if (snapshot.rootStatusWatchTarget() != null) return@collect
            synchronizeProxyStatus(
                currentState = { snapshot },
                readStatus = readStatus,
                updateAppState = updateAppState,
            )
        }
}

internal suspend fun synchronizeProxyStatus(
    currentState: () -> AppState,
    readStatus: suspend (AppState) -> ProxyEngineStatus?,
    updateAppState: (((AppState) -> AppState) -> Unit),
): Boolean {
    val snapshot = currentState()
    // Every run mode is probed: `proxyRunning` is not persisted, and the VPN Service runs in its
    // own process, so a tunnel that outlived this process must be discovered here.
    val status = readStatus(snapshot) ?: return false
    updateAppState { state ->
        if (state.runMode != snapshot.runMode || state.proxyRunning != snapshot.proxyRunning) {
            return@updateAppState state
        }
        state.withSynchronizedProxyStatus(status)
    }
    return true
}

internal data class RootStatusWatchTarget(
    val runMode: Int,
    val serviceControl: ServiceControlSettings,
    val expectedRunning: Boolean,
    val runtimeGeneration: Long,
)

internal fun AppState.rootStatusWatchTarget(runtimeGeneration: Long = 0L): RootStatusWatchTarget? {
    if (!runMode.isRootRunMode() || (!serviceControl.enabled && !proxyRunning)) return null
    return RootStatusWatchTarget(
        runMode = runMode,
        serviceControl = serviceControl,
        expectedRunning = proxyRunning,
        runtimeGeneration = runtimeGeneration,
    )
}

internal fun reduceObservedProxyStatus(
    currentState: AppState,
    target: RootStatusWatchTarget,
    status: ProxyEngineStatus,
    currentRuntimeGeneration: Long = target.runtimeGeneration,
): AppState {
    if (currentState.rootStatusWatchTarget(currentRuntimeGeneration) != target) return currentState
    return currentState.withSynchronizedProxyStatus(status)
}

private fun AppState.withSynchronizedProxyStatus(status: ProxyEngineStatus): AppState {
    val synchronizedRunMode = status.runMode
        ?.takeIf { status.running && it.isRootRunMode() }
        ?: runMode
    return if (proxyRunning == status.running && runMode == synchronizedRunMode) {
        this
    } else {
        copy(
            runMode = synchronizedRunMode,
            proxyRunning = status.running,
        )
    }
}

private const val RootStatusWatchRetryMillis = 5_000L
private const val ProxyStatusWatchLogTag = "ProxyStatusSynchronizer"
