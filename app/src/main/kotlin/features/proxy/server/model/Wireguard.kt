// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.isIpv4Address
import engine.network.isIpv6Address
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import utils.proxyUrlHost
import utils.proxyUrlRemarks
import utils.putIfNotBlank
import utils.setProxyUrlHost
import utils.toCsvValues
import utils.toHostPortAddress

@Serializable
data class WireguardPeer(
    var server: String,
    var port: String,
    var publicKey: String,
    var preSharedKey: String,
    var allowedIPs: String,
    var keepAlive: String,
) {
    fun toXrayPeer() = buildJsonObject {
        put("endpoint", "${server.toHostPortAddress()}:$port")
        put("publicKey", publicKey)
        putIfNotBlank("preSharedKey", preSharedKey)
        putJsonArrayIfNotBlank("allowedIPs", allowedIPs)
        keepAlive.toIntOrNull()?.let { put("keepAlive", it) }
    }
}

@Serializable
data class Wireguard(
    var remarks: String = "",
    var server: String = "",
    var port: String = "443",
    var secretKey: String = "",
    var publicKey: String = "",
    var preSharedKey: String = "",
    var reserved: String = "0,0,0",
    var address: String = "172.16.0.2/32",
    var mtu: String = "1420",
    var finalMask: String = "",
    var remoteDNS: String = "",
    var allowedIPs: String = "",
    var keepAlive: String = "",
    // The first peer stays in the original fields for persisted nodes and single-peer URLs.
    var additionalPeers: List<WireguardPeer> = emptyList(),
) : UrlProxyServer<Wireguard> {
    private fun peers() = listOf(
        WireguardPeer(server, port, publicKey, preSharedKey, allowedIPs, keepAlive),
    ) + additionalPeers

    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "Wireguard")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = ProxyServerConstants.PROTOCOL_WIREGUARD,
            settings = buildJsonObject {
                put("secretKey", secretKey)
                putJsonArray("remoteDNS") {
                    remoteDnsAddresses().forEach { add(it) }
                }
                putJsonArrayIfNotBlank("address", address)
                putJsonArray("peers") {
                    peers().forEach { add(it.toXrayPeer()) }
                }
                mtu.toIntOrNull()?.let { put("mtu", it) }
                val reservedBytes = reserved.toCsvValues()
                    .mapNotNull(String::toIntOrNull)
                if (reservedBytes.isNotEmpty()) {
                    putJsonArray("reserved") {
                        reservedBytes.forEach { add(it) }
                    }
                }
            },
            streamSettings = finalMask.toXrayJsonObjectOrNull("FinalMask")?.let { parsedFinalMask ->
                buildJsonObject {
                    put("finalmask", parsedFinalMask)
                }
            },
        )
    }

    override fun parse(url: Url): Wireguard {
        this.remarks = url.proxyUrlRemarks()
        this.server = url.proxyUrlHost()
        this.port = url.port.toString()
        fun values(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
            url.parameters.getAll(key)?.joinToString(",")
        }
        fun key(vararg names: String): String? = values(*names)?.replace(' ', '+')
        require(listOf("workers", "listenport", "listen-port", "jc", "jmin", "jmax", "s1", "s2", "h1", "h2", "h3", "h4")
            .none { !url.parameters[it].isNullOrBlank() }) { "Unsupported WireGuard options" }
        this.secretKey = key("privatekey", "private-key", "pk") ?: url.user.orEmpty()
        this.publicKey = key("publickey", "public-key", "peerpublickey", "peerpub", "pub").orEmpty()
        this.preSharedKey = key("presharedkey", "pre-shared-key", "psk").orEmpty()
        this.reserved = url.parameters["reserved"] ?: "0,0,0"
        this.address = values("address", "ip") ?: "172.16.0.2/32"
        this.allowedIPs = values("allowedips", "allowed-ips", "allowed_ips", "localaddress").orEmpty()
        this.keepAlive = values("keepalive", "persistentkeepalive", "persistent-keepalive").orEmpty()
        this.mtu = url.parameters["mtu"] ?: "1420"
        this.remoteDNS = url.parameters.getAll("dns")?.joinToString(",").orEmpty()
        this.finalMask = (url.parameters["fm"] ?: url.parameters["finalmask"] ?: url.parameters["finalMask"])
            ?.takeIf { it.isNotBlank() }.orEmpty()
        return this
    }

    override fun getUrl(): String {
        return URLBuilder().apply {
            protocol = URLProtocol.createOrDefault(ProxyServerConstants.PROTOCOL_WIREGUARD)
            setProxyUrlHost(this@Wireguard.server)
            this@Wireguard.port.toIntOrNull()?.let { port = it }
            user = this@Wireguard.secretKey

            if (this@Wireguard.publicKey.isNotBlank()) {
                parameters.append("publickey", this@Wireguard.publicKey)
            }
            if (this@Wireguard.preSharedKey.isNotBlank()) {
                parameters.append("presharedkey", this@Wireguard.preSharedKey)
            }
            if (this@Wireguard.reserved.isNotBlank()) {
                parameters.append("reserved", this@Wireguard.reserved.toCsvValues().joinToString(","))
            }
            if (this@Wireguard.address.isNotBlank()) {
                parameters.append("address", this@Wireguard.address.toCsvValues().joinToString(","))
            }
            if (this@Wireguard.allowedIPs.isNotBlank()) {
                parameters.append("allowedips", this@Wireguard.allowedIPs.toCsvValues().joinToString(","))
            }
            if (this@Wireguard.keepAlive.isNotBlank()) {
                parameters.append("keepalive", this@Wireguard.keepAlive)
            }
            if (this@Wireguard.mtu.isNotBlank()) {
                parameters.append("mtu", this@Wireguard.mtu)
            }
            if (this@Wireguard.remoteDNS.isNotBlank()) {
                parameters.append("dns", this@Wireguard.remoteDNS.toCsvValues().joinToString(","))
            }
            if (this@Wireguard.finalMask.isNotBlank()) {
                encodedParameters.append("fm", this@Wireguard.finalMask.encodeURLParameter())
            }

            fragment = this@Wireguard.remarks
        }.buildString()
    }

    override fun update(other: ProxyServer<*>) {
        if (other !is Wireguard) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            server = other.server
            port = other.port
            secretKey = other.secretKey
            publicKey = other.publicKey
            preSharedKey = other.preSharedKey
            reserved = other.reserved
            address = other.address
            mtu = other.mtu
            finalMask = other.finalMask
            remoteDNS = other.remoteDNS
            allowedIPs = other.allowedIPs
            keepAlive = other.keepAlive
            additionalPeers = other.additionalPeers.map { it.copy() }
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateRequired(secretKey, "SecretKey")
        validateRemarks(remarks)
        peers().forEach { peer ->
            validateServerAddress(peer.server, peer.port)
            validateRequired(peer.publicKey, "PublicKey")
            if (additionalPeers.isNotEmpty()) validateRequired(peer.allowedIPs, "AllowedIPs")
            validateWireguardAddresses(peer.allowedIPs)
            validateOptionalIntRange(peer.keepAlive, "PersistentKeepalive", 0, 65535)
        }
        if (!remoteDNS.toCsvValues().all(::isStrictRemoteDnsAddress)) {
            add(proxyValidationIssue(ProxyServerValidationError.WireguardRemoteDnsInvalid))
        }
    }

    override fun validateFull(): List<ProxyServerValidationIssue> = buildList {
        addAll(validateBasic())
        validateWireguardKey(secretKey, "SecretKey", required = false)
        peers().forEach { peer ->
            validateWireguardKey(peer.publicKey, "PublicKey", required = false)
            validateWireguardKey(peer.preSharedKey, "PreSharedKey", required = false)
        }
        validateWireguardReserved(reserved)
        validateWireguardAddresses(address)
        validateMtu(mtu)
        validateOptionalJsonObject(finalMask, "FinalMask")
    }

    fun remoteDnsAddresses(enableIpv6: Boolean = true): List<String> {
        val defaults = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
        val addresses = remoteDNS.toCsvValues().ifEmpty { defaults }
        // Xray uses MustParseAddr here; reject malformed input before handing it to the core.
        require(addresses.all(::isStrictRemoteDnsAddress)) { "WireGuard remote DNS must contain IP addresses" }
        if (enableIpv6) return addresses
        return addresses.filterNot { ':' in it }
            .ifEmpty { defaults.filterNot { ':' in it } }
    }
}

/** An IP literal Go's netip.ParseAddr accepts, as Xray parses remote DNS servers with it. */
internal fun isStrictRemoteDnsAddress(address: String): Boolean = when {
    ':' !in address -> address.isStrictDnsIpv4()
    '.' !in address -> isIpv6Address(address)
    else -> address.substringAfterLast(':').isStrictDnsIpv4() &&
        isIpv6Address(address.substringBeforeLast(':') + ":0:0")
}

private fun String.isStrictDnsIpv4(): Boolean = isIpv4Address(this) && split('.').all { octet ->
    octet.all { it in '0'..'9' } && (octet.length == 1 || !octet.startsWith('0'))
}
