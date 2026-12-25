// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import app.AppState
import app.ProxyServerState
import app.SubscriptionGroupState
import app.effectiveLocalDnsEnabled
import app.proxyServerOutboundTag
import features.proxy.server.model.strategyGroupMembers
import features.routing.model.RouteRule
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.isChainMember
import features.proxy.server.model.isCustomProxyServer
import features.proxy.server.model.serverHost
import features.subscription.SubscriptionGroupProxyUnavailableException
import features.subscription.hasProxyChain
import features.subscription.subscriptionGroupProxyChoices

internal fun AppState.buildXrayOutboundPlan(
    selectedServer: ProxyServerState,
    customConfig: CustomXrayConfig? = selectedServer.customXrayConfig(),
): XrayOutboundPlan = XrayOutboundPlanner(this).build(selectedServer, customConfig)

internal fun AppState.hasChangedSubscriptionProxyChainPlan(previous: AppState, selected: ProxyServerState): Boolean {
    if (selected.server.isCustomProxyServer() || subscriptionGroups.none { it.hasProxyChain }) return false
    val currentPlan = runCatching { buildXrayOutboundPlan(selected) }.getOrNull()
    val previousPlan = runCatching { previous.buildXrayOutboundPlan(selected) }.getOrNull()
    return currentPlan != previousPlan
}

private class XrayOutboundPlanner(
    private val appState: AppState,
) {
    private val proxyOutbounds = mutableListOf<XrayProxyOutboundServer>()
    private val balancers = mutableListOf<XrayBalancerPlan>()
    private val failoverRoutes = mutableListOf<XrayFailoverRoute>()
    private val failoverSelectors = mutableListOf<String>()
    private val observatorySelectors = mutableListOf<String>()
    private val burstObservatorySelectors = mutableListOf<String>()
    private val routeTargets = linkedMapOf<String, XrayRouteTarget>()
    private val addedOutboundTags = mutableSetOf<String>()
    private val dnsHostServers = mutableListOf<String>()
    private val groupProxyChains = appState.subscriptionGroups.filter { it.hasProxyChain }.associateBy { it.id }
    private val groupProxyChoices by lazy { appState.subscriptionGroupProxyChoices().associateBy { it.id } }

    fun build(selectedServer: ProxyServerState, customConfig: CustomXrayConfig?): XrayOutboundPlan {
        addRouteTarget(XrayTags.PROXY, selectedServer, customConfig)
        appState.routeTargetServers().forEach { server ->
            if (customConfig == null || server.id != selectedServer.id) {
                addRouteTarget(server.proxyServerOutboundTag(), server)
            }
        }
        addFixedRouteTargets()
        // Both observer types expose the same Xray feature. Reuse burst when leastLoad needs its samples.
        val hasFailover = failoverSelectors.isNotEmpty()
        val useBurst = burstObservatorySelectors.isNotEmpty()
        val sharedSelectors = observatorySelectors + failoverSelectors
        return XrayOutboundPlan(
            proxyOutbounds = proxyOutbounds,
            balancers = balancers,
            failoverRoutes = failoverRoutes,
            hasFailover = hasFailover,
            observatorySelectors = if (useBurst) emptyList() else sharedSelectors.distinct(),
            burstObservatorySelectors = if (useBurst) {
                (burstObservatorySelectors + sharedSelectors).distinct()
            } else {
                emptyList()
            },
            routeTargets = routeTargets,
            dnsHostServers = dnsHostServers.distinct(),
        )
    }

    private fun addFixedRouteTargets() {
        routeTargets[XrayTags.DIRECT] = XrayRouteTarget(XrayTags.DIRECT, XrayRouteTargetKind.Outbound)
        routeTargets[XrayTags.BLOCK] = XrayRouteTarget(XrayTags.BLOCK, XrayRouteTargetKind.Outbound)
        if (appState.effectiveLocalDnsEnabled) {
            routeTargets[XrayTags.DNS_OUT] = XrayRouteTarget(XrayTags.DNS_OUT, XrayRouteTargetKind.Outbound)
        }
        if (appState.enableFragment) {
            routeTargets[XrayTags.FRAGMENT] = XrayRouteTarget(XrayTags.FRAGMENT, XrayRouteTargetKind.Outbound)
        }
    }

    private fun addRouteTarget(tag: String, server: ProxyServerState, customConfig: CustomXrayConfig? = null) {
        val group = groupProxyChains[server.groupId]
        when (val proxyServer = server.server) {
            is StrategyGroup -> addStrategyGroup(tag, proxyServer)
            is ChainProxy -> addChainProxy(tag, proxyServer, group)
            is Custom -> if (proxyServer.overrideAsteriskInboundAndDns) {
                // A secondary route with invalid JSON cannot contribute DNS hosts.
                val config = customConfig ?: runCatching { CustomXrayConfig(proxyServer) }.getOrNull()
                dnsHostServers += config?.proxyHosts.orEmpty()
            }
            else -> addGroupMember(tag, server, group)
        }
    }

    private fun addGroupMember(tag: String, server: ProxyServerState, group: SubscriptionGroupState?) {
        if (group == null) {
            addNormalOutbound(tag, server)
            return
        }
        // Strategy selectors match tag prefixes. Only the final outbound belongs to that prefix.
        addProxyChain(tag, listOf(server).withGroupProxies(group), hopTagPrefix = "group-chain-$tag-", allowEntryFragment = true)
    }

    private fun List<ProxyServerState>.withGroupProxies(group: SubscriptionGroupState): List<ProxyServerState> {
        fun resolve(id: Int, role: String): ProxyServerState = groupProxyChoices[id]
            ?: throw SubscriptionGroupProxyUnavailableException(
                "$role for subscription group '${group.name.ifBlank { group.id.toString() }}' is unavailable",
            )

        // Fixed hops use their own node definition, so group references cannot recurse.
        val detour = group.detour?.let { resolve(it, "Pre-proxy") }
        val landing = group.landing?.let { resolve(it, "Exit proxy") }
        return withGroupProxyHops(detour, landing)
    }

    private fun addNormalOutbound(
        tag: String,
        server: ProxyServerState,
        dialerProxyTag: String? = null,
        allowFragment: Boolean = true,
    ) {
        if (tag in addedOutboundTags) return
        proxyOutbounds += XrayProxyOutboundServer(
            tag = tag,
            server = server.server,
            dialerProxyTag = dialerProxyTag,
            allowFragment = allowFragment,
        )
        dnsHostServers += server.server.serverHost()
        routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Outbound)
        addedOutboundTags += tag
    }

    private fun addStrategyGroup(tag: String, strategyGroup: StrategyGroup) {
        val members = appState.strategyGroupMembers(strategyGroup)
        if (members.isEmpty()) {
            error("Strategy group '${strategyGroup.remarks}' has no available proxy servers")
        }
        val isFailover = strategyGroup.strategy == StrategyGroupConstants.TYPE_FAILOVER
        if (isFailover && members.size == 1) {
            val member = members.single()
            addGroupMember(tag, member, groupProxyChains[member.groupId])
            return
        }
        val selector = "$tag-policy-"
        val memberTags = members.map { member ->
            // The trailing separator keeps a singleton prefix selector from matching another member ID.
            val memberTag = "$selector${member.id}" + if (isFailover) "-" else ""
            addGroupMember(memberTag, member, groupProxyChains[member.groupId])
            memberTag
        }
        if (isFailover) {
            addFailoverBalancers(tag, memberTags)
            failoverSelectors += selector
        } else {
            balancers += XrayBalancerPlan(
                tag = tag,
                selector = selector,
                strategy = strategyGroup.strategy,
                fallbackTag = memberTags.first(),
            )
            when (strategyGroup.strategy) {
                StrategyGroupConstants.TYPE_LEAST_LOAD -> burstObservatorySelectors += selector
                StrategyGroupConstants.TYPE_LEAST_PING -> observatorySelectors += selector
            }
        }
        routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Balancer)
    }

    private fun addFailoverBalancers(tag: String, memberTags: List<String>) {
        memberTags.forEachIndexed { index, memberTag ->
            val fallbackTag = if (index < memberTags.lastIndex) {
                val nextBalancerTag = "$tag-failover-${index + 1}"
                val loopbackTag = "$nextBalancerTag-loopback"
                failoverRoutes += XrayFailoverRoute(loopbackTag, nextBalancerTag)
                loopbackTag
            } else {
                // When every member has failed, try the primary outbound directly.
                memberTags.first()
            }
            balancers += XrayBalancerPlan(
                tag = if (index == 0) tag else "$tag-failover-$index",
                selector = memberTag,
                // A single candidate stays eligible until the observer records a failure.
                strategy = StrategyGroupConstants.TYPE_RANDOM,
                fallbackTag = fallbackTag,
            )
        }
    }

    private fun addChainProxy(tag: String, chainProxy: ChainProxy, group: SubscriptionGroupState?) {
        val members = appState.chainProxyMembers(chainProxy)
        if (members.size < 2) {
            error("Proxy chain '${chainProxy.remarks}' requires at least two available proxy servers")
        }
        addProxyChain(tag, if (group == null) members else members.withGroupProxies(group))
    }

    private fun addProxyChain(
        tag: String,
        members: List<ProxyServerState>,
        hopTagPrefix: String = "$tag-chain-",
        allowEntryFragment: Boolean = false,
    ) {
        val chainOutbounds = members.asReversed()
        chainOutbounds.forEachIndexed { index, member ->
            val hasNextHop = index < chainOutbounds.lastIndex
            addNormalOutbound(
                tag = if (index == 0) tag else "$hopTagPrefix$index",
                server = member,
                dialerProxyTag = if (hasNextHop) "$hopTagPrefix${index + 1}" else null,
                allowFragment = allowEntryFragment && !hasNextHop,
            )
        }
    }
}

private fun List<ProxyServerState>.withGroupProxyHops(
    detour: ProxyServerState?,
    landing: ProxyServerState?,
): List<ProxyServerState> = buildList {
    detour?.takeUnless { it.id == this@withGroupProxyHops.first().id }?.let(::add)
    addAll(this@withGroupProxyHops)
    landing?.takeUnless { it.id == this@withGroupProxyHops.last().id }?.let(::add)
}

private fun AppState.chainProxyMembers(chainProxy: ChainProxy): List<ProxyServerState> =
    chainProxy.proxyServerIds.mapNotNull { id ->
        proxyServers.firstOrNull { it.id == id && it.server.isChainMember() }
    }

private fun AppState.routeTargetServers(): List<ProxyServerState> {
    val routeOutboundTags = (routeRules
        .filter(RouteRule::enabled)
        .map { rule -> rule.outboundTag } + defaultRouteOutboundTag)
        .map { tag -> tag.trim() }
        .filter { tag -> tag.isNotEmpty() && tag !in XrayTags.FIXED_OUTBOUND_TAGS }
        .toSet()
    return proxyServers.filter { server -> server.proxyServerOutboundTag() in routeOutboundTags }
}
