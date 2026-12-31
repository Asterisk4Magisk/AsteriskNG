// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.Parameters
import io.ktor.http.ParametersBuilder
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import io.ktor.http.parsing.ParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import utils.decodeFlexibleBase64StringOrNull
import utils.isEnabledFlag

object ProxyServerConstants {
    const val PROTOCOL_HTTP = "http"
    const val PROTOCOL_SOCKS = "socks"
    const val PROTOCOL_SOCKS4 = "socks4"
    const val PROTOCOL_SOCKS5 = "socks5"
    const val PROTOCOL_SS = "ss"
    const val PROTOCOL_VMESS = "vmess"
    const val PROTOCOL_VLESS = "vless"
    const val PROTOCOL_TROJAN = "trojan"
    const val PROTOCOL_HYSTERIA2 = "hysteria2"
    const val PROTOCOL_HY2 = "hy2"
    const val PROTOCOL_WIREGUARD = "wireguard"
    const val PROTOCOL_MASQUE = "masque"
    const val PROTOCOL_STRATEGY_GROUP = "strategy-group"
    const val PROTOCOL_CHAIN_PROXY = "chain-proxy"
    const val PROTOCOL_CUSTOM = "custom"
}

@Serializable
data class ProxyServerInfo(
    val remarks: String,
    val address: String,
    val protocol: String,
)

interface ProxyServer<T : ProxyServer<T>> {
    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun parse(str: String): ProxyServer<*> {
            val parsed = parseForImport(str)
            require(!parsed.needsTlsPin) { "Missing TLS certificate pin" }
            return parsed.server
        }

        internal fun parseForImport(str: String): ParsedProxyUrl {
            val value = str.trim()
            parseLegacyProxyServerUrl(value)?.let { server ->
                return server
            }
            // Hysteria2 authority ports may contain lists/ranges that Ktor cannot parse directly.
            val scheme = value.substringBefore("://")
            if (scheme.equals(ProxyServerConstants.PROTOCOL_HY2, ignoreCase = true) ||
                scheme.equals(ProxyServerConstants.PROTOCOL_HYSTERIA2, ignoreCase = true)
            ) {
                val parsed = parseHysteria2Url(value)
                return Hysteria2().parse(parsed).withUrlPins(parsed.url)
            }

            // Ktor represents both an omitted port and an explicit zero as 0.
            if (scheme.lowercase() in setOf("socks", "socks5", "socks5h", "http", "https")) {
                val endpoint = value.substringAfter("://").substringBefore('/').substringBefore('?')
                    .substringBefore('#').substringAfterLast('@')
                if (':' in endpoint && !endpoint.endsWith(']')) {
                    require(endpoint.substringAfterLast(':').toIntOrNull() in 1..65535) { "Invalid proxy port" }
                }
            }
            val url = Url(value)
            val server = when (url.protocol.name) {
                "https", ProxyServerConstants.PROTOCOL_HTTP -> HTTP().parse(url)
                ProxyServerConstants.PROTOCOL_SOCKS,
                "socks5h",
                ProxyServerConstants.PROTOCOL_SOCKS5 -> Socks().parse(url)
                ProxyServerConstants.PROTOCOL_SS -> Shadowsocks().parse(url)
                ProxyServerConstants.PROTOCOL_VMESS -> {
                    if (url.user == null) {
                        val originJson = url.host.decodeProxyUrlBase64()
                        return decodeLegacyVMess(originJson)
                    } else {
                        VMess().parse(url)
                    }
                }

                ProxyServerConstants.PROTOCOL_VLESS -> VLESS().parse(url)
                ProxyServerConstants.PROTOCOL_TROJAN -> Trojan().parse(url)
                ProxyServerConstants.PROTOCOL_HY2, ProxyServerConstants.PROTOCOL_HYSTERIA2 -> Hysteria2().parse(url)
                "wg", ProxyServerConstants.PROTOCOL_WIREGUARD -> Wireguard().parse(url)
                ProxyServerConstants.PROTOCOL_MASQUE -> Masque().parse(url)
                else -> throw ParseException("Unsupported ProxyServer url protocol: ${url.protocol.name}")
            }
            return server.withUrlPins(url)
        }

        private fun parseLegacyProxyServerUrl(value: String): ParsedProxyUrl? {
            val scheme = value.substringBefore("://", missingDelimiterValue = "")
            val payload = value.substringAfter("://", missingDelimiterValue = "")
            val body = payload.substringBefore("#")
            if (body.isBlank()) return null
            return when {
                scheme.equals(ProxyServerConstants.PROTOCOL_VMESS, ignoreCase = true) &&
                    !body.contains('@') &&
                    !body.contains('?') -> {
                    val originJson = body.decodeProxyUrlBase64()
                    decodeLegacyVMess(originJson, payload.substringAfter("#", ""))
                }

                scheme.lowercase() in setOf("socks", "socks5", "socks5h") &&
                    body.none { it in "@:?" } -> {
                    val decoded = runCatching { body.decodeProxyUrlBase64() }.getOrNull()
                        ?: return null
                    if ('@' !in decoded) return null
                    val credentials = decoded.substringBeforeLast('@')
                    require(':' in credentials)
                    val [host, port] = requireNotNull(parseHostPort(decoded.substringAfterLast('@')))
                    val server = Socks(
                        payload.substringAfter("#", "").toProxyUrlRemarks(), host, port,
                        credentials.substringBefore(':'), credentials.substringAfter(':'),
                    )
                    ParsedProxyUrl(server)
                }

                scheme.equals(ProxyServerConstants.PROTOCOL_SS, ignoreCase = true) &&
                    !body.contains('@') -> {
                    val remarks = payload.substringAfter("#", missingDelimiterValue = "").toProxyUrlRemarks()
                    val decoded = body.decodeProxyUrlBase64()
                    ParsedProxyUrl(Shadowsocks().parseLegacy(decoded, remarks))
                }

                else -> null
            }
        }
    }

    fun getInfo(): ProxyServerInfo
    fun toXrayOutbound(tag: String): OutboundObject
    fun validateBasic(): List<ProxyServerValidationIssue>
    fun validateAdditional(): List<ProxyServerValidationIssue> = emptyList()
    fun validateFull(): List<ProxyServerValidationIssue> = validateBasic() + validateAdditional()
}

internal val ProxyUrlInsecureKeys = setOf(
    "insecure", "allowInsecure", "allow_insecure", "allow-insecure", "skip-cert-verify", "skip_cert_verify",
)

internal class InvalidTlsPinException : IllegalArgumentException("Invalid or conflicting TLS certificate pins")

/** Keep unresolved pins out of stored profiles and ordinary, synchronous URL parsing. */
internal class ParsedProxyUrl(val server: ProxyServer<*>, val needsTlsPin: Boolean = false)

private fun Url.hasInsecureTlsFlag(): Boolean =
    ProxyUrlInsecureKeys.any { key -> parameters.getAll(key).orEmpty().any(String::isEnabledFlag) }

private fun ProxyServer<*>.withUrlPins(url: Url): ParsedProxyUrl {
    // MASQUE ignores insecure. An automatic certificate pin would replace WARP's public key check.
    if (this is Masque || !url.hasInsecureTlsFlag()) return ParsedProxyUrl(this)
    val parameters = url.parameters
    val pins = listOf("pcs", "pinSHA256").flatMap { key ->
        val values = parameters.getAll(key) ?: return@flatMap emptyList()
        if (values.isEmpty()) throw InvalidTlsPinException()
        values
    }
    return withTlsPins(pins)
}

internal val ProxyServer<*>.tlsParameters: V2RayParameters?
    get() = when (this) {
        is VLESS -> parms
        is VMess -> parms
        is Trojan -> parms
        is HTTP -> parms
        else -> null
    }?.takeIf { it.security == "tls" }

internal fun ProxyServer<*>.setCertificatePin(pin: String) {
    if (this is Hysteria2) pinSHA256 = pin else requireNotNull(tlsParameters).pcs = pin
}

internal fun ProxyServer<*>.withTlsPins(pins: List<String>): ParsedProxyUrl {
    if (this !is Hysteria2 && tlsParameters == null) throw InvalidTlsPinException()
    if (pins.isEmpty()) return ParsedProxyUrl(this, needsTlsPin = true)

    // Xray accepts several fingerprints and OpenSSL notation. Compare normalized sets
    // so spelling and order cannot turn equivalent aliases into a conflict.
    val normalized = pins.map { list ->
        list.split(',').map { pin ->
            pin.normalizedSha256PinOrNull() ?: throw InvalidTlsPinException()
        }.toSet()
    }
    if (normalized.distinct().size != 1) throw InvalidTlsPinException()
    setCertificatePin(pins.first())
    return ParsedProxyUrl(this)
}

internal fun String.decodeProxyUrlBase64(): String =
    decodeFlexibleBase64StringOrNull() ?: throw IllegalArgumentException("Bad proxy URL base64")

interface UrlProxyServer<T : UrlProxyServer<T>> : ProxyServer<T> {
    fun parse(url: Url): T
    fun getUrl(): String
}

fun ProxyServer<*>.isCompositeProxyServer(): Boolean {
    return this is StrategyGroup || this is ChainProxy
}

fun ProxyServer<*>.isCustomProxyServer(): Boolean {
    return this is Custom
}

internal fun ProxyServer<*>.isChainMember(): Boolean =
    !isCompositeProxyServer() && !isCustomProxyServer()

internal val ProxyServer<*>.usesXdrive: Boolean
    get() = this is VLESS && parms.type.toCanonicalV2RayTransportType() == V2RayTransportXdrive

internal fun ProxyServer<*>.supportsShareUrl(): Boolean = when (this) {
    is Shadowsocks -> canShareAsUrl()
    is Wireguard -> additionalPeers.isEmpty()
    is Hysteria2 -> fp.isValidTlsFingerprint()
    is Masque -> fingerprint.isValidTlsFingerprint()
    is HTTP -> headers.isBlank() && parms.activeFingerprint.isValidTlsFingerprint()
    is Socks -> parms.security == "none"
    is VMess -> parms.canShareAsUrl()
    is VLESS -> parms.canShareAsUrl()
    is Trojan -> parms.canShareAsUrl()
    else -> this is UrlProxyServer<*>
}

internal val V2RayParameters.activeFingerprint: String?
    get() = fp.takeUnless { security == "none" }

private fun V2RayParameters.canShareAsUrl(): Boolean =
    activeFingerprint.isValidTlsFingerprint() &&
        (type.toCanonicalV2RayTransportType() != V2RayTransportRaw || headerType != "http" ||
            (httpMethod.isNullOrBlank() && headers.isNullOrBlank()))

fun ProxyServer<*>.getUrlOrNull(): String? =
    if (this is UrlProxyServer<*> && supportsShareUrl()) getUrl() else null

fun ProxyServer<*>.getCopyTextOrNull(): String? {
    return when (this) {
        is Custom -> configJson
        is UrlProxyServer<*> -> getUrlOrNull()
        else -> null
    }
}

// Form encoding maps spaces to '+', which other proxy clients preserve literally.
internal fun URLBuilder.appendProxyParameters(params: V2RayParameters) {
    params.get().forEach { name, values ->
        values.forEach { value -> encodedParameters.append(name, value.encodeURLParameter()) }
    }
}

@Serializable
data class V2RayParameters(
    // standard
    var type: String = "raw",
    var security: String = "none",
    var path: String? = null,
    var host: String? = null,
    var headers: String? = null,
    var mtu: String? = null,
    var tti: String? = null,
    var seed: String? = null,
    var serviceName: String? = null,
    var mode: String? = null,
    var authority: String? = null,
    var extra: String? = null,
    var fm: String? = null,
    var fp: String? = null,
    var sni: String? = null,
    var alpn: String? = null,
    var ech: String? = null,
    var pcs: String? = null,
    var vcn: String? = null,
    var pbk: String? = null,
    var sid: String? = null,
    var pqv: String? = null,
    var spx: String? = null,
    // v2rayN
    var headerType: String? = "none",
    var httpMethod: String? = null,
    // XDRIVE
    var xdriveService: String? = null,
    var xdriveEndpoint: String? = null,
    var xdriveSecrets: String? = null,
    var xdriveExtra: String? = null,
) {
    fun parse(url: Url, defaultType: String, defaultSecurity: String): V2RayParameters {
        this.type = (url.parameters["type"] ?: url.parameters["network"]).toCanonicalV2RayTransportType(defaultType)
        val securityValues = url.parameters.getAll("security").orEmpty()
            .filter(String::isNotBlank).map { it.lowercase() }.distinct()
        require(securityValues.size <= 1) { "Conflicting security options" }
        val explicitSecurity = securityValues.singleOrNull()
            ?.takeUnless { url.protocol.name == "vmess" && it in VmessUrlCiphers }
        val tls = url.parameters.getAll("tls").orEmpty().filter(String::isNotBlank).map { value ->
            when {
                value.isEnabledFlag() || value.equals("tls", true) -> true
                value.lowercase() in setOf("false", "0", "none", "no", "off") -> false
                else -> throw IllegalArgumentException("Invalid TLS option")
            }
        }.distinct()
        require(tls.size <= 1 && (tls.isEmpty() || explicitSecurity == null || (explicitSecurity != "none") == tls.single())) {
            "Conflicting TLS options"
        }
        this.security = explicitSecurity ?: tls.singleOrNull()?.let { if (it) "tls" else "none" } ?: defaultSecurity
        require(security in setOf("tls", "reality", "none"))
        if (security != "tls" && url.hasInsecureTlsFlag()) throw InvalidTlsPinException()
        require(security == "tls" || listOf("ech", "pcs", "vcn").all { url.parameters[it].isNullOrBlank() })
        this.fm = url.parameters["fm"]
        when (this.type) {
            V2RayTransportRaw -> {
                this.path = url.parameters["path"]
                this.headerType = url.parameters["headerType"] ?: url.parameters["header_type"] ?: "none"
                this.host = url.parameters["host"]
            }

            V2RayTransportMkcp -> {
                this.headerType = url.parameters["headerType"] ?: url.parameters["header_type"]
                this.host = url.parameters["host"]
                this.mtu = url.parameters["mtu"]
                this.tti = url.parameters["tti"]
                this.seed = url.parameters["seed"]
                this.fm = finalMaskText()
                this.headerType = "none"
                this.seed = null
                this.host = null
            }

            V2RayTransportWebSocket -> {
                this.path = url.parameters["path"].appendWebSocketEarlyData(
                    ed = url.parameters["ed"],
                    eh = url.parameters["eh"],
                )
                this.host = url.parameters["host"]
                this.headers = url.parameters["headers"]
            }

            V2RayTransportHttpUpgrade -> {
                this.path = url.parameters["path"]
                this.host = url.parameters["host"]
                this.headers = url.parameters["headers"]
            }

            V2RayTransportGrpc -> {
                this.mode = url.parameters["mode"] ?: "gun"
                this.authority = url.parameters["authority"]
                this.serviceName = url.parameters["serviceName"]
            }

            V2RayTransportXhttp -> {
                this.path = url.parameters["path"]
                this.host = url.parameters["host"]
                this.mode = url.parameters["mode"]
                this.extra = url.parameters["extra"]
            }

            "http", "h2", "h3" -> {}
            else -> {}
        }
        when (this.security) {
            "none" -> {}
            "tls" -> {
                this.fp = url.parameters["fp"]
                this.sni = url.parameters["sni"] ?: url.parameters["peer"]
                this.alpn = url.parameters["alpn"]
                this.ech = url.parameters["ech"]?.replace(' ', '+')
                this.pcs = url.parameters["pcs"]
                this.vcn = url.parameters["vcn"]
            }

            "reality" -> {
                this.fp = url.parameters["fp"] ?: "chrome"
                this.sni = url.parameters["sni"] ?: url.parameters["peer"]
                this.pbk = url.parameters["pbk"]
                this.sid = url.parameters["sid"]
                this.pqv = url.parameters["pqv"]
                this.spx = url.parameters["spx"]
            }

            else -> {}
        }
        return this
    }

    fun get(): Parameters {
        val transportType = type.toCanonicalV2RayTransportType()
        val securityType = security.ifBlank { "none" }
        return ParametersBuilder().apply {
            appendIfNotBlank("type", transportType)
            appendIfNotBlank("security", securityType)
            appendIfNotBlank("fm", this@V2RayParameters.finalMaskText())
            when (transportType) {
                V2RayTransportRaw -> {
                    appendIfNotBlank("headerType", this@V2RayParameters.headerType)
                    if (this@V2RayParameters.headerType == "http") {
                        appendIfNotBlank("path", this@V2RayParameters.path)
                        appendIfNotBlank("host", this@V2RayParameters.host)
                    }
                }

                V2RayTransportMkcp -> {
                    appendIfNotBlank("mtu", this@V2RayParameters.mtu)
                    appendIfNotBlank("tti", this@V2RayParameters.tti)
                }

                V2RayTransportWebSocket, V2RayTransportHttpUpgrade -> {
                    appendIfNotBlank("path", this@V2RayParameters.path)
                    appendIfNotBlank("host", this@V2RayParameters.host)
                    appendIfNotBlank("headers", this@V2RayParameters.headers.toXrayHttpHeaders("headers")?.toString())
                }

                "grpc" -> {
                    appendIfNotBlank("mode", this@V2RayParameters.mode)
                    appendIfNotBlank("authority", this@V2RayParameters.authority)
                    appendIfNotBlank("serviceName", this@V2RayParameters.serviceName)
                }

                V2RayTransportXhttp -> {
                    appendIfNotBlank("path", this@V2RayParameters.path)
                    appendIfNotBlank("host", this@V2RayParameters.host)
                    appendIfNotBlank("mode", this@V2RayParameters.mode)
                    appendIfNotBlank("extra", this@V2RayParameters.extra)
                }

                "xdrive" -> Unit
                else -> throw ParseException("Unknown v2ray transport type: $type")
            }
            when (securityType) {
                "none" -> {}
                "tls" -> {
                    appendIfNotBlank("fp", this@V2RayParameters.fp)
                    appendIfNotBlank("sni", this@V2RayParameters.sni)
                    appendIfNotBlank("alpn", this@V2RayParameters.alpn)
                    appendIfNotBlank("ech", this@V2RayParameters.ech)
                    appendIfNotBlank("pcs", this@V2RayParameters.pcs)
                    appendIfNotBlank("vcn", this@V2RayParameters.vcn)
                }

                "reality" -> {
                    appendIfNotBlank("fp", this@V2RayParameters.fp)
                    appendIfNotBlank("sni", this@V2RayParameters.sni)
                    appendIfNotBlank("pbk", this@V2RayParameters.pbk)
                    appendIfNotBlank("sid", this@V2RayParameters.sid)
                    appendIfNotBlank("pqv", this@V2RayParameters.pqv)
                    appendIfNotBlank("spx", this@V2RayParameters.spx)
                }

                else -> throw ParseException("Unknown v2ray security type: $security")
            }
        }.build()
    }
}

private fun ParametersBuilder.appendIfNotBlank(name: String, value: String?) {
    value?.takeIf(String::isNotBlank)?.let { append(name, it) }
}

internal fun String?.appendWebSocketEarlyData(ed: String?, eh: String?): String? {
    val rawEarlyData = ed?.trim()?.takeIf(String::isNotBlank) ?: return this
    val earlyData = rawEarlyData.toIntOrNull()
        ?: throw IllegalArgumentException("WebSocket early data must be integer")
    if (earlyData <= 0) return this
    if (!eh.isNullOrBlank() && !eh.equals(WebSocketEarlyDataHeader, ignoreCase = true)) {
        throw IllegalArgumentException("WebSocket early data header is not supported: $eh")
    }
    val path = this?.takeIf(String::isNotBlank) ?: "/"
    val separator = if ('?' in path) "&" else "?"
    return "$path${separator}ed=$earlyData"
}

private const val WebSocketEarlyDataHeader = "Sec-WebSocket-Protocol"
