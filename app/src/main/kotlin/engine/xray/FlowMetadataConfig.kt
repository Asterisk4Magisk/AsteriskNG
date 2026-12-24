// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import app.AppState
import engine.proxy.FlowMetadataInboundTag
import engine.proxy.LocalProxyOptions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal fun JsonObject.withFlowMetadata(
    options: LocalProxyOptions,
    state: AppState,
): JsonObject {
    val inbound = buildJsonObject {
        put("protocol", "socks")
        put("tag", FlowMetadataInboundTag)
        put("listen", options.listenAddress)
        put("port", options.port)
        put("sniffing", state.xraySniffing())
        putJsonObject("settings") {
            put("auth", "password")
            put("udp", true)
            putJsonArray("accounts") {
                add(
                    buildJsonObject {
                        put("user", options.username)
                        put("pass", options.password)
                    }
                )
            }
        }
    }
    val existing = this["inbounds"]?.jsonArray.orEmpty().filterNot {
        it.jsonObject["tag"]?.jsonPrimitive?.content == FlowMetadataInboundTag
    }
    return JsonObject(this + ("inbounds" to JsonArray(existing + inbound)))
}
