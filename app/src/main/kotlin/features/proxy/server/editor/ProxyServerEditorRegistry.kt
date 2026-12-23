// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import app.R
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.HTTP
import features.proxy.server.model.Hysteria2
import features.proxy.server.model.Masque
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.Shadowsocks
import features.proxy.server.model.Socks
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.Trojan
import features.proxy.server.model.V2RayParameters
import features.proxy.server.model.VLESS
import features.proxy.server.model.VMess
import features.proxy.server.model.Wireguard
import androidx.compose.ui.res.stringResource

internal data class ProxyServerEditorOptions(
    val groupOptions: List<ProxyServerEditorGroupOption>,
    val memberOptions: List<ProxyServerEditorMemberOption>,
    val transportDrafts: MutableMap<String, V2RayParameters>,
    val xdriveSelected: MutableState<Boolean>,
)

internal fun ProxyServer<*>.editableCopy(): ProxyServer<*> {
    return when (this) {
        is StrategyGroup -> copy()
        is ChainProxy -> copy()
        is Custom -> copy()
        is HTTP -> copy(parms = parms.copy())
        is Socks -> copy(parms = parms.copy())
        is Shadowsocks -> copy(parms = parms.copy())
        is VMess -> copy(parms = parms.copy())
        is Trojan -> copy(parms = parms.copy())
        is VLESS -> copy(parms = parms.copy())
        is Wireguard -> copy(additionalPeers = additionalPeers.map { it.copy() })
        is Hysteria2 -> copy()
        is Masque -> copy()
        else -> unsupportedProxyServerEditor()
    }
}

@Composable
internal fun ProxyServer<*>.editorTitle(): String {
    return when (this) {
        is StrategyGroup -> stringResource(R.string.proxy_editor_strategy_group_title)
        is ChainProxy -> stringResource(R.string.proxy_editor_chain_proxy_title)
        is Custom -> stringResource(R.string.proxy_editor_custom_title)
        else -> getInfo().protocol
    }
}

internal fun LazyListScope.proxyServerEditorContent(
    proxyServer: ProxyServer<*>,
    options: ProxyServerEditorOptions,
) {
    when (proxyServer) {
        is StrategyGroup -> strategyGroupProxyServer(proxyServer, options.groupOptions)
        is ChainProxy -> chainProxyServer(proxyServer, options.memberOptions)
        is HTTP -> httpProxyServer(proxyServer)
        is Socks -> socksProxyServer(proxyServer)
        is Shadowsocks -> {
            shadowsocksProxyServer(proxyServer)
            v2rayServerTransport(proxyServer.parms, options.transportDrafts)
        }
        is VMess -> {
            vmessProxyServer(proxyServer)
            v2rayServerTransport(proxyServer.parms, options.transportDrafts)
        }
        is Trojan -> {
            trojanProxyServer(proxyServer)
            v2rayServerTransport(proxyServer.parms, options.transportDrafts)
        }
        is VLESS -> {
            vlessProxyServer(proxyServer, showFlow = !options.xdriveSelected.value)
            v2rayServerTransport(proxyServer.parms, options.transportDrafts, options.xdriveSelected)
        }
        is Wireguard -> wireguardProxyServer(proxyServer)
        is Hysteria2 -> hysteria2ProxyServer(proxyServer)
        is Masque -> masqueProxyServer(proxyServer)
        else -> proxyServer.unsupportedProxyServerEditor()
    }
}

private fun ProxyServer<*>.unsupportedProxyServerEditor(): Nothing {
    error("Unsupported proxy server editor: ${this::class.simpleName}")
}
