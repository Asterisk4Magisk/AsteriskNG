// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import android.content.Context
import app.AppState
import app.ProxyServerState
import app.modes.RunModeTproxy
import app.modes.RunModeVpnService
import engine.proxy.buildLocalSocksInbound
import engine.proxy.toLocalProxyOptions
import engine.root.mode.buildTproxyTunnelInbound
import engine.root.mode.tproxyPortValue
import engine.vpn.VpnAppendHttpProxyOptions
import engine.vpn.buildVpnXrayInbounds
import engine.vpn.toTunOptions
import engine.vpn.xrayDnsHosts
import engine.xray.XrayConfigFactory
import engine.xray.XrayConfigRequest
import engine.xray.XrayTags
import engine.xray.buildXrayOutboundPlan
import engine.xray.customXrayConfig
import engine.xray.prepareXrayCoreLogPaths
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.getCopyTextOrNull
import features.proxy.server.model.getUrlOrNull
import features.subscription.DefaultSubscriptionGroupId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import utils.formatJsonText

internal sealed interface ProxyServerCopyTextResult {
    data class Success(val text: String) : ProxyServerCopyTextResult
    data object Unsupported : ProxyServerCopyTextResult
    data object InvalidConfig : ProxyServerCopyTextResult
}

internal enum class ProxyServerCopyTextType {
    Url,
    FullJson,
}

internal suspend fun ProxyServerState.proxyServerCopyText(
    context: Context,
    appState: AppState,
): ProxyServerCopyTextResult {
    return when (server) {
        is ChainProxy,
        is StrategyGroup -> withContext(Dispatchers.IO) {
            runCatching {
                context.generatedProxyServerXrayConfig(appState, this@proxyServerCopyText).formatJsonText()
            }.fold(
                onSuccess = { text -> ProxyServerCopyTextResult.Success(text) },
                onFailure = { ProxyServerCopyTextResult.InvalidConfig },
            )
        }

        else -> runCatching { server.getCopyTextOrNull() }.fold(
            onSuccess = { text ->
                if (text == null) ProxyServerCopyTextResult.Unsupported else ProxyServerCopyTextResult.Success(text)
            },
            onFailure = { ProxyServerCopyTextResult.InvalidConfig },
        )
    }
}

internal suspend fun ProxyServerState.proxyServerCopyText(
    context: Context,
    appState: AppState,
    type: ProxyServerCopyTextType,
): ProxyServerCopyTextResult {
    return when (type) {
        ProxyServerCopyTextType.Url -> runCatching { server.getUrlOrNull() }.fold(
            onSuccess = { text ->
                if (text == null) ProxyServerCopyTextResult.Unsupported else ProxyServerCopyTextResult.Success(text)
            },
            onFailure = { ProxyServerCopyTextResult.InvalidConfig },
        )

        ProxyServerCopyTextType.FullJson -> withContext(Dispatchers.IO) {
            runCatching {
                context.generatedProxyServerXrayConfig(appState, this@proxyServerCopyText).formatJsonText()
            }.fold(
                onSuccess = { text -> ProxyServerCopyTextResult.Success(text) },
                onFailure = { ProxyServerCopyTextResult.InvalidConfig },
            )
        }
    }
}

internal suspend fun ProxyServer<*>.proxyServerCopyText(
    context: Context,
    appState: AppState,
    serverId: Int?,
    groupId: Int?,
): ProxyServerCopyTextResult {
    val copyServer = ProxyServerState(
        id = serverId ?: TemporaryCopyServerId,
        server = this,
        groupId = groupId ?: DefaultSubscriptionGroupId,
    )
    return copyServer.proxyServerCopyText(context, appState)
}

private fun Context.generatedProxyServerXrayConfig(
    appState: AppState,
    selectedServer: ProxyServerState,
): String {
    val copyState = appState.withCopyTargetServer(selectedServer)
    // Portable exports never instantiate the runtime bridge or reserve device ports.
    val proxy = copyState.toLocalProxyOptions()
    val custom = selectedServer.customXrayConfig()
    val plan = copyState.buildXrayOutboundPlan(selectedServer, custom)
    val inbounds = if (custom?.inbounds != null) {
        emptyList()
    } else if (copyState.runMode == RunModeVpnService) {
        buildVpnXrayInbounds(copyState, copyState.toTunOptions(), proxy, VpnAppendHttpProxyOptions.Disabled)
    } else {
        buildList {
            if (copyState.runMode == RunModeTproxy) add(buildTproxyTunnelInbound(copyState, copyState.tproxyPortValue()))
            add(buildLocalSocksInbound(copyState, XrayTags.LOCAL_SOCKS_INBOUND, proxy))
        }
    }
    val dnsInbound = when {
        copyState.runMode == RunModeTproxy -> XrayTags.TPROXY_INBOUND
        copyState.runMode == RunModeVpnService && !copyState.enableVpnHevTun -> XrayTags.VPN_TUN_INBOUND
        else -> XrayTags.LOCAL_SOCKS_INBOUND
    }
    return XrayConfigFactory.buildXrayConfig(
        flowMetadata = null,
        request = XrayConfigRequest(
            appState = copyState,
            selectedServer = selectedServer,
            customConfig = custom,
            inbounds = inbounds,
            dnsHosts = copyState.xrayDnsHosts(plan.dnsHostServers),
            dnsHijackInboundTags = listOf(dnsInbound),
        ),
        coreLogPaths = prepareXrayCoreLogPaths(),
        outboundPlan = plan,
    )
}

private fun AppState.withCopyTargetServer(target: ProxyServerState): AppState {
    val index = proxyServers.indexOfFirst { server -> server.id == target.id }
    if (index < 0) return this
    return copy(
        proxyServers = proxyServers.toMutableList().also { servers ->
            servers[index] = target
        },
    )
}

private const val TemporaryCopyServerId = -1
