// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import engine.network.isPort
import features.proxy.server.model.Custom
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.parseCustomXrayConfigJsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import utils.arrayValue
import utils.objectValue
import utils.stringValue

@ConsistentCopyVisibility
internal data class XrayStatsApiConfig private constructor(
    val socketPath: String?,
    val port: Int?,
    val apiTag: String,
) {
    companion object {
        fun fromEndpoint(socketPath: String?, port: Int?, apiTag: String?): XrayStatsApiConfig? {
            val path = socketPath?.takeIf(String::isNotBlank)
            val tcpPort = port?.takeIf(Int::isPort)
            if ((path == null) == (tcpPort == null)) return null
            return XrayStatsApiConfig(path, tcpPort, apiTag?.ifBlank { XrayStatsApiTag } ?: XrayStatsApiTag)
        }
    }
}

internal fun ProxyServer<*>.xrayStatsApiTag(): String {
    val custom = this as? Custom ?: return XrayStatsApiTag
    return parseCustomXrayConfigJsonObject(custom.configJson)
        .objectValue("api")
        ?.stringValue("tag")
        ?: XrayStatsApiTag
}

internal fun JsonObject.withXrayStatsApiConfig(config: XrayStatsApiConfig?): JsonObject {
    if (config == null) return this
    val policy = objectValue("policy") ?: buildJsonObject {}
    val api = objectValue("api") ?: buildJsonObject {}
    return updated {
        put("stats", objectValue("stats") ?: buildJsonObject {})
        put("policy", policy.withStatsPolicy())
        put("api", api.withStatsApi(config))
    }
}

internal fun JsonObjectBuilder.putXrayStatsApiConfig(config: XrayStatsApiConfig?) {
    if (config == null) return
    put("stats", buildJsonObject {})
    put(
        "policy",
        buildJsonObject {
            putStatsPolicySystem()
        },
    )
    put(
        "api",
        buildJsonObject {
            put("tag", config.apiTag)
            put("listen", config.listenValue())
            putStatsApiServices(listOf(XrayStatsServiceName))
        },
    )
}

private fun JsonObject.withStatsPolicy(): JsonObject {
    val system = objectValue("system") ?: buildJsonObject {}
    return updated {
        put("system", system.updated { putStatsPolicyFlags() })
    }
}

private fun JsonObject.withStatsApi(config: XrayStatsApiConfig): JsonObject {
    val tag = stringValue("tag") ?: config.apiTag
    val services = arrayValue("services")
        ?.mapNotNull { element -> element.jsonPrimitive.contentOrNull }
        .orEmpty()
        .plus(XrayStatsServiceName)
        .distinct()

    return updated {
        put("tag", tag)
        put("listen", config.listenValue())
        putStatsApiServices(services)
    }
}

private fun XrayStatsApiConfig.listenValue(): String {
    val socket = socketPath ?: return "$XrayStatsApiListenAddress:$port"
    return "$socket,0600"
}

private fun JsonObjectBuilder.putStatsPolicySystem() {
    put("system", buildJsonObject { putStatsPolicyFlags() })
}

private fun JsonObjectBuilder.putStatsPolicyFlags() {
    put("statsInboundUplink", true)
    put("statsInboundDownlink", true)
    put("statsOutboundUplink", true)
    put("statsOutboundDownlink", true)
}

private fun JsonObjectBuilder.putStatsApiServices(services: List<String>) {
    put(
        "services",
        buildJsonArray {
            services.forEach { service -> add(JsonPrimitive(service)) }
        },
    )
}

internal const val XrayStatsApiTag = "api"
internal const val XrayStatsApiListenAddress = "127.0.0.1"
private const val XrayStatsServiceName = "StatsService"
