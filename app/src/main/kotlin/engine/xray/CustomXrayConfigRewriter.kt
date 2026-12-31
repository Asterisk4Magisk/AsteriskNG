// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import utils.toJsonStringArray
import utils.arrayValue
import utils.objectValue
import utils.stringValue
import app.AppState
import app.effectiveLocalDnsEnabled
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun CustomXrayConfig.buildConfig(request: XrayConfigRequest): JsonObject {
    val config = if (inbounds == null) json.overwriteAsteriskInboundDns(request, proxyHosts) else json
    return config.withXrayStatsApiConfig(request.statsApiConfig)
}

private fun JsonObject.overwriteAsteriskInboundDns(
    request: XrayConfigRequest,
    proxyHosts: List<String>,
): JsonObject {
    val startupProxyServerDomains = if (request.appState.enableDirectDnsForProxyServerDomains) {
        proxyHosts.startupProxyServerHostDnsDomains()
    } else {
        emptyList()
    }
    val dnsPlan = request.appState.buildXrayDnsPlan(request.dnsHosts, startupProxyServerDomains)
    val outboundsRewrite = rewriteCustomDnsOutbounds(
        appState = request.appState,
        enableLocalDns = request.appState.effectiveLocalDnsEnabled,
    )
    val routing = rewriteCustomDnsRouting(request, dnsPlan, outboundsRewrite.proxyOutboundTag)

    return updatedWithout(setOf("fakedns", "fakeDns")) {
        put("inbounds", request.inbounds.toJsonObjectArray())
        put("dns", dnsPlan.config)
        putIfNotNull("fakeDns", dnsPlan.fakeDns)
        put("outbounds", outboundsRewrite.outbounds)
        put("routing", routing)
    }
}

private data class CustomOutboundsRewrite(
    val outbounds: JsonArray,
    val proxyOutboundTag: String?,
)

private fun JsonObject.rewriteCustomDnsOutbounds(
    appState: AppState,
    enableLocalDns: Boolean,
): CustomOutboundsRewrite {
    val proxyOutbounds = (arrayValue("outbounds") ?: buildJsonArray {}).withProxyOutboundTag()
    val rewrittenOutbounds = buildJsonArray {
        proxyOutbounds.outbounds.forEach { outbound ->
            when (outbound.stringValue("tag")) {
                XrayTags.DNS_OUT -> Unit
                XrayTags.DIRECT -> Unit
                else -> add(outbound)
            }
        }
        add(
            buildFreedomOutbound(
                tag = XrayTags.DIRECT,
                domainStrategy = appState.xrayDirectOutboundDomainStrategy(),
            ),
        )
        if (enableLocalDns) {
            add(buildDnsOutbound(appState))
        }
    }
    return CustomOutboundsRewrite(
        outbounds = rewrittenOutbounds,
        proxyOutboundTag = proxyOutbounds.proxyOutboundTag,
    )
}

private data class CustomProxyOutbounds(
    val outbounds: List<JsonObject>,
    val proxyOutboundTag: String?,
)

private fun JsonArray.withProxyOutboundTag(): CustomProxyOutbounds {
    val outbounds = filterIsInstance<JsonObject>().toMutableList()
    var firstProxyCandidateIndex: Int? = null
    outbounds.forEachIndexed { index, outbound ->
        val tag = outbound.stringValue("tag")
        if (tag == XrayTags.PROXY) {
            return CustomProxyOutbounds(outbounds, tag)
        }
        if (tag !in XrayTags.FIXED_OUTBOUND_TAGS && firstProxyCandidateIndex == null) {
            firstProxyCandidateIndex = index
        }
    }

    val candidateIndex = firstProxyCandidateIndex ?: return CustomProxyOutbounds(outbounds, null)
    val candidate = outbounds[candidateIndex]
    val candidateTag = candidate.stringValue("tag")
    if (!candidateTag.isNullOrBlank()) {
        return CustomProxyOutbounds(outbounds, candidateTag)
    }
    outbounds[candidateIndex] = candidate.updated {
        put("tag", XrayTags.PROXY)
    }
    return CustomProxyOutbounds(outbounds, XrayTags.PROXY)
}

private fun JsonObject.rewriteCustomDnsRouting(
    request: XrayConfigRequest,
    dnsPlan: XrayDnsPlan,
    proxyDnsOutboundTag: String?,
): JsonObject {
    val routing = objectValue("routing") ?: buildJsonObject {}
    val existingRules = routing.arrayValue("rules") ?: buildJsonArray {}
    return routing.updated {
        put(
            "rules",
            buildJsonArray {
                if (request.appState.effectiveLocalDnsEnabled) {
                    buildXrayDnsHijackRule(request.dnsHijackInboundTags)?.let(::add)
                }
                if (dnsPlan.routeDirectDns) {
                    add(buildCustomDnsUpstreamRoute(XrayTags.DIRECT_DNS, XrayTags.DIRECT))
                }
                if (dnsPlan.routeProxyDns && !proxyDnsOutboundTag.isNullOrBlank()) {
                    add(buildCustomDnsUpstreamRoute(XrayTags.PROXY_DNS, proxyDnsOutboundTag))
                }
                existingRules.forEach(::add)
            },
        )
    }
}

private fun buildCustomDnsUpstreamRoute(
    inboundTag: String,
    outboundTag: String,
): JsonObject {
    return buildJsonObject {
        put("inboundTag", listOf(inboundTag).toJsonStringArray())
        put("outboundTag", outboundTag)
    }
}
