// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import app.AppState
import app.ProxyServerState
import app.SubscriptionGroupState
import features.proxy.server.model.isChainMember

internal class SubscriptionGroupProxyUnavailableException(message: String) : IllegalArgumentException(message)

internal val SubscriptionGroupState.hasProxyChain: Boolean
    get() = detour != null || landing != null

internal fun AppState.availableSubscriptionGroupIds(): Set<Int> =
    subscriptionGroups
        .filter { group -> group.enabled || group.builtIn }
        .mapTo(mutableSetOf(), SubscriptionGroupState::id)

internal fun AppState.subscriptionGroupProxyChoices(): List<ProxyServerState> {
    val availableGroups = availableSubscriptionGroupIds()
    return proxyServers.filter { server ->
        server.groupId in availableGroups && server.server.isChainMember()
    }
}
