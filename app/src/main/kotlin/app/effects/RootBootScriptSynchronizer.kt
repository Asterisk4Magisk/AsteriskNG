// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app.effects

import android.content.Context
import app.AppState
import app.modes.isRootRunMode
import data.AndroidAppStateStore
import engine.proxy.withResolvedDynamicLocalProxyPort
import engine.stats.ProxyTrafficStatsRuntimeStore
import engine.xray.XrayObservatorySettings
import features.logs.AndroidAppLogger
import features.proxy.server.model.ProxyServer
import features.routing.model.RouteRule
import features.settings.usecase.RootBootScriptResult
import features.subscription.availableSubscriptionGroupIds
import features.subscription.hasProxyChain
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

internal suspend fun synchronizeRootBootScript(
    context: Context,
    stateStore: AndroidAppStateStore,
    refreshBootScript: suspend (AppState) -> RootBootScriptResult,
) {
    // The boot script bakes in the stats API port, so a port replaced by a start refreshes it.
    combine(
        stateStore.state,
        ProxyTrafficStatsRuntimeStore.observeRootPort(context),
    ) { state, statsApiPort -> state.toRootBootScriptRefresh(statsApiPort) }
        .distinctUntilChanged { previous, next -> previous.signature == next.signature }
        .conflate()
        .collect { refresh ->
            val current = refresh.appState
            val state = current.withResolvedDynamicLocalProxyPort()
            if (state != current) {
                stateStore.update { latest -> if (latest == current) state else latest }
                return@collect
            }
            if (!state.enableRootBootScript || !state.runMode.isRootRunMode()) {
                return@collect
            }
            when (refreshBootScript(state)) {
                RootBootScriptResult.Success, RootBootScriptResult.MissingServer -> Unit
                RootBootScriptResult.RootUnavailable -> AndroidAppLogger.warn(
                    LogTag,
                    "Skipped ROOT boot script refresh because root access is unavailable",
                )
                is RootBootScriptResult.Failed -> Unit
            }
        }
}

private data class RootBootScriptRefresh(
    val appState: AppState,
    val signature: RootBootScriptSignature,
)

private data class RootBootScriptSignature(
    val enabled: Boolean,
    val enableTrafficStatsNotification: Boolean,
    val statsApiPort: Int?,
    val enableAppListEnhancement: Boolean,
    val runMode: Int,
    val selectedProxyServerId: Int,
    val proxyServers: List<RootBootScriptProxyServerState>,
    val subscriptionProxyChains: Map<Int, Pair<Int?, Int?>>,
    val availableSubscriptionGroupIds: Set<Int>,
    val enableResolveProxyServerDomain: Boolean,
    val routeDomainStrategy: Int,
    val defaultRouteOutboundTag: String,
    val routeRules: List<RouteRule>,
    val coreLogLevel: Int,
    val enableAccessLog: Boolean,
    val enableSniffing: Boolean,
    val enableSniffingRouteOnly: Boolean,
    val enableMux: Boolean,
    val muxConcurrency: String,
    val muxXudpConcurrency: String,
    val muxXudpProxyUdp443: Int,
    val enableFragment: Boolean,
    val fragmentPackets: String,
    val fragmentLength: String,
    val fragmentInterval: String,
    val connectionTestUrl: String,
    val observatorySettings: XrayObservatorySettings,
    val enableIpv6: Boolean,
    val enableIpv6Prefer: Boolean,
    val enableFakeDns: Boolean,
    val fakeDnsIpv4Pool: String,
    val proxyDns: List<String>,
    val directDns: List<String>,
    val directDnsDomains: List<String>,
    val enableDirectDnsForProxyServerDomains: Boolean,
    val enableDnsParallelQuery: Boolean,
    val enableDnsServeStale: Boolean,
    val enableDnsValidateRegion: Boolean,
    val dnsHosts: List<String>,
    val localProxyPort: String,
    val enableDynamicLocalProxyPort: Boolean,
    val localProxyListenAllInterfaces: Boolean,
    val localProxyUsername: String,
    val localProxyPassword: String,
    val transparentProxyPort: String,
    val bpf2SocksBridgePort: String,
    val enableRootFakeIcmp: Boolean,
    val enableRootIpv6Disabler: Boolean,
    val enableRootEbpfRules: Boolean,
    val enableRootEbpfDirectCidrBypass: Boolean,
    val socks5ProxyPort: String,
    val externalInterfaces: List<String>,
    val ignoredInterfaces: List<String>,
    val privateAddressCidrs: List<String>,
    val proxyAppListMode: Int,
    val proxyAppListSelectedApps: List<String>,
)

private data class RootBootScriptProxyServerState(
    val id: Int,
    val groupId: Int,
    val server: ProxyServer<*>,
)

private fun AppState.toRootBootScriptRefresh(statsApiPort: Int?): RootBootScriptRefresh {
    val subscriptionProxyChains = subscriptionGroups.filter { it.hasProxyChain }.associate { it.id to (it.detour to it.landing) }
    return RootBootScriptRefresh(
        appState = this,
        signature = RootBootScriptSignature(
            enabled = enableRootBootScript,
            enableTrafficStatsNotification = enableTrafficStatsNotification,
            statsApiPort = statsApiPort,
            enableAppListEnhancement = enableAppListEnhancement,
            runMode = runMode,
            selectedProxyServerId = selectedProxyServerId,
            proxyServers = proxyServers.map { proxyServer ->
                RootBootScriptProxyServerState(
                    id = proxyServer.id,
                    groupId = proxyServer.groupId,
                    server = proxyServer.server,
                )
            },
            subscriptionProxyChains = subscriptionProxyChains,
            availableSubscriptionGroupIds = availableSubscriptionGroupIds(),
            enableResolveProxyServerDomain = enableResolveProxyServerDomain,
            routeDomainStrategy = routeDomainStrategy,
            defaultRouteOutboundTag = defaultRouteOutboundTag,
            routeRules = routeRules,
            coreLogLevel = coreLogLevel,
            enableAccessLog = enableAccessLog,
            enableSniffing = enableSniffing,
            enableSniffingRouteOnly = enableSniffingRouteOnly,
            enableMux = enableMux,
            muxConcurrency = muxConcurrency,
            muxXudpConcurrency = muxXudpConcurrency,
            muxXudpProxyUdp443 = muxXudpProxyUdp443,
            enableFragment = enableFragment,
            fragmentPackets = fragmentPackets,
            fragmentLength = fragmentLength,
            fragmentInterval = fragmentInterval,
            connectionTestUrl = connectionTestUrl,
            observatorySettings = observatorySettings,
            enableIpv6 = enableIpv6,
            enableIpv6Prefer = enableIpv6Prefer,
            enableFakeDns = enableFakeDns,
            fakeDnsIpv4Pool = fakeDnsIpv4Pool,
            proxyDns = proxyDns,
            directDns = directDns,
            directDnsDomains = directDnsDomains,
            enableDirectDnsForProxyServerDomains = enableDirectDnsForProxyServerDomains,
            enableDnsParallelQuery = enableDnsParallelQuery,
            enableDnsServeStale = enableDnsServeStale,
            enableDnsValidateRegion = enableDnsValidateRegion,
            dnsHosts = dnsHosts,
            localProxyPort = localProxyPort,
            enableDynamicLocalProxyPort = enableDynamicLocalProxyPort,
            localProxyListenAllInterfaces = localProxyListenAllInterfaces,
            localProxyUsername = localProxyUsername,
            localProxyPassword = localProxyPassword,
            transparentProxyPort = transparentProxyPort,
            bpf2SocksBridgePort = bpf2SocksBridgePort,
            enableRootFakeIcmp = enableRootFakeIcmp,
            enableRootIpv6Disabler = enableRootIpv6Disabler,
            enableRootEbpfRules = enableRootEbpfRules,
            enableRootEbpfDirectCidrBypass = enableRootEbpfDirectCidrBypass,
            socks5ProxyPort = socks5ProxyPort,
            externalInterfaces = externalInterfaces,
            ignoredInterfaces = ignoredInterfaces,
            privateAddressCidrs = privateAddressCidrs,
            proxyAppListMode = proxyAppListMode,
            proxyAppListSelectedApps = proxyAppListSelectedApps,
        ),
    )
}

private const val LogTag = "RootBootScript"
