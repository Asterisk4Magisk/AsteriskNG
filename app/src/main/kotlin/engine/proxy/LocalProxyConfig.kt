// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import app.AppState
import app.ProxyServerState
import app.modes.RunModeBpf2Socks
import app.modes.RunModeTproxy
import engine.network.findAvailableTcpPort
import engine.network.isTcpPortAvailable
import engine.network.NetworkDefaults
import engine.network.toPortOrNull
import engine.root.RootModeEngine
import engine.vpn.VpnDefaults
import engine.xray.XrayProtocols
import engine.xray.usesCustomInbounds
import engine.xray.xraySniffing
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val LocalProxyLoopbackAddress = NetworkDefaults.IPV4_LOOPBACK_ADDRESS
private const val LocalProxyAllInterfacesAddress = NetworkDefaults.IPV4_ANY_ADDRESS

internal data class LocalProxyOptions(
    val listenAddress: String,
    val port: Int,
    val username: String,
    val password: String,
)

internal object LocalProxyRuntime {
    private val currentOptions = AtomicReference<LocalProxyOptions?>()

    /** Reads the proxy of a tunnel hosted by another process; see [attachExternalSource]. */
    @Volatile
    private var externalSource: (() -> LocalProxyOptions?)? = null

    fun update(options: LocalProxyOptions) {
        currentOptions.set(options)
    }

    fun clear() {
        currentOptions.set(null)
    }

    /**
     * Lets [current] fall back to a runtime that lives in another process, such as the VPN
     * Service. That runtime publishes its proxy itself, so it is read on demand instead of being
     * mirrored here, and a process that just started sees it without asking for a status first.
     */
    fun attachExternalSource(source: () -> LocalProxyOptions?) {
        externalSource = source
    }

    fun current(): LocalProxyOptions? {
        return currentOptions.get() ?: externalSource?.invoke()
    }
}

internal fun AppState.withResolvedDynamicLocalProxyPort(selectedServer: ProxyServerState): AppState {
    if (selectedServer.usesCustomInbounds) return this
    val configuredPort = localProxyPort.toPortOrNull()
    val excludedPorts = localProxyExcludedPorts()
    if (!enableDynamicLocalProxyPort) {
        check((configuredPort ?: VpnDefaults.LOCAL_PROXY_PORT) !in excludedPorts) {
            "Local proxy port conflicts with another configured port"
        }
        return this
    }

    val listenAddress = localProxyListenAddress()
    val currentOptions = LocalProxyRuntime.current()
    val canKeepConfiguredPort = configuredPort != null &&
        configuredPort !in excludedPorts &&
        (
            isTcpPortAvailable(listenAddress, configuredPort) ||
                currentOptions?.matches(listenAddress, configuredPort) == true
            )
    val resolvedPort = when {
        canKeepConfiguredPort -> configuredPort
        else -> findAvailableTcpPort(listenAddress, excludedPorts) ?: error("No free local proxy port")
    }
    val resolvedPortText = resolvedPort.toString()
    return if (localProxyPort == resolvedPortText) this else copy(localProxyPort = resolvedPortText)
}

internal fun AppState.toLocalProxyOptions(): LocalProxyOptions {
    return LocalProxyOptions(
        listenAddress = localProxyListenAddress(),
        port = localProxyPort.toPortOrNull() ?: VpnDefaults.LOCAL_PROXY_PORT,
        username = localProxyUsername.trim(),
        password = localProxyPassword,
    )
}

internal fun buildLocalSocksInbound(
    appState: AppState,
    tag: String,
    options: LocalProxyOptions,
): JsonObject {
    return buildJsonObject {
        put("tag", tag)
        put("listen", options.listenAddress)
        put("port", options.port)
        put("protocol", XrayProtocols.SOCKS)
        put("settings", options.toSocksInboundSettings())
        put("sniffing", appState.xraySniffing())
    }
}

private fun AppState.localProxyListenAddress(): String {
    return if (localProxyListenAllInterfaces) {
        LocalProxyAllInterfacesAddress
    } else {
        LocalProxyLoopbackAddress
    }
}

private fun AppState.localProxyExcludedPorts(): Set<Int> {
    return buildSet {
        if (runMode == RunModeTproxy) {
            add(transparentProxyPort.toPortOrNull() ?: RootModeEngine.DefaultTproxyPort)
        }
        flowMetadataPort()?.let(::add)
        if (runMode == RunModeBpf2Socks) {
            add(bpf2SocksBridgePort.toPortOrNull() ?: RootModeEngine.DefaultBpf2SocksBridgePort)
        }
    }
}

private fun LocalProxyOptions.matches(listenAddress: String, port: Int): Boolean {
    return this.port == port &&
        (
            this.listenAddress == listenAddress ||
                this.listenAddress == LocalProxyAllInterfacesAddress &&
                listenAddress == LocalProxyLoopbackAddress
            )
}

private fun LocalProxyOptions.toSocksInboundSettings(): JsonObject {
    return buildJsonObject {
        put("auth", if (username.isBlank()) "noauth" else "password")
        put("udp", true)
        put("userLevel", 0)
        if (listenAddress == LocalProxyLoopbackAddress) {
            put("ip", LocalProxyLoopbackAddress)
        }
        if (username.isNotBlank()) {
            put(
                "users",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("user", username)
                            put("pass", password)
                        },
                    )
                },
            )
        }
    }
}
