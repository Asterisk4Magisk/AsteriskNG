// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import android.content.Context
import android.content.Intent
import app.AppState
import app.ProxyServerState
import app.displayTitle
import app.modes.isRootRunMode
import engine.root.runtime.model.RootRuntimeOwner
import engine.root.runtime.model.RootRuntimeSnapshot
import engine.stats.ProxyTrafficStatsRuntime
import engine.stats.ProxyTrafficStatsRuntimeStore
import engine.stats.resolveXrayStatsApiPort
import engine.stats.xrayStatsApiExcludedPorts
import engine.xray.XrayStatsApiConfig
import engine.xray.xrayStatsApiSocketFile
import engine.xray.customXrayConfig
import utils.objectValue
import utils.stringValue

/** Asks the user for VPN consent; returns whether it was granted. */
typealias VpnPermissionRequester = suspend (Intent) -> Boolean

/** Used by entry points that cannot show the system VPN consent dialog. */
val DenyVpnPermission: VpnPermissionRequester = { false }

data class ProxyEngineStartRequest(
    val appState: AppState,
    val selectedServer: ProxyServerState,
    val xrayStatsApiSocketPath: String? = null,
    val xrayStatsApiPort: Int? = null,
) {
    internal val customConfig by lazy { selectedServer.customXrayConfig() }
}

data class ProxyEngineStatus(
    val running: Boolean,
    val runMode: Int? = null,
    val appState: AppState? = null,
    val rootSnapshot: RootRuntimeSnapshot? = null,
) {
    companion object {
        fun fromRootSnapshot(
            localOwner: RootRuntimeOwner,
            runMode: Int,
            snapshot: RootRuntimeSnapshot,
        ): ProxyEngineStatus = ProxyEngineStatus(
            running = snapshot.owner == localOwner && snapshot.running,
            runMode = runMode,
            rootSnapshot = snapshot,
        )
    }
}

internal fun ProxyEngineStartRequest.xrayStatsApiConfig(): XrayStatsApiConfig? {
    if (xrayStatsApiSocketPath == null && xrayStatsApiPort == null) return null
    return XrayStatsApiConfig.fromEndpoint(
        socketPath = xrayStatsApiSocketPath,
        port = xrayStatsApiPort,
        apiTag = customConfig?.json?.objectValue("api")?.stringValue("tag"),
    )
}

internal fun ProxyEngineStartRequest.trafficStatsRuntime(): ProxyTrafficStatsRuntime? =
    xrayStatsApiConfig()?.let { config -> ProxyTrafficStatsRuntime(config, selectedServer.displayTitle()) }

internal fun ProxyEngineStartRequest.withTrafficStatsConfig(
    context: Context,
    verifyPortAvailability: Boolean = false,
): ProxyEngineStartRequest {
    if (!appState.enableTrafficStatsNotification) {
        return this
    }
    if (!appState.runMode.isRootRunMode()) {
        return copy(xrayStatsApiSocketPath = context.xrayStatsApiSocketFile().absolutePath)
    }
    val storedPort = ProxyTrafficStatsRuntimeStore.readRootPort(context)
    val port = resolveXrayStatsApiPort(
        preferredPort = storedPort,
        excludedPorts = appState.xrayStatsApiExcludedPorts(),
        verifyAvailability = verifyPortAvailability,
    )
    if (port != storedPort) {
        ProxyTrafficStatsRuntimeStore.writeRootPort(context, port)
    }
    return copy(xrayStatsApiPort = port)
}
