// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import utils.toJsonStringArray
import app.AppState
import app.effectiveFakeDnsEnabled
import engine.network.normalizedFakeIpIpv4Pool
import engine.network.isIpAddress
import engine.network.isIpv4Address
import engine.vpn.VpnDefaults
import features.proxy.server.model.normalizedServerHost
import features.proxy.server.model.serverHost
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import utils.toCsvValues
import utils.toTrimmedNonEmptyDistinctList

internal data class XrayDnsPlan(
    val config: JsonObject,
    val fakeDns: JsonElement?,
    val routeProxyDns: Boolean,
    val routeDirectDns: Boolean,
)

internal fun AppState.buildXrayDnsPlan(
    dnsHosts: List<String>,
    startupProxyServerDomains: List<String>,
): XrayDnsPlan {
    val directDomains = directDnsDomains.toTrimmedNonEmptyDistinctList()
    val directServers = directDns.toTrimmedNonEmptyDistinctList()
        .takeIf { directDomains.isNotEmpty() || startupProxyServerDomains.isNotEmpty() }
        .orEmpty()
    val proxyServers = xrayProxyDnsServers(hasDirectDns = directServers.isNotEmpty())
    val servers = xrayDnsServers(
        proxyServers = proxyServers,
        directServers = directServers,
        directDomains = directDomains,
        startupProxyServerDomains = startupProxyServerDomains,
    )
    return XrayDnsPlan(
        config = buildJsonObject {
            put("servers", servers)
            put("queryStrategy", if (enableIpv6) "UseIP" else "UseIPv4")
            put("tag", XrayTags.PROXY_DNS)
            put("disableFallbackIfMatch", true)
            put("enableParallelQuery", enableDnsParallelQuery)
            put("serveStale", enableDnsServeStale)
            put("useSystemHosts", dnsUseSystemHosts)
            putIfNotEmpty("hosts", dnsHosts.toDnsHostsJson())
        },
        fakeDns = if (effectiveFakeDnsEnabled) buildXrayFakeDnsConfig() else null,
        routeProxyDns = proxyServers.isNotEmpty(),
        routeDirectDns = directServers.isNotEmpty(),
    )
}

private fun AppState.buildXrayFakeDnsConfig(): JsonElement {
    val pool = fakeDnsIpv4Pool.normalizedFakeIpIpv4Pool()
    val prefixLength = pool.substringAfter('/').toInt()
    // Xray requires the LRU capacity to be strictly smaller than the subnet.
    val poolSize = minOf(XrayFakeDnsIpv4OnlyPoolSize.toLong(), (1L shl (32 - prefixLength)) - 1)
    return buildJsonObject {
        put("ipPool", pool)
        put("poolSize", poolSize)
    }
}

private fun AppState.xrayProxyDnsServers(hasDirectDns: Boolean): List<String> {
    val sanitizedProxyDns = proxyDns.toTrimmedNonEmptyDistinctList()
    if (sanitizedProxyDns.isNotEmpty() || hasDirectDns) {
        return sanitizedProxyDns
    }
    return listOf(
        tunVpnDns.trim()
            .takeIf(::isIpv4Address)
            ?: VpnDefaults.IPV4_DNS,
    )
}

internal fun Iterable<XrayProxyOutboundServer>.startupProxyServerDnsDomains(): List<String> {
    return map { outbound -> outbound.server.serverHost() }.startupProxyServerHostDnsDomains()
}

internal fun Iterable<String>.startupProxyServerHostDnsDomains(): List<String> {
    return mapNotNull { host -> host.toXrayDnsDomainRule() }.distinct()
}

private fun AppState.xrayDnsServers(
    proxyServers: List<String>,
    directServers: List<String>,
    directDomains: List<String>,
    startupProxyServerDomains: List<String>,
): JsonArray {
    val regions = if (enableDnsValidateRegion && directServers.isNotEmpty() && proxyServers.isNotEmpty()) {
        routeRules.asSequence()
            .filter { it.enabled && it.outboundTag == XrayTags.DIRECT }
            .flatMap { it.ip.asSequence() }
            .map { it.trim().lowercase() }
            .filter(GeoIpRegionPattern::matches)
            .map { it.substringAfter(':') }
            .distinct()
            .toList()
    } else {
        emptyList()
    }
    val domainsByRegion = directDomains.groupBy { domain ->
        val lower = domain.lowercase()
        if (!lower.startsWith("geosite:")) return@groupBy null
        val geosite = lower.removePrefix("geosite:")
        regions.firstOrNull { region ->
            geosite == region || geosite.endsWith("-$region") || geosite.endsWith("@$region")
        }
    }
    return buildJsonArray {
        if (effectiveFakeDnsEnabled) {
            add(JsonPrimitive("fakedns"))
        }
        // Node names use direct DNS only. Region rules stop after their explicit proxy fallback.
        addMatchedDnsServers(directServers, startupProxyServerDomains, XrayTags.DIRECT_DNS, finalQuery = true)
        domainsByRegion.forEach { [region, domains] ->
            if (region != null) {
                addMatchedDnsServers(directServers, domains, XrayTags.DIRECT_DNS, expectedIp = "geoip:$region")
                addMatchedDnsServers(proxyServers, domains, XrayTags.PROXY_DNS, finalQuery = true)
            }
        }
        addMatchedDnsServers(directServers, domainsByRegion[null].orEmpty(), XrayTags.DIRECT_DNS)
        proxyServers.forEach { server -> add(JsonPrimitive(server)) }
    }
}

private fun JsonArrayBuilder.addMatchedDnsServers(
    addresses: List<String>,
    domains: List<String>,
    tag: String,
    expectedIp: String? = null,
    finalQuery: Boolean = false,
) {
    if (domains.isEmpty()) return
    val domainRules = domains.toJsonStringArray()
    addresses.forEachIndexed { index, address ->
        add(buildJsonObject {
            put("address", address)
            put("domains", domainRules)
            put("skipFallback", true)
            put("tag", tag)
            if (expectedIp != null) put("expectIPs", listOf(expectedIp).toJsonStringArray())
            if (finalQuery && index == addresses.lastIndex) put("finalQuery", true)
        })
    }
}

private val GeoIpRegionPattern = Regex("geoip:[a-z]{2}")

private fun String.toXrayDnsDomainRule(): String? {
    val host = normalizedServerHost().removeSuffix(".")
    if (host.isBlank() || host.equals("localhost", ignoreCase = true) || isIpAddress(host)) {
        return null
    }
    return "full:$host"
}

private fun List<String>.toDnsHostsJson(): JsonObject {
    return buildJsonObject {
        forEach { entry ->
            val separatorIndex = entry.indexOf(':')
            if (separatorIndex <= 0 || separatorIndex == entry.lastIndex) {
                return@forEach
            }
            val domain = entry.substring(0, separatorIndex).trim()
            val addresses = entry.substring(separatorIndex + 1)
                .toCsvValues()
                .mapNotNull { address -> address.trim('[', ']').takeIf(String::isNotEmpty) }
            if (domain.isNotEmpty() && addresses.isNotEmpty()) {
                put(
                    domain,
                    if (addresses.size == 1) JsonPrimitive(addresses.first()) else addresses.toJsonStringArray(),
                )
            }
        }
    }
}
