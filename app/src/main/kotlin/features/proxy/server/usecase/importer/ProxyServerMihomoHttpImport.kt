// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.HTTP
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun MihomoYamlMap.toMihomoHttpProxyServer(): HTTP {
    val headers = buildJsonObject {
        map("headers")?.forEach { [name, value] ->
            val header = if (value is List<*>) value.singleOrNull() else value
            put(name, header.scalarString() ?: unsupported("HTTP headers must be scalar"))
        }
    }
    return HTTP(
        parms = toMihomoUserPasswordParameters("HTTP"),
        headers = headers.takeIf { it.isNotEmpty() }?.toString().orEmpty(),
        remarks = requiredString("name"),
        server = requiredString("server"),
        port = requiredString("port"),
        user = string("username", "user"),
        password = string("password", "pass"),
    )
}
