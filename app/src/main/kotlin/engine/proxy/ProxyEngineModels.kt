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
import engine.stats.prepareXrayStatsApiSocketDirectory
import engine.stats.resolveXrayStatsApiPort
import engine.stats.xrayStatsApiExcludedPorts
import engine.stats.xrayStatsApiSocketPath
import engine.xray.XrayStatsApiConfig
import engine.xray.xrayStatsApiTag

/** Asks the user for VPN consent; returns whether it was granted. */
typealias VpnPermissionRequester = suspend (Intent) -> Boolean

/** Used by entry points that cannot show the system VPN consent dialog. */
val DenyVpnPermission: VpnPermissionRequester = { false }

data class ProxyEngineStartRequest(
    val appState: AppState,
    val selectedServer: ProxyServerState,
    val xrayStatsApiSocketPath: String? = null,
    val xrayStatsApiPort: Int? = null,
)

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
    val apiTag = selectedServer.server.xrayStatsApiTag()
    val socketPath = xrayStatsApiSocketPath?.takeIf(String::isNotBlank)
    if (socketPath != null) {
        return XrayStatsApiConfig(socketPath = socketPath, apiTag = apiTag)
    }
    val port = xrayStatsApiPort?.takeIf { it in 1..65_535 } ?: return null
    return XrayStatsApiConfig(port = port, apiTag = apiTag)
}

/**
 * Adds the stats API inbound to a configuration that is about to be published.
 *
 * ROOT modes keep a loopback TCP listener because a root-created Unix socket cannot be reached
 * by this app under SELinux; asteriskd rejects every other UID on that port. The port is
 * persisted as soon as it is allocated, so the running core and the ROOT boot script share it.
 * The VPN core runs under this app's UID and uses a filesystem socket instead, so no TCP
 * listener exists to be discovered through /proc/net/tcp.
 */
internal fun ProxyEngineStartRequest.withTrafficStatsConfig(
    context: Context,
): Pair<ProxyEngineStartRequest, ProxyTrafficStatsRuntime?> {
    if (!appState.enableTrafficStatsNotification) {
        return this to null
    }
    if (!appState.runMode.isRootRunMode()) {
        context.prepareXrayStatsApiSocketDirectory()
        val request = copy(xrayStatsApiSocketPath = context.xrayStatsApiSocketPath())
        val statsApiConfig = checkNotNull(request.xrayStatsApiConfig())
        val runtime = ProxyTrafficStatsRuntime(
            socketPath = statsApiConfig.socketPath,
            serverName = selectedServer.displayTitle(),
            apiTag = statsApiConfig.apiTag,
        )
        return request to runtime
    }
    val storedPort = ProxyTrafficStatsRuntimeStore.readPort(context)
    val port = resolveXrayStatsApiPort(
        preferredPort = storedPort,
        excludedPorts = appState.xrayStatsApiExcludedPorts(),
    )
    if (port != storedPort) {
        ProxyTrafficStatsRuntimeStore.writePort(context, port)
    }
    val request = copy(xrayStatsApiPort = port)
    val statsApiConfig = checkNotNull(request.xrayStatsApiConfig())
    val runtime = ProxyTrafficStatsRuntime(
        port = statsApiConfig.port,
        serverName = selectedServer.displayTitle(),
        apiTag = statsApiConfig.apiTag,
    )
    return request to runtime
}
