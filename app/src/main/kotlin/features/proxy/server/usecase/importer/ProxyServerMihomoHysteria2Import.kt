// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.Hysteria2

internal fun MihomoYamlMap.toMihomoHysteria2ProxyServer(): Hysteria2 {
    val realmOpts = map("realm-opts")
    if (realmOpts?.boolean("enable") == true) {
        unsupported("Hysteria2 realm-opts are not supported")
    }
    val multiPorts = string("ports").orEmpty()
    // Unlike legacy links, Mihomo selects the obfuscation mode only through obfs.
    val obfs = string("obfs").orEmpty().lowercase()
    val gecko = takeIf { obfs == "gecko" }
    if (boolean("skip-cert-verify") == true) {
        unsupported("skip-cert-verify is not supported")
    }
    val port = string("port") ?: multiPorts.firstPortInRange()
    return Hysteria2(
        remarks = requiredString("name"),
        server = requiredString("server"),
        port = port,
        auth = requiredString("password", "auth", "auth-str"),
        obfs = obfs,
        obfsPassword = string("obfs-password", "obfsPassword").takeIf { obfs.isNotEmpty() }.orEmpty(),
        minPacketSize = gecko?.string("obfs-min-packet-size", "min-packet-size", "minPacketSize").orEmpty(),
        maxPacketSize = gecko?.string("obfs-max-packet-size", "max-packet-size", "maxPacketSize").orEmpty(),
        sni = string("sni", "servername").orEmpty(),
        alpn = csvString("alpn").orEmpty(),
        fp = xrayFingerprint().orEmpty(),
        ech = map("ech-opts")?.takeIf { it.boolean("enable") == true }?.string("config").orEmpty(),
        vcn = string("name-cert-verify").orEmpty(),
        pinSHA256 = string("pinSHA256", "pin-sha256", "fingerprint").orEmpty(),
        mport = multiPorts,
        mportHopInt = string("hop-interval").takeIf { multiPorts.isNotEmpty() }.orEmpty(),
        up = string("up").orEmpty(),
        down = string("down").orEmpty(),
    )
}

private fun String.firstPortInRange(): String {
    return split(',').firstOrNull()
        ?.substringBefore('-')
        ?.trim()
        ?.takeIf(String::isNotBlank)
        ?: unsupported("Hysteria2 port or ports is required")
}
