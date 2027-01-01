// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings

import app.AppState
import app.DefaultConnectionTestConcurrent
import app.DefaultConnectionTestTimeoutSeconds
import app.DefaultConnectionTestUrl
import app.effectiveFakeDnsEnabled
import app.modes.RunModeBpf2Socks
import app.modes.RunModeTproxy
import app.modes.usesRootSocksBridge
import engine.xray.XrayObservatorySettings
import features.settings.sheets.sanitizeMuxUdp443Index

internal data class TunSettingsDraft(
    val mtu: String = "",
    val vpnDns: String = "",
    val ipv4Cidr: String = "",
    val ipv6Cidr: String = "",
)

internal fun AppState.toTunSettingsDraft(): TunSettingsDraft {
    return TunSettingsDraft(
        mtu = tunMtu,
        vpnDns = tunVpnDns,
        ipv4Cidr = tunIpv4Cidr,
        ipv6Cidr = tunIpv6Cidr,
    )
}

internal data class LocalProxySettingsDraft(
    val transparentProxyPort: String = "",
    val bpf2SocksBridgePort: String = "",
    val socks5ProxyPort: String = "",
    val port: String = "",
    val enableDynamicPort: Boolean = false,
    val listenAllInterfaces: Boolean = false,
    val username: String = "",
    val password: String = "",
)

internal fun AppState.toLocalProxySettingsDraft(): LocalProxySettingsDraft {
    return LocalProxySettingsDraft(
        transparentProxyPort = transparentProxyPort,
        bpf2SocksBridgePort = bpf2SocksBridgePort,
        socks5ProxyPort = socks5ProxyPort,
        port = localProxyPort,
        enableDynamicPort = enableDynamicLocalProxyPort,
        listenAllInterfaces = localProxyListenAllInterfaces,
        username = localProxyUsername,
        password = localProxyPassword,
    )
}

internal fun AppState.withLocalProxySettings(draft: LocalProxySettingsDraft, editedRunMode: Int): AppState {
    if (runMode != editedRunMode) return this
    val updated = if (proxyRunning) this else copy(
        transparentProxyPort = if (runMode == RunModeTproxy) draft.transparentProxyPort.trim() else transparentProxyPort,
        bpf2SocksBridgePort = if (runMode == RunModeBpf2Socks) draft.bpf2SocksBridgePort.trim() else bpf2SocksBridgePort,
        socks5ProxyPort = if (runMode.usesRootSocksBridge()) draft.socks5ProxyPort.trim() else socks5ProxyPort,
    )
    return updated.copy(
        localProxyPort = draft.port.trim(),
        enableDynamicLocalProxyPort = draft.enableDynamicPort,
        localProxyListenAllInterfaces = draft.listenAllInterfaces,
        localProxyUsername = draft.username.trim(),
        localProxyPassword = draft.password,
    )
}

internal data class DnsSettingsDraft(
    val enableVpnLocalDns: Boolean = true,
    val enableFakeDns: Boolean = false,
    val fakeDnsIpv4Pool: String = engine.network.DefaultFakeIpIpv4Pool,
    val enableResolveProxyServerDomain: Boolean = false,
    val proxyDns: List<String> = emptyList(),
    val directDns: List<String> = emptyList(),
    val directDnsDomains: List<String> = emptyList(),
    val enableDirectDnsForProxyServerDomains: Boolean = true,
    val enableDnsParallelQuery: Boolean = false,
    val enableDnsServeStale: Boolean = false,
    val enableDnsValidateRegion: Boolean = true,
    val dnsUseSystemHosts: Boolean = false,
    val dnsHosts: List<String> = emptyList(),
)

internal fun AppState.toDnsSettingsDraft(): DnsSettingsDraft {
    return DnsSettingsDraft(
        enableVpnLocalDns = enableVpnLocalDns,
        enableFakeDns = effectiveFakeDnsEnabled,
        fakeDnsIpv4Pool = fakeDnsIpv4Pool,
        enableResolveProxyServerDomain = enableResolveProxyServerDomain,
        proxyDns = proxyDns,
        directDns = directDns,
        directDnsDomains = directDnsDomains,
        enableDirectDnsForProxyServerDomains = enableDirectDnsForProxyServerDomains,
        enableDnsParallelQuery = enableDnsParallelQuery,
        enableDnsServeStale = enableDnsServeStale,
        enableDnsValidateRegion = enableDnsValidateRegion,
        dnsUseSystemHosts = dnsUseSystemHosts,
        dnsHosts = dnsHosts,
    )
}

internal data class MuxSettingsDraft(
    val enabled: Boolean = false,
    val concurrency: String = "",
    val xudpConcurrency: String = "",
    val xudpProxyUdp443: Int = 0,
)

internal fun AppState.toMuxSettingsDraft(): MuxSettingsDraft {
    return MuxSettingsDraft(
        enabled = enableMux,
        concurrency = muxConcurrency,
        xudpConcurrency = muxXudpConcurrency,
        xudpProxyUdp443 = sanitizeMuxUdp443Index(muxXudpProxyUdp443),
    )
}

internal data class FragmentSettingsDraft(
    val enabled: Boolean = false,
    val packets: String = "",
    val length: String = "",
    val interval: String = "",
)

internal fun AppState.toFragmentSettingsDraft(): FragmentSettingsDraft {
    return FragmentSettingsDraft(
        enabled = enableFragment,
        packets = fragmentPackets,
        length = fragmentLength,
        interval = fragmentInterval,
    )
}

internal data class TransportSettingsDraft(
    val mux: MuxSettingsDraft = MuxSettingsDraft(),
    val fragment: FragmentSettingsDraft = FragmentSettingsDraft(),
)

internal data class ProbeSettingsDraft(
    val url: String = DefaultConnectionTestUrl,
    val concurrent: String = DefaultConnectionTestConcurrent.toString(),
    val timeoutSeconds: String = DefaultConnectionTestTimeoutSeconds.toString(),
    val observatory: XrayObservatorySettings = XrayObservatorySettings(),
    val sampling: String = observatory.leastLoadSampling.toString(),
)
