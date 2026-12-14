// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import engine.network.toPortOrNull
import features.proxy.server.model.VLESS
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import utils.putIfNotBlank
import utils.toJsonStringArray

internal fun MihomoYamlMap.toMihomoVlessProxyServer(): VLESS {
    return VLESS(
        remarks = requiredString("name"),
        server = requiredString("server"),
        port = requiredString("port"),
        id = requiredString("uuid", "id"),
        encryption = string("encryption").orEmpty(),
        flow = string("flow").orEmpty(),
        parms = toMihomoV2RayParameters(defaultSecurity = "none"),
    )
}

internal fun MihomoYamlMap.xhttpHost(fallback: MihomoYamlMap? = null): String? {
    return string("host")
        ?: map("headers")?.headerString("Host")
        ?: fallback?.string("host")
        ?: fallback?.map("headers")?.headerString("Host")
}

internal fun MihomoYamlMap.toXrayXhttpExtraString(parentNode: MihomoYamlMap): String? =
    toXrayXhttpExtra(parentNode).takeIf { it.isNotEmpty() }?.toString()

private fun MihomoYamlMap.toXrayXhttpExtra(
    parentNode: MihomoYamlMap,
    fallback: MihomoYamlMap? = null,
    includeDownloadSettings: Boolean = true,
): JsonObject {
    return buildJsonObject {
        val headers = map("headers") ?: fallback?.map("headers")
        headers?.transportHeaders()?.let { put("headers", it) }
        XrayXhttpFields.forEach { putXrayXhttpMappedField(it, this@toXrayXhttpExtra, fallback) }
        val reuse = map("reuse-settings") ?: map("xmux") ?: fallback?.map("reuse-settings") ?: fallback?.map("xmux")
        val xmux = buildJsonObject {
            XrayXhttpXmuxFields.forEach { putXrayXhttpMappedField(it, reuse.orEmpty(), null) }
        }
        if (xmux.isNotEmpty()) {
            put("xmux", xmux)
        }
        if (includeDownloadSettings) {
            val downloadSettings = map("download-settings")
            if (downloadSettings != null) {
                if (string("mode") == "stream-one") unsupported("stream-one cannot use download-settings")
                put("downloadSettings", parentNode.toXrayDownloadSettings(this@toXrayXhttpExtra, downloadSettings))
            }
        }
    }
}

private fun MihomoYamlMap.toXrayDownloadSettings(
    uploadXhttpOpts: MihomoYamlMap,
    downloadSettings: MihomoYamlMap,
): JsonObject {
    downloadSettings.ensureNoUnsupportedSecurityLayers()
    val network = downloadSettings.string("network")?.lowercase()
    if (network != null && network !in setOf("xhttp", "splithttp")) {
        unsupported("XHTTP download-settings network must be xhttp")
    }
    val downloadXhttpOpts = downloadSettings.map("xhttp-opts") ?: downloadSettings
    return buildJsonObject {
        putIfNotBlank("address", downloadSettings.string("server", "address") ?: string("server", "address"))
        putXrayPort("port", downloadSettings.string("port") ?: string("port"))
        put("method", "xhttp")

        val security = (this@toXrayDownloadSettings + downloadSettings).v2raySecurity(defaultSecurity = "none")
        if (security != "none") {
            put("security", security)
        }
        when (security) {
            "tls" -> putJsonObject("tlsSettings") {
                putXrayTlsSettings(primary = downloadSettings, fallback = this@toXrayDownloadSettings)
            }

            "reality" -> putJsonObject("realitySettings") {
                putXrayRealitySettings(primary = downloadSettings, fallback = this@toXrayDownloadSettings)
            }
        }

        putJsonObject("xhttpSettings") {
            putIfNotBlank("path", downloadXhttpOpts.string("path") ?: uploadXhttpOpts.string("path"))
            putIfNotBlank("host", downloadXhttpOpts.xhttpHost(uploadXhttpOpts))
            putIfNotBlank("mode", downloadXhttpOpts.string("mode") ?: uploadXhttpOpts.string("mode"))
            val extra = downloadXhttpOpts.toXrayXhttpExtra(
                parentNode = this@toXrayDownloadSettings,
                fallback = uploadXhttpOpts,
                includeDownloadSettings = false,
            )
            if (extra.isNotEmpty()) {
                put("extra", extra)
            }
        }
    }
}

private fun JsonObjectBuilder.putXrayXhttpMappedField(
    field: XrayXhttpField,
    primary: MihomoYamlMap,
    fallback: MihomoYamlMap?,
) {
    val value = field.sourceNames.firstNotNullOfOrNull { primary[it] }
        ?: field.sourceNames.firstNotNullOfOrNull { fallback?.get(it) }
        ?: return
    val fieldName = "XHTTP ${field.sourceNames.first()}"
    val element = when (field.valueType) {
        XrayXhttpValueType.Scalar -> value.scalarJsonElement(fieldName)
        XrayXhttpValueType.Boolean -> value.booleanJsonElement(fieldName)
        XrayXhttpValueType.Integer -> value.integerJsonElement(fieldName)
    }
    if (element != null) put(field.targetName, element)
}

private fun JsonObjectBuilder.putXrayTlsSettings(
    primary: MihomoYamlMap,
    fallback: MihomoYamlMap,
) {
    putIfNotBlank("serverName", primary.string("servername", "sni") ?: fallback.string("servername", "sni"))
    putIfNotBlank("fingerprint", primary.xrayFingerprint(fallback))
    val alpn = (primary["alpn"] ?: fallback["alpn"]).scalarStringList()
    if (alpn.isNotEmpty()) {
        put("alpn", alpn.toJsonStringArray())
    }
    val ech = primary.map("ech-opts") ?: fallback.map("ech-opts")
    if (ech?.boolean("enable") == true) putIfNotBlank("echConfigList", ech.string("config"))
    putIfNotBlank("verifyPeerCertByName", primary.string("name-cert-verify") ?: fallback.string("name-cert-verify"))
    putIfNotBlank("pinnedPeerCertSha256", primary.string("fingerprint") ?: fallback.string("fingerprint"))
}

private fun JsonObjectBuilder.putXrayRealitySettings(
    primary: MihomoYamlMap,
    fallback: MihomoYamlMap,
) {
    val realityOpts = primary.map("reality-opts") ?: fallback.map("reality-opts") ?: emptyMap()
    putIfNotBlank("serverName", primary.string("servername", "sni") ?: fallback.string("servername", "sni"))
    putIfNotBlank("fingerprint", primary.xrayFingerprint(fallback, reality = true))
    put("password", realityOpts.requiredString("public-key", "publicKey"))
    putIfNotBlank("shortId", realityOpts.string("short-id", "shortId"))
    putIfNotBlank("mldsa65Verify", realityOpts.string("mldsa65-verify", "mldsa65Verify"))
    putIfNotBlank("spiderX", realityOpts.string("spider-x", "spiderX"))
}

private fun JsonObjectBuilder.putXrayPort(name: String, value: String?) {
    val port = value?.toPortOrNull() ?: unsupported("XHTTP download-settings port is required")
    put(name, port)
}

private fun Any.scalarJsonElement(fieldName: String): JsonElement? {
    return when (this) {
        is String -> trim().takeIf(String::isNotBlank)?.let(::JsonPrimitive)
        is Number -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        else -> unsupported("$fieldName must be a scalar value")
    }
}

private fun Any.booleanJsonElement(fieldName: String): JsonElement? {
    if (this is String && isBlank()) return null
    return JsonPrimitive(scalarBoolean() ?: unsupported("$fieldName must be boolean"))
}

private fun Any.integerJsonElement(fieldName: String): JsonElement? {
    if (this is String && isBlank()) return null
    val number = if (this is Number) toLong() else (this as? String)?.trim()?.toLongOrNull()
    return JsonPrimitive(number ?: unsupported("$fieldName must be integer"))
}

private enum class XrayXhttpValueType {
    Scalar,
    Boolean,
    Integer,
}

private data class XrayXhttpField(
    val targetName: String,
    val sourceNames: List<String>,
    val valueType: XrayXhttpValueType,
)

private fun scalarXhttpField(targetName: String, vararg sourceNames: String): XrayXhttpField {
    return XrayXhttpField(targetName, listOf(*sourceNames), XrayXhttpValueType.Scalar)
}

private fun booleanXhttpField(targetName: String, vararg sourceNames: String): XrayXhttpField {
    return XrayXhttpField(targetName, listOf(*sourceNames), XrayXhttpValueType.Boolean)
}

private fun integerXhttpField(targetName: String, vararg sourceNames: String): XrayXhttpField {
    return XrayXhttpField(targetName, listOf(*sourceNames), XrayXhttpValueType.Integer)
}

private val XrayXhttpFields = listOf(
    scalarXhttpField("xPaddingBytes", "x-padding-bytes"),
    booleanXhttpField("xPaddingObfsMode", "x-padding-obfs-mode"),
    scalarXhttpField("xPaddingKey", "x-padding-key"),
    scalarXhttpField("xPaddingHeader", "x-padding-header"),
    scalarXhttpField("xPaddingPlacement", "x-padding-placement"),
    scalarXhttpField("xPaddingMethod", "x-padding-method"),
    scalarXhttpField("uplinkHTTPMethod", "uplink-http-method"),
    scalarXhttpField("sessionIDPlacement", "session-placement"),
    scalarXhttpField("sessionIDKey", "session-key"),
    scalarXhttpField("sessionIDTable", "session-table"),
    scalarXhttpField("sessionIDLength", "session-length"),
    scalarXhttpField("seqPlacement", "seq-placement"),
    scalarXhttpField("seqKey", "seq-key"),
    scalarXhttpField("uplinkDataPlacement", "uplink-data-placement"),
    scalarXhttpField("uplinkDataKey", "uplink-data-key"),
    scalarXhttpField("uplinkChunkSize", "uplink-chunk-size"),
    booleanXhttpField("noGRPCHeader", "no-grpc-header"),
    booleanXhttpField("noSSEHeader", "no-sse-header"),
    scalarXhttpField("scMaxEachPostBytes", "sc-max-each-post-bytes"),
    scalarXhttpField("scMinPostsIntervalMs", "sc-min-posts-interval-ms", "sc-min-post-interval-ms"),
    integerXhttpField("scMaxBufferedPosts", "sc-max-buffered-posts"),
    scalarXhttpField("scStreamUpServerSecs", "sc-stream-up-server-secs"),
    integerXhttpField("serverMaxHeaderBytes", "server-max-header-bytes"),
)

private val XrayXhttpXmuxFields = listOf(
    scalarXhttpField("maxConcurrency", "max-concurrency"),
    scalarXhttpField("maxConnections", "max-connections"),
    scalarXhttpField("cMaxReuseTimes", "c-max-reuse-times"),
    scalarXhttpField("hMaxRequestTimes", "h-max-request-times"),
    scalarXhttpField("hMaxReusableSecs", "h-max-reusable-secs"),
    integerXhttpField("hKeepAlivePeriod", "h-keep-alive-period"),
)
