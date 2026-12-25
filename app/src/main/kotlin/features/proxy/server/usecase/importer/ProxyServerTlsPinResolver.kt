// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyServerConstants
import features.proxy.server.model.ProxyUrlInsecureKeys
import features.proxy.server.model.isSha256Pin
import features.proxy.server.usecase.TlsCertificatePinResolver
import io.ktor.http.decodeURLQueryComponent
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import utils.decodeFlexibleBase64StringOrNull
import utils.encodeBase64
import utils.isEnabledFlag

/**
 * Imports links that explicitly ask for insecure TLS by pinning the server's current leaf
 * certificate instead of disabling verification in Xray. Non-TLS links, links that already carry
 * explicit (but invalid) pins, and endpoints that do not answer in time are still rejected.
 */
internal suspend fun recoverPinnedProxyServer(
    url: String,
    resolver: TlsCertificatePinResolver,
): ProxyServer<*>? = withTimeoutOrNull(PinResolveOverallTimeoutMs) {
    val rebuilt = buildPinnedShareUrl(url, resolver) ?: return@withTimeoutOrNull null
    runCatching {
        ProxyServer.parse(rebuilt).takeIf { server -> server.validateBasic().isEmpty() }
    }.getOrNull()
}

private suspend fun buildPinnedShareUrl(
    url: String,
    resolver: TlsCertificatePinResolver,
): String? {
    val scheme = url.substringBefore("://", "").lowercase()
    val afterScheme = url.substringAfter("://", "")
    val fragment = if ('#' in afterScheme) "#" + afterScheme.substringAfter('#') else ""
    val body = afterScheme.substringBefore('#')

    if (scheme == ProxyServerConstants.PROTOCOL_VMESS && '@' !in body && '?' !in body) {
        val origin = body.decodeFlexibleBase64StringOrNull() ?: return null
        val fields = runCatching { Json.parseToJsonElement(origin).jsonObject }.getOrNull() ?: return null
        val security = (fields["tls"] as? JsonPrimitive)?.content
            ?: (fields["security"] as? JsonPrimitive)?.content.orEmpty()
        if (!security.equals("tls", ignoreCase = true)) return null
        if (!hasMissingPin(fields["pcs"]) || !hasMissingPin(fields["pinSHA256"])) return null

        val host = (fields["add"] as? JsonPrimitive)?.content?.trim().orEmpty()
        val port = (fields["port"] as? JsonPrimitive)?.content?.trim()?.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        val sni = (fields["sni"] as? JsonPrimitive)?.content?.trim().orEmpty()
            .ifBlank { (fields["host"] as? JsonPrimitive)?.content?.trim().orEmpty() }
            .ifBlank { host }
        val pin = resolver.resolve(host, port, sni)?.takeIf { it.isSha256Pin() } ?: return null

        val updated = buildJsonObject {
            fields.forEach { (key, value) ->
                if (key !in ProxyUrlInsecureKeys && key != "pcs" && key != "pinSHA256") put(key, value)
            }
            put("tls", "tls")
            put("pcs", pin)
        }
        return "vmess://${updated.toString().encodeBase64()}$fragment"
    }

    if (scheme == V2rayNSharePrefix.removeSuffix("://")) return null
    val queryIndex = body.indexOf('?')
    val beforeQuery = if (queryIndex >= 0) body.substring(0, queryIndex) else body
    val authority = beforeQuery.substringBefore('/').substringAfterLast('@')
    val endpoint = parseAuthority(authority) ?: return null
    val (host, port) = endpoint

    val pairs = if (queryIndex >= 0) body.substring(queryIndex + 1).split('&').filter(String::isNotBlank) else emptyList()
    val decodedPairs = pairs.map { pair ->
        val rawKey = pair.substringBefore('=')
        val rawValue = pair.substringAfter('=', "")
        val key = runCatching { rawKey.decodeURLQueryComponent(plusIsSpace = false) }.getOrDefault(rawKey)
        val value = runCatching { rawValue.decodeURLQueryComponent(plusIsSpace = false) }.getOrDefault(rawValue)
        Triple(key, value, pair)
    }

    val isTls = scheme in setOf("hy2", ProxyServerConstants.PROTOCOL_HYSTERIA2, "https") ||
        decodedPairs.any { (key, value) -> key == "security" && value.equals("tls", true) } ||
        decodedPairs.any { (key, value) -> key == "tls" && (value.isEnabledFlag() || value.equals("tls", true)) }
    if (!isTls) return null

    for ((key, value) in decodedPairs) {
        if ((key == "pcs" || key == "pinSHA256") && value.isNotBlank()) return null
    }

    val sni = decodedPairs.firstOrNull { (key, value) -> key in setOf("sni", "peer") && value.isNotBlank() }?.second
        ?: host
    val pin = resolver.resolve(host, port, sni)?.takeIf { it.isSha256Pin() } ?: return null
    val pinKey = if (scheme in setOf("hy2", ProxyServerConstants.PROTOCOL_HYSTERIA2)) "pinSHA256" else "pcs"
    val keptPairs = decodedPairs.filter { (key) -> key !in ProxyUrlInsecureKeys && key != "pcs" && key != "pinSHA256" }
        .map { it.third } + "$pinKey=$pin"
    val schemeName = url.substringBefore("://")
    return "$schemeName://$beforeQuery?${keptPairs.joinToString("&")}$fragment"
}

private fun hasMissingPin(element: JsonElement?): Boolean =
    element == null || element is JsonNull || (element is JsonPrimitive && element.content.isBlank())

private fun parseAuthority(authority: String): Pair<String, Int>? {
    if (authority.isBlank()) return null
    if (authority.startsWith('[')) {
        val end = authority.indexOf(']')
        if (end <= 0) return null
        val host = authority.substring(1, end)
        val rest = authority.substring(end + 1)
        val port = if (rest.isEmpty()) 443 else {
            if (!rest.startsWith(':')) return null
            rest.substring(1).toIntOrNull() ?: return null
        }
        return host.takeIf { it.isNotBlank() }?.let { it to port }?.takeIf { it.second in 1..65535 }
    }
    val colon = authority.lastIndexOf(':')
    val host: String
    val port: Int
    if (colon >= 0) {
        host = authority.substring(0, colon)
        port = authority.substring(colon + 1).toIntOrNull() ?: return null
    } else {
        host = authority
        port = 443
    }
    return host.takeIf { it.isNotBlank() }?.let { it to port }?.takeIf { it.second in 1..65535 }
}

internal object DefaultTlsCertificatePinResolver : TlsCertificatePinResolver {
    override suspend fun resolve(host: String, port: Int, sni: String?): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(PinResolveTimeoutMs) {
            runCatching { readLeafSha256(host.trim(), port, sni?.trim().orEmpty().ifBlank { host.trim() }) }.getOrNull()
        }
    }

    private fun readLeafSha256(host: String, port: Int, serverName: String): String? {
        if (host.isBlank() || port !in 1..65535) return null
        val cleanHost = host.removeSurrounding("[", "]")
        val leaf = AtomicReference<X509Certificate?>()
        // Captures the public leaf certificate during the handshake and aborts before an
        // unverified session can be used. Only the SHA-256 pin is kept; the proxy core then
        // verifies this exact pin on every connection.
        val captureOnlyTrustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                leaf.set(chain?.firstOrNull())
                throw CertificateException("Leaf certificate captured for pinning")
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(captureOnlyTrustManager), null)
        val socket = context.socketFactory.createSocket() as SSLSocket
        try {
            socket.useClientMode = true
            socket.soTimeout = PinResolveTimeoutMs.toInt()
            socket.connect(InetSocketAddress(cleanHost, port), PinResolveTimeoutMs.toInt())
            if (!serverName.isIpLiteral()) {
                socket.sslParameters = socket.sslParameters.apply { serverNames = listOf(SNIHostName(serverName)) }
            }
            runCatching { socket.startHandshake() }
        } finally {
            runCatching { socket.close() }
        }
        val certificate = leaf.get() ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
}

private fun String.isIpLiteral(): Boolean =
    startsWith('[') || (all { it in '0'..'9' || it == '.' }) || ':' in this

private const val PinResolveTimeoutMs = 4_000L
private const val PinResolveOverallTimeoutMs = 6_000L
internal const val MaxInsecurePinResolutions = 32
