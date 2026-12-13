// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import utils.putIfNotBlank
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import utils.proxyUrlRemarks
import utils.userInfoOrNull

@Serializable
data class Hysteria2(
    //standard
    var remarks: String = "",
    var server: String = "",
    var port: String = "443",
    var auth: String = "",
    var obfs: String = "",
    var obfsPassword: String = "",
    var sni: String = "",
    var pinSHA256: String = "",
    //v2rayNg
    var mport: String = "",
    var mportHopInt: String = "",
    var up: String = "",
    var down: String = "",
    var minPacketSize: String = "",
    var maxPacketSize: String = "",
    var alpn: String = "",
    var fp: String = "",
    var ech: String = "",
    var vcn: String = "",
) : UrlProxyServer<Hysteria2> {
    init {
        configureObfs(obfs, minPacketSize, maxPacketSize)
        mportHopInt = mportHopInt.normalizedHopInterval()
    }

    internal fun configureObfs(type: String, minSize: String = "", maxSize: String = "") {
        val normalized = type.trim().lowercase()
        obfs = when {
            normalized == "none" -> ""
            // v2rayNG also selects Gecko when a Salamander link specifies packet sizes.
            (normalized.isEmpty() || normalized == "salamander") &&
                (minSize.isNotBlank() || maxSize.isNotBlank()) -> "gecko"
            normalized.isNotEmpty() -> normalized
            obfsPassword.isNotBlank() -> "salamander"
            else -> ""
        }
        if (obfs.isEmpty()) obfsPassword = ""
        minPacketSize = if (obfs == "gecko") minSize.ifBlank { "512" } else ""
        maxPacketSize = if (obfs == "gecko") maxSize.ifBlank { "1200" } else ""
    }

    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "Hysteria2")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = "hysteria",
            settings = buildJsonObject {
                put("version", 2)
                put("address", server)
                put("port", port.toXrayPort())
            },
            streamSettings = buildJsonObject {
                put("network", "hysteria")
                putJsonObject("hysteriaSettings") {
                    put("version", 2)
                    put("auth", auth)
                }
                put("security", "tls")
                putJsonObject("tlsSettings") {
                    putIfNotBlank("serverName", sni)
                    putJsonArrayIfNotBlank("alpn", alpn)
                    putIfNotBlank("fingerprint", fp)
                    putIfNotBlank("echConfigList", ech)
                    putIfNotBlank("verifyPeerCertByName", vcn)
                    putIfNotBlank("pinnedPeerCertSha256", pinSHA256)
                }
                val finalMask = toXrayFinalMask()
                if (finalMask.isNotEmpty()) {
                    put("finalmask", finalMask)
                }
            },
        )
    }

    override fun parse(url: Url): Hysteria2 = parse(url.toString())

    internal fun parse(value: String): Hysteria2 {
        val parsed = parseHysteria2Url(value)
        val url = parsed.url
        //standard
        this.remarks = url.proxyUrlRemarks()
        this.server = url.proxyUrlHost()
        this.port = url.port.toString()
        this.auth = url.userInfoOrNull().orEmpty()
        this.obfsPassword = url.parameters["obfs-password"] ?: ""
        configureObfs(
            url.parameters["obfs"].orEmpty(),
            url.parameters["minPacketSize"].orEmpty(),
            url.parameters["maxPacketSize"].orEmpty(),
        )
        this.sni = url.parameters["sni"] ?: ""
        // Xray requires TLS for HY2, including legacy links that specified security=none.
        require(url.parameters["security"].orEmpty().lowercase() in setOf("", "none", "tls")) {
            "Unsupported Hysteria2 security"
        }
        require(Hysteria2InsecureKeys.none { key -> url.parameters.getAll(key).orEmpty().any { it.isEnabledFlag() } }) {
            "Hysteria2 insecure is not supported"
        }
        this.pinSHA256 = url.parameters["pinSHA256"] ?: ""
        this.alpn = url.parameters["alpn"].orEmpty()
        this.fp = url.parameters["fp"].orEmpty()
        this.ech = url.parameters["ech"].orEmpty()
        this.vcn = url.parameters["vcn"].orEmpty()
        //v2rayNg
        // Keep empty mport values authoritative too, matching existing links.
        this.mport = url.parameters["mport"] ?: url.parameters["ports"] ?: parsed.authorityPorts.orEmpty()
        requireValidHysteria2Ports(this.mport)
        this.mportHopInt = (url.parameters["mportHopInt"]?.takeIf(String::isNotBlank)
            ?: url.parameters["hop-interval"].orEmpty()).normalizedHopInterval()
        this.up = url.parameters["up"] ?: ""
        this.down = url.parameters["down"] ?: ""
        return this
    }

    override fun getUrl(): String {
        val interval = mportHopInt.normalizedHopInterval()
        return URLBuilder().apply {
            protocol = URLProtocol.createOrDefault(ProxyServerConstants.PROTOCOL_HYSTERIA2)
            setProxyUrlHost(this@Hysteria2.server)
            this@Hysteria2.port.toIntOrNull()?.let { port = it }
            user = this@Hysteria2.auth

            // Bandwidth is local to the client and excluded from Hysteria share URIs.
            mapOf(
                "obfs" to obfs,
                "obfs-password" to obfsPassword,
                "minPacketSize" to minPacketSize,
                "maxPacketSize" to maxPacketSize,
                "sni" to sni,
                "pinSHA256" to pinSHA256,
                "alpn" to alpn,
                "fp" to fp,
                "ech" to ech,
                "vcn" to vcn,
                "mport" to mport,
                (if ('-' in interval) "hop-interval" else "mportHopInt") to interval,
                "security" to "tls",
            ).forEach { (key, value) ->
                if (value.isNotBlank()) encodedParameters.append(key, value.encodeURLParameter())
            }

            fragment = this@Hysteria2.remarks
        }.buildString()
    }

    override fun update(other: ProxyServer<*>) {
        if (other !is Hysteria2) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            server = other.server
            port = other.port
            auth = other.auth
            obfsPassword = other.obfsPassword
            configureObfs(other.obfs, other.minPacketSize, other.maxPacketSize)
            sni = other.sni
            pinSHA256 = other.pinSHA256
            alpn = other.alpn
            fp = other.fp
            ech = other.ech
            vcn = other.vcn
            mport = other.mport
            mportHopInt = other.mportHopInt
            up = other.up
            down = other.down
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateCommonServerFields(remarks, server, port)
        validateRequired(auth, "password")
        validateOptionalPositivePortInterval(mportHopInt)
        if (obfs !in setOf("", "salamander", "gecko")) {
            addIssue(ProxyServerValidationError.HysteriaObfsUnsupported)
        }
        if (obfs.isNotEmpty()) validateRequired(obfsPassword, "obfs password")
        if (obfs == "gecko" && geckoPacketSize() == null) {
            addIssue(ProxyServerValidationError.HysteriaGeckoPacketSizeInvalid)
        }
    }

    override fun validateFull(): List<ProxyServerValidationIssue> = buildList {
        addAll(validateBasic())
        if (obfsPassword.isNotBlank() && obfsPassword.encodeToByteArray().size < 4) {
            addIssue(ProxyServerValidationError.HysteriaObfsPasswordTooShort)
        }
        validateHysteriaMultiPorts(mport)
        validateOptionalBandwidth(up, "up bandwidth")
        validateOptionalBandwidth(down, "down bandwidth")
        validateOptionalAlpn(alpn)
        validateOptionalFingerprint(fp)
        validateOptionalSha256(pinSHA256, "certificate fingerprint")
    }
}

internal val Hysteria2InsecureKeys = setOf("insecure", "allowInsecure", "allow_insecure")

private fun String.isEnabledFlag(): Boolean {
    return when (trim().lowercase()) {
        "1", "true", "yes", "on" -> true
        else -> false
    }
}

private fun Hysteria2.geckoPacketSize(): String? {
    val min = minPacketSize.toIntOrNull() ?: return null
    val max = maxPacketSize.toIntOrNull() ?: return null
    return if (min in 1..max && max <= 2048) "$min-$max" else null
}

internal fun String.hysteria2HopRangeOrNull(): IntRange? {
    val bounds = split('-', limit = 2).map { part ->
        val value = part.trim()
        val duration = Duration.parseOrNull(if (value.all(Char::isDigit)) "${value}s" else value) ?: return null
        val wholeSeconds = duration.inWholeSeconds
        if (wholeSeconds !in 0L..Int.MAX_VALUE.toLong() || duration != wholeSeconds.seconds) return null
        wholeSeconds.toInt()
    }
    return (bounds.first()..bounds.last()).takeUnless { it.isEmpty() }
}

private fun String.normalizedHopInterval(): String {
    if (isBlank()) return ""
    // Keep invalid drafts intact so validation can report them instead of resetting to the default.
    val range = hysteria2HopRangeOrNull() ?: return this
    return if (range.first == range.last) range.first.toString() else "${range.first}-${range.last}"
}

private fun Hysteria2.toXrayFinalMask(): JsonObject {
    return buildJsonObject {
        if (up.isNotBlank() || down.isNotBlank()) {
            putJsonObject("quicParams") {
                put("congestion", "brutal")
                putIfNotBlank("brutalUp", up)
                putIfNotBlank("brutalDown", down)
            }
        }
        if (obfs.isNotEmpty() || mport.isNotBlank()) {
            putJsonArray("udp") {
                if (obfs.isNotEmpty()) {
                    require(obfs == "salamander" || obfs == "gecko") { "Unsupported Hysteria2 obfuscation" }
                    require(obfsPassword.isNotBlank()) { "Missing Hysteria2 obfuscation password" }
                    add(buildJsonObject {
                        // Xray enables Gecko on the Salamander mask when packetSize is set.
                        put("type", "salamander")
                        putJsonObject("settings") {
                            put("password", obfsPassword)
                            if (obfs == "gecko") {
                                put("packetSize", requireNotNull(geckoPacketSize()) { "Invalid Gecko packet size" })
                            }
                        }
                    })
                }
                if (mport.isNotBlank()) {
                    // Xray wraps masks in reverse order; udphop must be outermost.
                    add(buildJsonObject {
                        put("type", "udphop")
                        putJsonObject("settings") {
                            put("mode", "intervalLocal,intervalRemote")
                            put("remotePorts", mport)
                            val interval = mportHopInt.ifBlank { DefaultHopIntervalSeconds.toString() }
                                .hysteria2HopRangeOrNull()
                            require(interval != null && interval.first >= 5) { "Invalid Hysteria2 hop interval" }
                            if (interval.first == interval.last) {
                                put("interval", interval.first)
                            } else {
                                put("interval", "${interval.first}-${interval.last}")
                            }
                        }
                    })
                }
            }
        }
    }
}

private const val DefaultHopIntervalSeconds = 30
