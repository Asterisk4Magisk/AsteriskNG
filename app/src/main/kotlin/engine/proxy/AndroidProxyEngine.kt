// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import android.content.Context
import app.AppState
import app.R
import app.modes.RunModeVpnService
import engine.proxy.mode.AndroidModeProxyEngine
import engine.root.RootModeEngine
import engine.root.runtime.model.RootRuntimeMode
import engine.root.runtime.model.RootRuntimeOwner
import engine.stats.ProxyTrafficStatsRuntimeStore
import engine.stats.ProxyTrafficStatsService
import engine.vpn.VpnXrayEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import system.AndroidRootShellGateway

/**
 * Process-wide proxy engine shared by the UI, quick settings tile and broadcast control so
 * that every lifecycle operation is serialized by one mutex. VPN permission handling is
 * caller specific and is therefore supplied per start or restart request.
 */
class AndroidProxyEngine(
    context: Context,
    rootAccess: AndroidRootShellGateway,
) : ProxyLifecycleLock {
    private val appContext = context.applicationContext
    private var requestVpnPermission: VpnPermissionRequester = DenyVpnPermission
    private val vpnXrayEngine = VpnXrayEngine(
        context = appContext,
        requestVpnPermission = { intent -> requestVpnPermission(intent) },
    )
    private val rootEngines = RootModeEngine.createAll(appContext, rootAccess)
    private val rootEnginesByRunMode = rootEngines.associateBy(RootModeEngine::runMode)
    private val operationMutex = Mutex()
    private val mutableRootStatusWatchGeneration = MutableStateFlow(0L)
    private var activeEngine: AndroidModeProxyEngine? = null
    internal val rootStatusWatchGeneration: StateFlow<Long> =
        mutableRootStatusWatchGeneration.asStateFlow()

    suspend fun start(
        request: ProxyEngineStartRequest,
        requestVpnPermission: VpnPermissionRequester = DenyVpnPermission,
    ): ProxyEngineStatus = operationMutex.withLock {
        withVpnPermissionRequester(requestVpnPermission) {
            startUnlocked(request)
        }
    }

    suspend fun stop(preferredRunMode: Int? = null): ProxyEngineStatus = operationMutex.withLock {
        stopUnlocked(preferredRunMode)
    }

    suspend fun stopCurrentRunMode(runMode: Int): ProxyEngineStatus = operationMutex.withLock {
        stopRunModeUnlocked(runMode, shutdown = false)
    }

    suspend fun shutdownCurrentRunMode(runMode: Int): ProxyEngineStatus = operationMutex.withLock {
        stopRunModeUnlocked(runMode, shutdown = true)
    }

    // Never carry a ROOT engine or its local proxy into VPN, even if ROOT access was lost.
    internal suspend fun leaveRootForVpn(runMode: Int, shutdown: Boolean) {
        operationMutex.withLock {
            try {
                if (shutdown) rootEnginesByRunMode.getValue(runMode).shutdown()
            } finally {
                if (activeEngine is RootModeEngine) activeEngine = null
                LocalProxyRuntime.clear()
                ProxyTrafficStatsService.reconcile(appContext, null)
            }
        }
    }

    override suspend fun <T> withLifecycleLock(action: suspend () -> T): T =
        operationMutex.withLock { action() }

    suspend fun <T> changeRootCore(
        runMode: Int,
        onRootStopped: () -> Unit,
        action: suspend () -> T,
    ): T = operationMutex.withLock {
        // A resident supervisor also retains the old executable path. Republish on next start.
        if (runMode in rootEnginesByRunMode) {
            stopRunModeUnlocked(runMode, shutdown = true)
            onRootStopped()
        }
        action()
    }

    suspend fun restart(
        request: ProxyEngineStartRequest,
        requestVpnPermission: VpnPermissionRequester = DenyVpnPermission,
        onlyIfRunning: Boolean = false,
    ): ProxyEngineStatus {
        val status = operationMutex.withLock {
            if (onlyIfRunning) {
                val live = statusUnlocked(request.appState.runMode, request.appState)
                if (!live.running) return@withLock live
            }
            withVpnPermissionRequester(requestVpnPermission) {
                startUnlocked(request, explicitRestart = true)
            }
        }
        if (request.appState.runMode in rootEnginesByRunMode) {
            mutableRootStatusWatchGeneration.update { generation -> generation + 1L }
        }
        return status
    }

    /** Check under the lifecycle lock so applying a configuration cannot undo a stop. */
    suspend fun restartIfRunning(
        request: ProxyEngineStartRequest,
        requestVpnPermission: VpnPermissionRequester = DenyVpnPermission,
    ): ProxyEngineStatus = restart(request, requestVpnPermission, onlyIfRunning = true)

    private suspend fun <T> withVpnPermissionRequester(
        requester: VpnPermissionRequester,
        block: suspend () -> T,
    ): T {
        requestVpnPermission = requester
        return try {
            block()
        } finally {
            requestVpnPermission = DenyVpnPermission
        }
    }

    suspend fun reconfigureServiceControl(nextState: AppState): AppState {
        val appliedState = operationMutex.withLock {
            val rootEngine = rootEnginesByRunMode[nextState.runMode] ?: return@withLock nextState
            val selectedServer = nextState.proxyServers.firstOrNull { server ->
                server.id == nextState.selectedProxyServerId
            }
            if (selectedServer == null) {
                check(!nextState.serviceControl.enabled) {
                    appContext.getString(R.string.settings_service_control_proxy_server_required)
                }
                withContext(Dispatchers.Default) {
                    rootEngine.disableServiceControlWithoutConfig()
                }
                activeEngine = null
                return@withLock nextState.copy(proxyRunning = false)
            }
            val resolvedState = nextState.withResolvedDynamicLocalProxyPort(selectedServer)
            val request = ProxyEngineStartRequest(resolvedState, selectedServer)
                .withTrafficStatsConfig(appContext)
            val wasRunning = withContext(Dispatchers.Default) {
                rootEngine.reconfigureServiceControl(request)
            }
            activeEngine = rootEngine.takeIf { wasRunning }
            resolvedState.copy(proxyRunning = wasRunning)
        }
        mutableRootStatusWatchGeneration.update { generation -> generation + 1L }
        return appliedState
    }

    /**
     * Reads the live proxy status. A stopped proxy or disabled statistics always stop the
     * traffic stats service; only callers that confirm the running state for the visible UI
     * pass [restoreTrafficStats] to bring the notification back after the app process was
     * recreated while a ROOT runtime kept running.
     */
    suspend fun status(
        preferredRunMode: Int? = null,
        appState: AppState? = null,
        restoreTrafficStats: Boolean = false,
    ): ProxyEngineStatus = operationMutex.withLock {
        statusUnlocked(preferredRunMode, appState, restoreTrafficStats)
    }

    /** Reads ROOT status without adopting the engine or starting runtime monitors. */
    internal suspend fun readRootStatus(runMode: Int): ProxyEngineStatus = operationMutex.withLock {
        normalizeRootRuntimeStatus(rootEnginesByRunMode.getValue(runMode).readStatus(), ::rootRunMode)
    }

    internal fun observeRootStatus(runMode: Int): Flow<ProxyEngineStatus> {
        val engine = rootEnginesByRunMode[runMode] ?: return emptyFlow()
        return engine.observeStatus().map { status ->
            normalizeRootRuntimeStatus(status, ::rootRunMode)
        }
    }

    private suspend fun startUnlocked(
        request: ProxyEngineStartRequest,
        explicitRestart: Boolean = false,
    ): ProxyEngineStatus = withContext(Dispatchers.Default) {
        val nextEngine = request.appState.runMode.engine()
        // Only leaveRootForVpn may release a ROOT owner on a transition to VPN.
        check(nextEngine !== vpnXrayEngine || activeEngine !is RootModeEngine) {
            "Cannot start VPN before leaving ROOT mode"
        }
        val switching = activeEngine?.let { it !== nextEngine } == true
        // Reuse a live engine before resolving ports that it may already own.
        if (!explicitRestart && !switching) {
            nextEngine.resumeIfRunning(request)?.let { status ->
                activeEngine = nextEngine
                status.withTrafficStatsReconciled(request.appState, restore = true)
                return@withContext status.copy(appState = request.appState)
            }
        }
        ProxyTrafficStatsService.reconcile(appContext, null)
        val resolvedBaseRequest = request.copy(
            appState = request.appState.withResolvedDynamicLocalProxyPort(request.selectedServer),
        )
        val currentEngine = findEngineToStop(resolvedBaseRequest.appState.runMode)
        val resolvedRequest = resolvedBaseRequest.withTrafficStatsConfig(
            context = appContext,
            verifyPortAvailability = currentEngine !is RootModeEngine,
        )
        val rootToRootRestart = explicitRestart && currentEngine is RootModeEngine && nextEngine is RootModeEngine
        if (currentEngine != null && currentEngine !== nextEngine && !rootToRootRestart) {
            if (currentEngine is RootModeEngine) currentEngine.shutdown() else currentEngine.stop()
        }
        activeEngine = nextEngine
        runCatching {
            // During a mode switch the previous owner must stop before ROOT preflight.
            val resumed = if (switching && !explicitRestart && nextEngine is RootModeEngine) {
                nextEngine.resumeIfRunning(resolvedRequest)
            } else null
            (resumed ?: nextEngine.start(resolvedRequest, explicitRestart))
                .copy(appState = resolvedRequest.appState)
        }.onSuccess { status ->
            val runtime = if (status.running) resolvedRequest.trafficStatsRuntime() else null
            ProxyTrafficStatsService.reconcile(appContext, runtime)
        }.onFailure {
            ProxyTrafficStatsService.reconcile(appContext, null)
        }.getOrThrow()
    }

    private suspend fun stopUnlocked(preferredRunMode: Int? = null): ProxyEngineStatus = withContext(Dispatchers.Default) {
        if (preferredRunMode == RunModeVpnService && activeEngine is RootModeEngine) {
            return@withContext vpnXrayEngine.stop()
        }
        ProxyTrafficStatsService.reconcile(appContext, null)
        val engine = findEngineToStop(preferredRunMode)
        val stoppedMode = engine?.runMode
        engine?.stop()
        activeEngine = null
        ProxyEngineStatus(running = false, runMode = stoppedMode)
    }

    private suspend fun stopRunModeUnlocked(runMode: Int, shutdown: Boolean): ProxyEngineStatus =
        withContext(Dispatchers.Default) {
            val engine = runMode.engine()
            if (engine === vpnXrayEngine && activeEngine is RootModeEngine) {
                return@withContext engine.stop()
            }

            suspend fun stop(target: AndroidModeProxyEngine): ProxyEngineStatus =
                if (shutdown && target is RootModeEngine) target.shutdown() else target.stop()

            if (!shutdown) ProxyTrafficStatsService.reconcile(appContext, null)
            val active = activeEngine
            if (active != null && active !== engine) stop(active)
            val status = stop(engine)
            activeEngine = null
            if (shutdown) ProxyTrafficStatsService.reconcile(appContext, null)
            status
        }

    private suspend fun findEngineToStop(preferredRunMode: Int?): AndroidModeProxyEngine? {
        activeEngine?.let { return it }
        if (preferredRunMode == RunModeVpnService) return vpnXrayEngine.takeIf { it.status().running }
        // All ROOT modes share one supervisor. Keep this snapshot local to the lookup.
        val snapshot = rootEngines.first().readStatus().rootSnapshot
        if (snapshot?.owner != RootRuntimeOwner.AsteriskNg) {
            return vpnXrayEngine.takeIf { it.status().running }
        }
        preferredRunMode?.let(rootEnginesByRunMode::get)?.let { return it }
        // With no preferred mode, a live VPN takes precedence over an idle monitor.
        if (!snapshot.running && vpnXrayEngine.status().running) {
            return vpnXrayEngine
        }
        return rootRunMode(snapshot.mode)?.let(rootEnginesByRunMode::get) ?: rootEngines.first()
    }

    private suspend fun statusUnlocked(
        preferredRunMode: Int? = null,
        appState: AppState? = null,
        restoreTrafficStats: Boolean = false,
    ): ProxyEngineStatus = withContext(Dispatchers.Default) {
        if (preferredRunMode == RunModeVpnService) {
            val status = vpnXrayEngine.status()
            // A stale VPN request must neither query nor displace the current ROOT owner.
            if (activeEngine is RootModeEngine) return@withContext status
            activeEngine = vpnXrayEngine.takeIf { status.running }
            return@withContext status.withTrafficStatsReconciled(appState, restoreTrafficStats)
        }
        var rootStatus: ProxyEngineStatus? = null

        suspend fun probeRoot(engine: RootModeEngine): ProxyEngineStatus {
            rootStatus?.let { return it }
            return normalizeRootRuntimeStatus(engine.status(), ::rootRunMode).also { rootStatus = it }
        }

        fun accept(status: ProxyEngineStatus, source: AndroidModeProxyEngine): ProxyEngineStatus {
            activeEngine = status.runMode?.let(rootEnginesByRunMode::get) ?: source
            return status.withTrafficStatsReconciled(appState, restoreTrafficStats)
        }

        val active = activeEngine
        val activeStatus = when (active) {
            is RootModeEngine -> probeRoot(active)
            else -> active?.status()
        }
        if (activeStatus?.running == true) {
            return@withContext accept(activeStatus, checkNotNull(active))
        }

        var fallbackStatus = activeStatus
        preferredRunMode?.engine()?.let { preferredEngine ->
            val preferredStatus = if (preferredEngine is RootModeEngine) {
                probeRoot(preferredEngine)
            } else {
                preferredEngine.status()
            }
            if (preferredStatus.running) {
                return@withContext accept(preferredStatus, preferredEngine)
            }
            if (preferredStatus.rootSnapshot != null || fallbackStatus?.rootSnapshot == null) {
                fallbackStatus = preferredStatus
            }
        }

        if (rootStatus == null) {
            val probeEngine = rootEngines.first()
            val status = probeRoot(probeEngine)
            if (status.running) return@withContext accept(status, probeEngine)
            if (status.rootSnapshot != null && fallbackStatus?.rootSnapshot == null) {
                fallbackStatus = status
            }
        }

        if (active !== vpnXrayEngine) {
            val status = vpnXrayEngine.status()
            if (status.running) return@withContext accept(status, vpnXrayEngine)
        }

        activeEngine = null
        (fallbackStatus ?: ProxyEngineStatus(running = false, runMode = preferredRunMode))
            .withTrafficStatsReconciled(appState, restoreTrafficStats)
    }

    private fun rootRunMode(mode: RootRuntimeMode): Int? = rootEngines
        .firstOrNull { engine -> engine.daemonMode.wireValue == mode.wireValue }
        ?.runMode

    private fun Int.engine(): AndroidModeProxyEngine {
        return rootEnginesByRunMode[this] ?: vpnXrayEngine
    }

    private fun ProxyEngineStatus.withTrafficStatsReconciled(
        appState: AppState?,
        restore: Boolean,
    ): ProxyEngineStatus {
        if (!running) {
            ProxyTrafficStatsService.reconcile(appContext, null)
            return this
        }
        if (appState == null) {
            return this
        }
        if (!appState.enableTrafficStatsNotification) {
            ProxyTrafficStatsService.reconcile(appContext, null)
            return this
        }
        // Status reads from background entry points must not start the foreground service;
        // starting it right before a stop request only causes start/stop churn.
        if (restore) {
            restoreTrafficStats(appState)
        }
        return this
    }

    /** Restores the traffic stats notification for a runtime the caller observed running. */
    internal fun restoreTrafficStats(appState: AppState) {
        if (!appState.enableTrafficStatsNotification) return
        ProxyTrafficStatsRuntimeStore.read(appContext, appState.runMode)?.let { runtime ->
            ProxyTrafficStatsService.reconcile(appContext, runtime)
        }
    }
}

internal fun normalizeRootRuntimeStatus(
    probed: ProxyEngineStatus,
    runModeFor: (RootRuntimeMode) -> Int?,
): ProxyEngineStatus {
    val snapshot = probed.rootSnapshot ?: return probed
    val activeRunMode = runModeFor(snapshot.mode) ?: probed.runMode ?: return probed
    return ProxyEngineStatus.fromRootSnapshot(
        localOwner = RootRuntimeOwner.AsteriskNg,
        runMode = activeRunMode,
        snapshot = snapshot,
    )
}
