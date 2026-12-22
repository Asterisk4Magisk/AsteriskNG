// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerListState
import app.ProxyServerState
import app.SubscriptionGroupState
import features.proxy.server.display.displayName
import features.proxy.server.display.displayNameById

internal const val AllProxyGroupId = 0

internal data class ProxyServerListGroups(
    val showGroupTabs: Boolean,
    val selectedGroup: SubscriptionGroupState,
    val selectedTabId: Int,
    val isAllGroupsSelected: Boolean,
    val groupNames: Map<Int, String>,
    val visibleGroupIds: Set<Int>,
    val groupTabs: List<ProxyServerListGroupTabUi>,
    val selectedTabIndex: Int,
    val currentGroupServers: List<ProxyServerState>,
    val currentFilteredServers: List<ProxyServerState>,
)

internal fun proxyServerListGroups(
    state: ProxyServerListState,
    selectedGroupId: Int,
    searchValue: String,
    allGroupName: String,
    defaultGroupName: String,
): ProxyServerListGroups {
    val servers = state.proxyServers
    val visibleGroups = state.subscriptionGroups.filter { it.enabled || it.builtIn }
        .ifEmpty { state.subscriptionGroups.take(1) }
    val showGroupTabs = visibleGroups.size > 1
    val showAllProxyGroup = state.enableAllProxyGroup && showGroupTabs
    val selectedGroup = visibleGroups.firstOrNull { it.id == selectedGroupId } ?: visibleGroups.first()
    val selectedTabId = if (showAllProxyGroup && selectedGroupId == AllProxyGroupId) {
        AllProxyGroupId
    } else {
        selectedGroup.id
    }
    val isAllGroupsSelected = selectedTabId == AllProxyGroupId
    val groupNames = state.subscriptionGroups.displayNameById(defaultGroupName)
    val visibleGroupIds = visibleGroups.map { it.id }.toSet()
    val serverCounts = servers.groupingBy { it.groupId }.eachCount()
    val groupTabs = proxyServerListGroupTabs(
        visibleGroups = visibleGroups,
        showAllProxyGroup = showAllProxyGroup,
        allGroupName = allGroupName,
        defaultGroupName = defaultGroupName,
        serverCounts = serverCounts,
        visibleGroupIds = visibleGroupIds,
    )
    val selectedTabIndex = groupTabs.indexOfFirst { group -> group.id == selectedTabId }
        .coerceAtLeast(0)
    val currentGroupServers = servers.forProxyGroup(selectedTabId, visibleGroupIds)
    return ProxyServerListGroups(
        showGroupTabs = showGroupTabs,
        selectedGroup = selectedGroup,
        selectedTabId = selectedTabId,
        isAllGroupsSelected = isAllGroupsSelected,
        groupNames = groupNames,
        visibleGroupIds = visibleGroupIds,
        groupTabs = groupTabs,
        selectedTabIndex = selectedTabIndex,
        currentGroupServers = currentGroupServers,
        currentFilteredServers = currentGroupServers.matchingRemarks(searchValue),
    )
}

private fun proxyServerListGroupTabs(
    visibleGroups: List<SubscriptionGroupState>,
    showAllProxyGroup: Boolean,
    allGroupName: String,
    defaultGroupName: String,
    serverCounts: Map<Int, Int>,
    visibleGroupIds: Set<Int>,
): List<ProxyServerListGroupTabUi> {
    val groupTabs = visibleGroups.map { group ->
        ProxyServerListGroupTabUi(
            id = group.id,
            name = group.displayName(defaultGroupName),
            serverCount = serverCounts[group.id] ?: 0,
        )
    }
    return if (showAllProxyGroup) {
        listOf(
            ProxyServerListGroupTabUi(
                id = AllProxyGroupId,
                name = allGroupName,
                serverCount = visibleGroupIds.sumOf { serverCounts[it] ?: 0 },
            ),
        ) + groupTabs
    } else {
        groupTabs
    }
}

internal fun List<ProxyServerState>.forProxyGroup(
    groupId: Int,
    visibleGroupIds: Set<Int>,
): List<ProxyServerState> = if (groupId == AllProxyGroupId) {
    filter { it.groupId in visibleGroupIds }
} else {
    filter { it.groupId == groupId }
}

internal fun List<ProxyServerState>.matchingRemarks(query: String): List<ProxyServerState> {
    val keyword = query.trim()
    return if (keyword.isEmpty()) this else filter { it.server.getInfo().remarks.contains(keyword, ignoreCase = true) }
}
