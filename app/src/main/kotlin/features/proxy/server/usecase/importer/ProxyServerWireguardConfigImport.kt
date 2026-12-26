// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.Wireguard
import features.proxy.server.usecase.EmptyProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.model.parseHostPort

internal suspend fun parseWireguardConfig(text: String, context: ProxyServerImportContext): ProxyServerImportResult {
    val lines = text.removePrefix("\uFEFF").lineSequence()
        .map { it.substringBefore('#').trim() }.filter(String::isNotEmpty)
    if (!lines.firstOrNull().equals("[Interface]", true)) return EmptyProxyServerImportResult
    // A recognized but invalid config must not fall through to URL extraction.
    val server = runCatching {
        val local = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()
        var section = local
        for (line in lines.drop(1)) {
            if (line.equals("[Peer]", true)) {
                require(section === local)
                section = peer
                continue
            }
            val key = line.substringBefore('=').trim().lowercase()
            val value = line.substringAfter('=', "").trim()
            require(value.isNotBlank())
            require(if (section === local) key in setOf("address", "privatekey", "mtu", "dns") else
                key in setOf("endpoint", "publickey", "presharedkey", "allowedips", "persistentkeepalive", "reserved"))
            require(key !in section || key in setOf("address", "allowedips", "dns"))
            section[key] = section[key]?.let { "$it,$value" } ?: value
        }
        val [host, port] = requireNotNull(parseHostPort(peer.getValue("endpoint")))
        Wireguard(
            remarks = host, server = host, port = port,
            secretKey = local.getValue("privatekey"), publicKey = peer.getValue("publickey"),
            preSharedKey = peer["presharedkey"].orEmpty(), reserved = peer["reserved"] ?: "0,0,0",
            address = local.getValue("address"), mtu = local["mtu"] ?: "1420",
            remoteDNS = local["dns"].orEmpty(), allowedIPs = peer.getValue("allowedips"),
            keepAlive = peer["persistentkeepalive"].orEmpty(),
        ).also { require(it.validateFull().isEmpty()) }
    }.getOrNull()
    return ProxyServerImportResult(1, listOfNotNull(server).applyMihomoProviderServerOptions(context.mihomoProviderOptions))
}
