// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import app.AppState
import engine.network.isPort
import engine.network.isTcpPortAvailable
import engine.network.toPortOrNull
import engine.root.RootModeEngine
import engine.vpn.VpnDefaults
import engine.xray.XrayStatsApiListenAddress
import kotlin.random.Random

internal fun AppState.xrayStatsApiExcludedPorts(): Set<Int> {
    return buildSet {
        add(localProxyPort.toPortOrNull() ?: VpnDefaults.LOCAL_PROXY_PORT)
        add(transparentProxyPort.toPortOrNull() ?: RootModeEngine.DefaultTproxyPort)
        add(bpf2SocksBridgePort.toPortOrNull() ?: RootModeEngine.DefaultBpf2SocksBridgePort)
        add(socks5ProxyPort.toPortOrNull() ?: RootModeEngine.DefaultTun2SocksProxyPort)
    }
}

/**
 * Picks a new stats API port below the kernel's default ephemeral range (32768-60999), so the
 * port is not handed out to outgoing connections before a boot-time core binds it.
 */
private fun findAvailableXrayStatsApiPort(
    excludedPorts: Set<Int>,
): Int {
    repeat(AvailablePortAttempts) {
        val port = Random.nextInt(XrayStatsApiPortRange.first, XrayStatsApiPortRange.last + 1)
        if (port !in excludedPorts && isTcpPortAvailable(XrayStatsApiListenAddress, port)) {
            return port
        }
    }
    error("No available Xray stats API port")
}

/**
 * The running core and the ROOT boot script share a port. Check availability only when
 * starting without a ROOT runtime that may already be listening on the stored port.
 */
internal fun resolveXrayStatsApiPort(
    preferredPort: Int?,
    excludedPorts: Set<Int>,
    verifyAvailability: Boolean,
): Int {
    val port = preferredPort?.takeIf { value ->
        value.isPort() && value !in excludedPorts &&
            (!verifyAvailability || isTcpPortAvailable(XrayStatsApiListenAddress, value))
    }
    return port ?: findAvailableXrayStatsApiPort(excludedPorts)
}

private val XrayStatsApiPortRange = 20_000..32_767
private const val AvailablePortAttempts = 32
