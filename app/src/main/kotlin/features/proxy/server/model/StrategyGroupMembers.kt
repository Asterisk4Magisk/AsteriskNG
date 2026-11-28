// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import app.AppState
import app.ProxyServerState
import features.subscription.availableSubscriptionGroupIds

/** The proxy servers a strategy group balances between, in list order. */
internal fun AppState.strategyGroupMembers(strategyGroup: StrategyGroup): List<ProxyServerState> {
    val regex = strategyGroup.filter.takeIf(String::isNotBlank)?.let { filter ->
        runCatching { Regex(filter) }.getOrNull()
    }
    val availableGroups = availableSubscriptionGroupIds()
    return proxyServers
        .asSequence()
        .filter { server -> server.groupId in availableGroups && server.server.isChainMember() }
        .filter { server ->
            strategyGroup.subscriptionGroupId == null || server.groupId == strategyGroup.subscriptionGroupId
        }
        .filter { server ->
            val filter = strategyGroup.filter
            filter.isBlank() ||
                regex?.containsMatchIn(server.server.getInfo().remarks) == true ||
                (regex == null && server.server.getInfo().remarks.contains(filter))
        }
        .toList()
}
