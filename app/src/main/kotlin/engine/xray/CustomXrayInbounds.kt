// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import app.AppState
import app.ProxyServerState
import engine.network.toPortOrNull
import engine.proxy.FlowMetadataInboundTag
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyOptions
import engine.proxy.toLocalProxyOptions
import features.proxy.server.model.Custom
import features.proxy.server.model.customProxyServerHosts
import features.proxy.server.model.parseCustomXrayConfigJsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

internal val ProxyServerState.usesCustomInbounds: Boolean
    get() = (server as? Custom)?.overrideAsteriskInboundAndDns == false

/** Scoped to one compilation. A null inbound list means the app manages it. */
internal class CustomXrayConfig(server: Custom) {
    val json = parseCustomXrayConfigJsonObject(server.configJson)
    val inbounds = if (server.overrideAsteriskInboundAndDns) null else {
        (json["inbounds"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    }
    val proxyHosts by lazy { (json["outbounds"] as? JsonArray)?.customProxyServerHosts().orEmpty() }
}

internal fun ProxyServerState.customXrayConfig(): CustomXrayConfig? = (server as? Custom)?.let(::CustomXrayConfig)

private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private val JsonObject.port get() = text("port")?.toPortOrNull()

internal fun List<JsonObject>.transparentPort(preferred: Int): Int {
    val ports = mapNotNull { inbound ->
        val settings = inbound["settings"] as? JsonObject ?: return@mapNotNull null
        val stream = inbound["streamSettings"] as? JsonObject
        val socket = stream?.get("sockopt") as? JsonObject
        val networks = (settings.text("allowedNetwork") ?: settings.text("network")).orEmpty().split(',').map(String::trim)
        if (inbound.text("protocol") !in listOf(XrayProtocols.TUNNEL, "dokodemo-door") ||
            (settings["followRedirect"] as? JsonPrimitive)?.booleanOrNull != true ||
            socket?.text("tproxy") != "tproxy" || "tcp" !in networks || "udp" !in networks
        ) return@mapNotNull null
        inbound.port
    }.distinct()
    return preferred.takeIf { it in ports } ?: ports.singleOrNull()
        ?: error("Custom Xray configuration requires a TCP/UDP TPROXY inbound with an unambiguous port")
}

private fun List<JsonObject>.localSocksProxy(): LocalProxyOptions? {
    return firstNotNullOfOrNull { inbound ->
        if (inbound.text("protocol") != XrayProtocols.SOCKS || inbound.text("tag") == FlowMetadataInboundTag ||
            inbound.text("listen") !in listOf(null, "0.0.0.0", LocalProxyLoopbackAddress)
        ) return@firstNotNullOfOrNull null
        val port = inbound.port ?: return@firstNotNullOfOrNull null
        val settings = inbound["settings"] as? JsonObject
        when (settings?.text("auth")) {
            null, "noauth" -> LocalProxyOptions(LocalProxyLoopbackAddress, port, "", "")
            "password" -> {
                val account = (settings["accounts"] as? JsonArray)?.firstOrNull() as? JsonObject
                    ?: return@firstNotNullOfOrNull null
                val user = account.text("user") ?: return@firstNotNullOfOrNull null
                val password = account.text("pass") ?: return@firstNotNullOfOrNull null
                LocalProxyOptions(LocalProxyLoopbackAddress, port, user, password)
            }
            else -> null
        }
    }
}

internal fun AppState.configuredLocalProxy(custom: CustomXrayConfig?): LocalProxyOptions? {
    val inbounds = custom?.inbounds ?: return toLocalProxyOptions()
    return inbounds.localSocksProxy()
}
