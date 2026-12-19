// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.NetworkLimits
import engine.network.toPortOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import utils.isHttpHeaderName
import utils.isHttpHeaderValue
import utils.putIfNotBlank
import utils.toCsvValues

data class OutboundObject(
    val tag: String,
    val protocol: String,
    val settings: JsonObject = buildJsonObject {},
    val streamSettings: JsonObject? = null,
    val mux: JsonObject? = null,
) {
    fun toJsonObject(): JsonObject {
        return buildJsonObject {
            put("tag", tag)
            put("protocol", protocol)
            put("settings", settings)
            streamSettings?.let { put("streamSettings", it) }
            mux?.let { put("mux", it) }
        }
    }
}

internal fun String.toXrayPort(): Int {
    return toPortOrNull()
        ?: throw IllegalArgumentException("Port must be ${NetworkLimits.PORT_MIN}-${NetworkLimits.PORT_MAX}")
}

internal fun JsonObjectBuilder.putJsonArrayIfNotBlank(name: String, value: String?) {
    val values = value.toCsvValues()
    if (values.isNotEmpty()) {
        putJsonArray(name) {
            values.forEach { add(it) }
        }
    }
}

internal fun V2RayParameters.toXrayStreamSettings(): JsonObject {
    val network = type.toXrayNetwork()
    return buildJsonObject {
        put("method", network)
        when (security) {
            "tls" -> {
                put("security", "tls")
                putJsonObject("tlsSettings") {
                    putIfNotBlank("serverName", sni)
                    putIfNotBlank("fingerprint", fp)
                    putJsonArrayIfNotBlank("alpn", alpn)
                    putIfNotBlank("echConfigList", ech)
                    putIfNotBlank("pinnedPeerCertSha256", pcs)
                    putIfNotBlank("verifyPeerCertByName", vcn)
                }
            }

            "reality" -> {
                put("security", "reality")
                putJsonObject("realitySettings") {
                    putIfNotBlank("serverName", sni)
                    putIfNotBlank("fingerprint", fp)
                    putIfNotBlank("password", pbk)
                    putIfNotBlank("shortId", sid)
                    putIfNotBlank("mldsa65Verify", pqv)
                    putIfNotBlank("spiderX", spx)
                }
            }
        }

        when (network) {
            "raw" -> putRawSettings(this@toXrayStreamSettings)
            "websocket" -> putWsSettings(this@toXrayStreamSettings)
            "grpc" -> putGrpcSettings(this@toXrayStreamSettings)
            "httpupgrade" -> putHttpUpgradeSettings(this@toXrayStreamSettings)
            "xhttp" -> putXhttpSettings(this@toXrayStreamSettings)
            "xdrive" -> putXdriveSettings(this@toXrayStreamSettings)
            "mkcp" -> putKcpSettings(this@toXrayStreamSettings)
        }

        val finalMask = finalMaskText().toXrayJsonObjectOrNull("FinalMask")
        if (finalMask != null) {
            put("finalmask", finalMask)
        }
    }
}

private fun String.toXrayNetwork(): String {
    return when (toCanonicalV2RayTransportType()) {
        V2RayTransportRaw -> "raw"
        V2RayTransportMkcp -> "mkcp"
        V2RayTransportWebSocket -> "websocket"
        V2RayTransportGrpc -> "grpc"
        V2RayTransportHttpUpgrade -> "httpupgrade"
        V2RayTransportXhttp -> "xhttp"
        V2RayTransportXdrive -> "xdrive"
        "http", "h2", "h3" -> throw UnsupportedOperationException("Unsupported Xray transport type: $this")
        else -> throw UnsupportedOperationException("Unknown Xray transport type: $this")
    }
}

private fun JsonObjectBuilder.putXdriveSettings(params: V2RayParameters) {
    val extra = params.xdriveExtra.toXrayJsonObjectOrNull("XDRIVE Extra")
    putJsonObject("xdriveSettings") {
        put("service", DefaultXdriveService)
        extra?.forEach { [key, value] -> put(key, value) }
        val service = params.xdriveService
        putIfNotBlank("service", if (service == "Google Drive") DefaultXdriveService else service)
        putIfNotBlank("remoteFolder", params.xdriveRemoteFolder)
        putJsonArrayIfNotBlank("secrets", params.xdriveSecrets)
    }
}

internal fun V2RayParameters.rawHttpHeaders(): JsonObject = buildJsonObject {
    require(httpMethod.isNullOrBlank() || httpMethod.orEmpty().isHttpHeaderName())
    headers.toXrayJsonObjectOrNull("HTTP headers")?.forEach { [name, value] ->
        val values = if (value is JsonArray) value else JsonArray(listOf(value))
        require(name.isHttpHeaderName() && values.isNotEmpty() && values.all {
            it is JsonPrimitive && it.isString && it.content.isHttpHeaderValue()
        })
        put(name, values)
    }
    require(host.orEmpty().isHttpHeaderValue())
    putJsonArrayIfNotBlank("Host", host)
}

private fun JsonObjectBuilder.putRawSettings(params: V2RayParameters) {
    val headerType = params.headerType.orEmpty()
    if (headerType.isNotBlank() && headerType != "none") {
        putJsonObject("rawSettings") {
            putJsonObject("header") {
                put("type", headerType)
                if (headerType == "http") {
                    putJsonObject("request") {
                        putIfNotBlank("method", params.httpMethod)
                        putJsonArrayIfNotBlank("path", params.path)
                        val headers = params.rawHttpHeaders()
                        if (headers.isNotEmpty()) put("headers", headers)
                    }
                }
            }
        }
    }
}

private fun JsonObjectBuilder.putWsSettings(params: V2RayParameters) {
    putJsonObject("wsSettings") {
        val transportHeaders = params.httpTransportHeaders("WebSocket headers")
        putIfNotBlank("path", params.path)
        putIfNotBlank("host", transportHeaders.host)
        transportHeaders.headers?.let { put("headers", it) }
    }
}

private fun JsonObjectBuilder.putGrpcSettings(params: V2RayParameters) {
    putJsonObject("grpcSettings") {
        putIfNotBlank("serviceName", params.serviceName)
        putIfNotBlank("authority", params.authority)
        if (params.mode == "multi") {
            put("multiMode", true)
        }
    }
}

private fun JsonObjectBuilder.putHttpUpgradeSettings(params: V2RayParameters) {
    putJsonObject("httpupgradeSettings") {
        val transportHeaders = params.httpTransportHeaders("HTTPUpgrade headers")
        putIfNotBlank("path", params.path)
        putIfNotBlank("host", transportHeaders.host)
        transportHeaders.headers?.let { put("headers", it) }
    }
}

private fun JsonObjectBuilder.putXhttpSettings(params: V2RayParameters) {
    putJsonObject("xhttpSettings") {
        putIfNotBlank("path", params.path)
        putIfNotBlank("host", params.host)
        putIfNotBlank("mode", params.mode)
        val extra = params.extra.toXrayJsonObjectOrNull("XHTTP Extra")
        if (extra != null) {
            put("extra", extra)
        }
    }
}

private fun JsonObjectBuilder.putKcpSettings(params: V2RayParameters) {
    putJsonObject("kcpSettings") {
        params.mtu?.toIntOrNull()?.let { put("mtu", it) }
        params.tti?.toIntOrNull()?.let { put("tti", it) }
    }
}

// Explicit FinalMask wins. Only synthesize an old mKCP mask for actual legacy parameters.
internal fun V2RayParameters.finalMaskText(): String? {
    if (!fm.isNullOrBlank() || type.toCanonicalV2RayTransportType() != V2RayTransportMkcp) return fm
    val header = headerType.orEmpty().trim().lowercase().toCanonicalKcpHeader()
    val hasHeader = header.isNotEmpty() && header != "none"
    if (!hasHeader && seed.isNullOrBlank()) return null
    return buildJsonObject {
        putJsonArray("udp") {
            // Apply the security layer first and the packet header on the outside.
            add(buildKcpLegacyMask(header = null, value = seed))
            if (hasHeader) add(buildKcpLegacyMask(header, host.takeIf { header == "dns" }))
        }
    }.toString()
}

private fun buildKcpLegacyMask(header: String?, value: String?): JsonObject {
    return buildJsonObject {
        put("type", KcpLegacyMaskType)
        if (!header.isNullOrBlank() || !value.isNullOrBlank()) {
            putJsonObject("settings") {
                putIfNotBlank("header", header)
                putIfNotBlank("value", value)
            }
        }
    }
}

private const val KcpLegacyMaskType = "mkcp-legacy"

internal fun String?.toXrayJsonObjectOrNull(fieldName: String): JsonObject? {
    val value = this?.trim().orEmpty()
    if (value.isBlank()) return null
    val element: JsonElement = runCatching {
        Json.parseToJsonElement(value)
    }.getOrElse {
        throw IllegalArgumentException("$fieldName must be a JSON object")
    }
    return element as? JsonObject
        ?: throw IllegalArgumentException("$fieldName must be a JSON object")
}

// Xray uses map[string]string for WS and HTTPUpgrade. sing-box also permits lists.
internal fun String?.toXrayHttpHeaders(fieldName: String): JsonObject? {
    val headers = toXrayJsonObjectOrNull(fieldName) ?: return null
    return JsonObject(headers.mapValues { [name, value] ->
        val item = if (value is JsonArray) value.singleOrNull() else value
        require(name.isHttpHeaderName() && item is JsonPrimitive && item.isString && item.content.isHttpHeaderValue()) {
            "$fieldName must contain one string per header"
        }
        item
    })
}

private data class XrayHttpTransportHeaders(
    val host: String?,
    val headers: JsonObject?,
)

private fun V2RayParameters.httpTransportHeaders(fieldName: String): XrayHttpTransportHeaders {
    val explicitHost = host?.trim()?.takeIf(String::isNotEmpty)
    val parsedHeaders = headers.toXrayHttpHeaders(fieldName)
        ?: return XrayHttpTransportHeaders(host = explicitHost, headers = null)
    var hostHeader: String? = null
    val filteredHeaders = buildJsonObject {
        parsedHeaders.forEach { [name, value] ->
            if (name.equals("Host", ignoreCase = true)) {
                if (hostHeader.isNullOrBlank()) {
                    hostHeader = value.headerStringOrNull()
                }
            } else {
                put(name, value)
            }
        }
    }
    return XrayHttpTransportHeaders(
        host = explicitHost ?: hostHeader,
        headers = filteredHeaders.takeIf { it.isNotEmpty() },
    )
}

private fun JsonElement.headerStringOrNull(): String? {
    return (this as? JsonPrimitive)
        ?.contentOrNull
        ?.trim()
        ?.takeIf(String::isNotEmpty)
}
