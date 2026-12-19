// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.V2RayParameters
import features.proxy.server.model.V2RayTransportRaw
import features.proxy.server.model.appendWebSocketEarlyData
import features.proxy.server.model.toCanonicalV2RayTransportType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import utils.toJsonStringArray

internal fun MihomoYamlMap.toMihomoUserPasswordParameters(protocol: String): V2RayParameters {
    val params = toMihomoV2RayParameters(defaultSecurity = "none")
    if (params.type != V2RayTransportRaw || params.headerType != "none" || params.security !in setOf("none", "tls")) {
        unsupported("Unsupported $protocol transport")
    }
    return params
}

internal fun MihomoYamlMap.toMihomoV2RayParameters(defaultSecurity: String): V2RayParameters {
    val security = v2raySecurity(defaultSecurity)
    val network = string("network").toCanonicalV2RayTransportType()
    val http = if (network == "http") map("http-opts").orEmpty() else null
    val wsOpts = map("ws-opts")
    val wsHeaders = map("ws-headers").orEmpty() + wsOpts?.map("headers").orEmpty()
    val grpcOpts = map("grpc-opts")
    val xhttpOpts = map("xhttp-opts")
    val kcpOpts = map("kcp-opts")
    val transport = when (network) {
        "http" -> V2RayTransportRaw
        "websocket" -> if (wsOpts?.boolean("v2ray-http-upgrade") == true) "httpupgrade" else network
        "raw", "grpc", "httpupgrade", "mkcp", "xhttp" -> network
        else -> unsupported("transport $network is not supported")
    }
    val realityOpts = map("reality-opts")?.takeIf { security == "reality" }
    return V2RayParameters(
        type = transport,
        security = security,
        path = when (transport) {
            "raw" -> http?.csvString("path")
            "websocket", "httpupgrade" -> wsOpts?.pathWithEarlyData()
            "xhttp" -> xhttpOpts?.string("path")
            else -> null
        },
        host = when (transport) {
            "raw" -> http?.map("headers")?.headerString("Host")
            "websocket", "httpupgrade" -> wsHeaders.headerString("Host") ?: wsOpts?.string("host")
            "xhttp" -> xhttpOpts?.xhttpHost()
            "mkcp" -> (kcpOpts ?: this).map("header")?.string("host", "domain")
                ?: kcpString(kcpOpts, "host", "domain")
            else -> null
        },
        httpMethod = http?.string("method"),
        headers = when (transport) {
            "raw" -> http?.map("headers")?.transportHeaders(listValues = true)?.toString()
            "websocket", "httpupgrade" -> wsHeaders.transportHeaders()?.toString()
            else -> null
        },
        mtu = kcpString(kcpOpts, "mtu"),
        tti = kcpString(kcpOpts, "tti"),
        seed = kcpString(kcpOpts, "seed"),
        serviceName = grpcOpts?.string("grpc-service-name", "service-name", "serviceName"),
        mode = when (transport) {
            "grpc" -> grpcOpts?.string("mode") ?: "gun"
            "xhttp" -> xhttpOpts?.string("mode")
            else -> null
        },
        authority = grpcOpts?.string("authority"),
        headerType = when (transport) {
            "raw" -> if (http != null) "http" else "none"
            "mkcp" -> (kcpOpts ?: this).kcpHeaderType()
            else -> "none"
        },
        fp = if (security == "none") null else xrayFingerprint(reality = security == "reality"),
        sni = string("servername", "sni").takeUnless { security == "none" },
        alpn = csvString("alpn"),
        ech = map("ech-opts")?.takeIf { it.boolean("enable") == true }?.string("config"),
        pcs = string("fingerprint"),
        vcn = string("name-cert-verify").takeIf { security == "tls" },
        pbk = realityOpts?.requiredString("public-key", "publicKey"),
        sid = realityOpts?.string("short-id", "shortId"),
        pqv = realityOpts?.string("mldsa65-verify", "mldsa65Verify"),
        spx = realityOpts?.string("spider-x", "spiderX"),
        extra = when (transport) {
            "xhttp" -> xhttpOpts?.toXrayXhttpExtraString(this)
            else -> null
        },
    )
}

private fun MihomoYamlMap.pathWithEarlyData(): String? {
    val earlyData = this["max-early-data"] ?: return string("path")
    return string("path").appendWebSocketEarlyData(
        ed = earlyData.scalarString() ?: unsupported("WebSocket max-early-data must be integer"),
        eh = string("early-data-header-name"),
    )
}

private fun MihomoYamlMap.kcpHeaderType(): String? {
    return map("header")?.string("type")
        ?: string("headerType", "header-type")
}

private fun MihomoYamlMap.kcpString(kcpOpts: MihomoYamlMap?, vararg names: String): String? {
    return kcpOpts?.string(*names) ?: string(*names)
}

internal fun MihomoYamlMap.transportHeaders(listValues: Boolean = false): JsonObject? {
    val json = buildJsonObject {
        this@transportHeaders.forEach { [name, value] ->
            if (!name.equals("Host", ignoreCase = true)) {
                if (listValues) {
                    val values = if (value is List<*>) value else listOf(value)
                    put(name, values.map { it.scalarString() ?: unsupported("Invalid HTTP header") }.toJsonStringArray())
                } else {
                    value.headerValueString("transport header $name")?.let { put(name, it) }
                }
            }
        }
    }
    return json.takeIf { it.isNotEmpty() }
}
