// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import utils.toJsonStringArray
import utils.objectValue
import utils.stringValue
import app.AppState
import app.effectiveFakeDnsEnabled
import app.effectiveLocalDnsEnabled
import features.proxy.server.model.Hysteria2
import features.proxy.server.model.ProxyServerConstants
import features.proxy.server.model.Wireguard
import features.proxy.server.model.usesXdrive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import utils.toIntCoercedInOrDefault

internal fun buildXrayOutbounds(
    appState: AppState,
    proxyOutbounds: List<XrayProxyOutboundServer>,
    primaryOutboundTag: String? = appState.defaultRouteOutboundTag,
    failoverRoutes: List<XrayFailoverRoute> = emptyList(),
): JsonArray {
    val outbounds = buildJsonArray {
        if (primaryOutboundTag?.trim() == XrayTags.DEFAULT_ROUTE_LOOPBACK) {
            add(buildLoopbackOutbound(XrayTags.DEFAULT_ROUTE_LOOPBACK, XrayTags.DEFAULT_ROUTE_LOOPBACK_INBOUND))
        }
        proxyOutbounds.forEach { outboundServer ->
            add(buildProxyOutbound(appState, outboundServer))
        }
        failoverRoutes.forEach { route ->
            add(buildLoopbackOutbound(route.loopbackTag, route.inboundTag))
        }
        add(buildFreedomOutbound(XrayTags.DIRECT, appState.xrayDirectOutboundDomainStrategy()))
        add(buildBlockOutbound())
        if (appState.effectiveLocalDnsEnabled) {
            add(buildDnsOutbound(appState))
        }
        if (appState.enableFragment) {
            add(buildFragmentOutbound(appState))
        }
    }
    val primaryIndex = outbounds.indexOfFirst { outbound ->
        (outbound as? JsonObject)?.stringValue("tag") == primaryOutboundTag?.trim()
    }
    if (primaryIndex <= 0) return outbounds
    return buildJsonArray {
        add(outbounds[primaryIndex])
        outbounds.forEachIndexed { index, outbound ->
            if (index != primaryIndex) {
                add(outbound)
            }
        }
    }
}

internal fun buildXrayBalancers(plans: List<XrayBalancerPlan>): List<JsonObject> {
    return plans.map { plan ->
        buildJsonObject {
            put("tag", plan.tag)
            put("selector", listOf(plan.selector).toJsonStringArray())
            put(
                "strategy",
                buildJsonObject {
                    put("type", plan.strategy)
                },
            )
            put("fallbackTag", plan.fallbackTag)
        }
    }
}

internal fun buildXrayObservatory(
    appState: AppState,
    selectors: List<String>,
    hasFailover: Boolean,
    requiredByBalancer: Boolean,
): JsonObject? {
    if (selectors.isEmpty()) {
        // Xray requires an Observatory for balancer fallbacks even when there are no probe targets.
        return if (requiredByBalancer) buildJsonObject {} else null
    }
    return buildJsonObject {
        put("subjectSelector", selectors.distinct().toJsonStringArray())
        put("probeURL", appState.connectionTestUrl)
        put("probeInterval", if (hasFailover) XrayFailoverProbeInterval else appState.observatorySettings.leastPingInterval)
        put("enableConcurrency", true)
    }
}

internal fun buildXrayBurstObservatory(appState: AppState, selectors: List<String>): JsonObject? {
    if (selectors.isEmpty()) return null
    val settings = appState.observatorySettings.normalized()
    return buildJsonObject {
        put("subjectSelector", selectors.distinct().toJsonStringArray())
        put(
            "pingConfig",
            buildJsonObject {
                put("destination", appState.connectionTestUrl)
                put("interval", settings.leastLoadInterval)
                put("httpMethod", settings.leastLoadMethod)
                put("sampling", settings.leastLoadSampling)
                put("timeout", settings.leastLoadTimeout)
            },
        )
    }
}

internal fun AppState.xrayDirectOutboundDomainStrategy(): String {
    return when {
        enableIpv6 && enableIpv6Prefer -> "UseIPv6v4"
        enableIpv6 -> "UseIP"
        else -> "UseIPv4"
    }
}

private fun buildProxyOutbound(appState: AppState, outboundServer: XrayProxyOutboundServer): JsonObject {
    val tag = outboundServer.tag
    val server = outboundServer.server
    var outbound = server.toXrayOutbound(tag).toJsonObject()
        .applyProxyOutboundSettings(appState, (server as? Wireguard)?.remoteDnsAddresses(appState.enableIpv6))
        .updated {
            put("tag", tag)
        }
    val dialerProxyTag = if (appState.enableFragment && outboundServer.allowFragment) {
        XrayTags.FRAGMENT
    } else {
        outboundServer.dialerProxyTag
    }
    if (dialerProxyTag != null) {
        outbound = if (server is Hysteria2 && server.mport.isNotBlank()) {
            outbound.withHysteriaHopDialerProxyTag(dialerProxyTag)
        } else {
            outbound.withDialerProxyTag(dialerProxyTag)
        }
    }
    // Xray supplies XDRIVE's mandatory multiplexing when no options are set.
    if (!appState.enableMux) return outbound
    return when (outbound.stringValue("protocol")) {
        ProxyServerConstants.PROTOCOL_VLESS, ProxyServerConstants.PROTOCOL_VMESS ->
            outbound.withMultiplex(appState, server.usesXdrive)
        else -> outbound
    }
}

private fun JsonObject.applyProxyOutboundSettings(appState: AppState, remoteDns: List<String>?): JsonObject {
    if (stringValue("protocol") == ProxyServerConstants.PROTOCOL_WIREGUARD) {
        val settings = objectValue("settings") ?: buildJsonObject {}
        return updated {
            put(
                "settings",
                settings.updated {
                    put("domainStrategy", appState.wireguardDomainStrategy())
                    if (remoteDns != null) {
                        putJsonArray("remoteDNS") {
                            remoteDns.forEach { add(it) }
                        }
                    }
                },
            )
        }
    }

    return withSockopt {
        put("domainStrategy", appState.xrayDirectOutboundDomainStrategy())
    }
}

private fun buildBlockOutbound(): JsonObject = buildJsonObject {
    put("tag", XrayTags.BLOCK)
    put("protocol", XrayProtocols.FREEDOM)
    putJsonObject("settings") {
        putJsonArray("firewall") {
            add(buildJsonObject {
                put("action", "block")
                // Match the legacy outbound's immediate, silent drop.
                put("delay", 0)
                put("logLevel", "none")
            })
        }
    }
}

internal fun buildDnsOutbound(appState: AppState): JsonObject = buildJsonObject {
    put("tag", XrayTags.DNS_OUT)
    put("protocol", XrayProtocols.DNS)
    if (appState.effectiveFakeDnsEnabled) {
        // Empty client AAAA replies without restricting the core's own IPv6 lookups.
        putJsonObject("settings") {
            putJsonArray("rules") {
                add(buildJsonObject {
                    put("action", "return")
                    put("qType", 28)
                    put("rCode", 0)
                })
            }
        }
    }
}

internal fun buildFreedomOutbound(tag: String, domainStrategy: String): JsonObject {
    return buildJsonObject {
        put("tag", tag)
        put("protocol", XrayProtocols.FREEDOM)
    }.withSockopt {
        put("domainStrategy", domainStrategy)
    }
}

private fun buildLoopbackOutbound(tag: String, inboundTag: String): JsonObject {
    return buildJsonObject {
        put("tag", tag)
        put("protocol", XrayProtocols.LOOPBACK)
        put(
            "settings",
            buildJsonObject {
                put("inboundTag", inboundTag)
            },
        )
    }
}

private fun buildFragmentOutbound(appState: AppState): JsonObject {
    return buildJsonObject {
        put("tag", XrayTags.FRAGMENT)
        put("protocol", XrayProtocols.FREEDOM)
        put(
            "settings",
            buildJsonObject {
                put(
                    "fragment",
                    buildJsonObject {
                        put("packets", appState.fragmentPackets.ifBlank { DefaultFragmentPackets })
                        put("length", appState.fragmentLength.ifBlank { DefaultFragmentLength })
                        put("interval", appState.fragmentInterval.ifBlank { DefaultFragmentInterval })
                    },
                )
            },
        )
    }.withSockopt {
        put("domainStrategy", appState.xrayDirectOutboundDomainStrategy())
    }
}

private fun JsonObject.withMultiplex(appState: AppState, xdrive: Boolean): JsonObject {
    val tcp = appState.muxConcurrency.toIntCoercedInOrDefault(MuxConcurrencyRange, DefaultMuxConcurrency.toInt())
    val udp = appState.muxXudpConcurrency.toIntCoercedInOrDefault(MuxConcurrencyRange, DefaultMuxXudpConcurrency.toInt())
    val udp443Mode = appState.muxXudpProxyUdp443.toMuxUdp443Mode()
    // Xray drops both zero limits along with the UDP/443 policy. Keep an explicit pool for XDRIVE's allow mode.
    val bothZero = tcp == 0 && udp == 0
    if (bothZero && (!xdrive || udp443Mode != "allow")) return this
    return updatedNestedObject("settings", "multiplex") {
        put("maxInnerConns", if (bothZero) DefaultMuxConcurrency.toInt() else tcp)
        put("xudpMaxInnerConns", udp)
        put("xudpProxyUDP443", if (xdrive && udp443Mode == "skip") "reject" else udp443Mode)
    }
}

private fun JsonObject.withDialerProxyTag(tag: String): JsonObject {
    val outbound = withSockopt {
        put("dialerProxy", tag)
    }
    val stream = outbound.objectValue("streamSettings") ?: return outbound
    val xhttp = stream.objectValue("xhttpSettings") ?: return outbound
    // Xray builds the separate XHTTP download stream from extra when it is present.
    val extra = xhttp.objectValue("extra")
    val options = extra ?: xhttp
    val downloadKey = options.keys.lastOrNull { it.equals("downloadSettings", ignoreCase = true) }
        ?: return outbound
    val download = options.objectValue(downloadKey) ?: return outbound
    val sockoptKey = download.keys.lastOrNull { it.equals("sockopt", ignoreCase = true) } ?: "sockopt"
    val sockopt = download.objectValue(sockoptKey) ?: buildJsonObject {}
    val updatedDownload = download.updated {
        put(sockoptKey, buildJsonObject {
            sockopt.forEach { [name, value] ->
                if (!name.equals("dialerProxy", ignoreCase = true)) put(name, value)
            }
            put("dialerProxy", tag)
        })
    }
    val updatedOptions = options.updated { put(downloadKey, updatedDownload) }
    val updatedXhttp = if (extra == null) updatedOptions else xhttp.updated { put("extra", updatedOptions) }
    return outbound.updated {
        put("streamSettings", stream.updated { put("xhttpSettings", updatedXhttp) })
    }
}

private fun JsonObject.withHysteriaHopDialerProxyTag(tag: String): JsonObject {
    val masks = objectValue("streamSettings")?.objectValue("finalmask")?.get("udp") as? JsonArray
        ?: error("Hysteria port hopping mask is missing")
    // udphop requires a real outer socket, then uses its own sockopt for every hop.
    // Putting dialerProxy on the parent instead produces an unsupported FakePacketConn.
    val updatedMasks = masks.map { mask ->
        val udpMask = mask as JsonObject
        if (udpMask.stringValue("type") == "udphop") {
            udpMask.updatedNestedObject("settings", "sockopt") {
                put("dialerProxy", tag)
            }
        } else {
            udpMask
        }
    }
    return updatedNestedObject("streamSettings", "finalmask") {
        put("udp", JsonArray(updatedMasks))
    }
}

private fun JsonObject.withSockopt(block: JsonObjectBuilder.() -> Unit): JsonObject {
    return updatedNestedObject("streamSettings", "sockopt", block)
}

private fun AppState.wireguardDomainStrategy(): String {
    return when {
        enableIpv6 && enableIpv6Prefer -> "ForceIPv6v4"
        enableIpv6 -> "ForceIP"
        else -> "ForceIPv4"
    }
}

private fun Int.toMuxUdp443Mode(): String {
    return MuxUdp443Values.getOrElse(this) { MuxUdp443Values.first() }
}

private const val XrayFailoverProbeInterval = "10s"
