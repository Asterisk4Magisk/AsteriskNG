// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.HTTP

internal fun MihomoYamlMap.toMihomoHttpProxyServer(): HTTP {
    val parameters = toMihomoV2RayParameters(defaultSecurity = "none")
    if (parameters.type != "raw" || parameters.security !in setOf("none", "tls")) {
        unsupported("Unsupported HTTP transport")
    }
    if (boolean("tls") == false) parameters.security = "none"
    if (map("headers")?.isNotEmpty() == true) {
        unsupported("HTTP proxy custom headers are not supported")
    }
    return HTTP(
        parms = parameters,
        remarks = requiredString("name"),
        server = requiredString("server"),
        port = requiredString("port"),
        user = string("username", "user"),
        password = string("password", "pass"),
    )
}
