// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.Wireguard
import features.proxy.server.model.WireguardPeer
import utils.toCsvValues

internal fun MihomoYamlMap.toMihomoWireguardProxyServer(): Wireguard {
    if (!map("amnezia-wg-option").isNullOrEmpty()) unsupported("AmneziaWG is not supported")
    val endpoints = list("peers").orEmpty().map {
        it.asStringMap() ?: unsupported("WireGuard peer must be a mapping")
    }.ifEmpty { listOf(this) }
    // Xray exposes reserved bytes on the interface, not on each peer.
    val reserved = endpoints.map { endpoint ->
        if ("reserved" in endpoint) endpoint.wireguardReservedString() else wireguardReservedString()
    }.distinct().singleOrNull() ?: unsupported("WireGuard peers require the same reserved bytes")
    val peers = endpoints.map { endpoint ->
        WireguardPeer(
            server = endpoint.requiredString("server"),
            port = endpoint.requiredString("port"),
            publicKey = endpoint.requiredString("public-key", "publicKey"),
            preSharedKey = endpoint.string("pre-shared-key", "presharedkey", "preSharedKey").orEmpty(),
            allowedIPs = endpoint.csvString("allowed-ips").orEmpty(),
            keepAlive = endpoint.string("persistent-keepalive", "keepalive")
                ?: string("persistent-keepalive", "keepalive").orEmpty(),
        )
    }
    val first = peers.first()
    return Wireguard(
        remarks = requiredString("name"),
        server = first.server,
        port = first.port,
        secretKey = requiredString("private-key", "privateKey"),
        publicKey = first.publicKey,
        preSharedKey = first.preSharedKey,
        reserved = reserved,
        address = localCidrAddresses(),
        allowedIPs = first.allowedIPs,
        keepAlive = first.keepAlive,
        additionalPeers = peers.drop(1),
        remoteDNS = if (boolean("remote-dns-resolve") == false) "" else csvString("dns").orEmpty(),
        mtu = string("mtu") ?: "1420",
    )
}

private fun MihomoYamlMap.wireguardReservedString(): String {
    val value = this["reserved"] ?: return "0,0,0"
    val parts = when (value) {
        is Iterable<*> -> value.map { item -> item.scalarString() ?: unsupported("Invalid WireGuard reserved byte") }
        else -> value.scalarString().toCsvValues()
    }.filter(String::isNotBlank)
    if (parts.isEmpty()) {
        return "0,0,0"
    }
    if (parts.size != 3 || parts.any { part -> part.toIntOrNull() !in 0..255 }) {
        unsupported("WireGuard reserved must be three numeric bytes")
    }
    return parts.joinToString(",")
}
