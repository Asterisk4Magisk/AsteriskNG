// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.logs.AndroidAppLogger
import features.proxy.server.model.InsecureTlsException
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyServerConstants
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.TlsCertificatePinResolver

internal suspend fun parseProxyServersFromUrls(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult {
    val source = context.source
    val seenUrls = linkedSetOf<String>()
    val candidates = mutableListOf<ProxyUrlImportCandidate>()
    var urlCount = 0
    var skippedInsecureCount = 0
    var pinResolveAttempts = 0

    suspend fun importCandidate(url: String): Boolean {
        // Do not consume HTTPS subscription or web links as proxy nodes.
        if (url.startsWith("https://", ignoreCase = true)) {
            val address = url.substringBefore('#')
            val authority = address.substringAfter("://").substringBefore('?').removeSuffix("/")
            val options = address.substringAfter('?', "")
            val proxyOption = options.split('&').any {
                it.equals("security=tls", true) || it.equals("tls=1", true) ||
                    it.equals("tls=true", true) || it.equals("tls=tls", true) ||
                    it.substringBefore('=').lowercase() in HttpsProxyOptions && it.substringAfter('=', "").isNotBlank()
            }
            // A tagged endpoint alone is ambiguous in a downloaded subscription response.
            val taggedPort = source != ProxyServerImportSource.SubscriptionUrl &&
                source != ProxyServerImportSource.MihomoProxyProviderUrl &&
                options.isEmpty() && '#' in url && authority.substringAfterLast(':', "").toIntOrNull() in 1..65535
            if ('/' in authority || ('@' !in authority && !proxyOption && !taggedPort)) return false
        }
        if (!seenUrls.add(url)) return true
        if (url.startsWith(V2rayNSharePrefix, ignoreCase = true)) {
            val candidate = runCatching { parseV2rayNImportCandidate(url, urlCount) }.getOrElse {
                // Decoder exceptions can contain the private JSON payload.
                AndroidAppLogger.warn(ProxyServerImportLogTag, "Failed to import v2rayN share index=$urlCount source=${source.logName}")
                null
            }
            urlCount += 1
            candidate?.let(candidates::add)
            return candidate != null
        }
        val result = parseProxyServerUrl(
            url = url.withMihomoProviderUrlOverrides(context.mihomoProviderOptions),
            index = urlCount,
            source = source,
        )
        urlCount += 1
        if (result.exceptionOrNull() is InsecureTlsException) {
            val resolver = context.tlsCertificatePinResolver
            if (resolver != null && pinResolveAttempts < MaxInsecurePinResolutions) {
                pinResolveAttempts += 1
                val recovered = recoverPinnedProxyServer(url, resolver)
                if (recovered != null) {
                    candidates += ProxyUrlImportCandidate(recovered)
                    return true
                }
            }
            // Consume the whole link so embedded URL extraction cannot trim an invalid trailing pin.
            skippedInsecureCount++
            return true
        }
        val server = result.getOrNull() ?: return false
        candidates += ProxyUrlImportCandidate(server)
        return true
    }

    text.lineSequence().flatMap { NextUrlBoundary.splitToSequence(it) }.forEach { rawLine ->
        val line = rawLine.trim().trimStart(ImportByteOrderMark)
        if (line.isBlank()) return@forEach

        if (line.startsWithProxyServerScheme()) {
            if (importCandidate(line)) return@forEach
        }

        line.embeddedProxyServerUrls()
            .filterNot { url -> url == line }
            .forEach { url ->
                importCandidate(url)
            }
    }

    return ProxyServerImportResult(
        urlCount = urlCount,
        servers = resolveV2rayNImportCandidates(candidates)
            .applyMihomoProviderServerOptions(context.mihomoProviderOptions),
        skippedInsecureCount = skippedInsecureCount,
    )
}

private fun parseProxyServerUrl(
    url: String,
    index: Int,
    source: ProxyServerImportSource,
): Result<ProxyServer<*>> {
    return runCatching {
        val server = ProxyServer.parse(url)
        val issues = server.validateBasic()
        if (issues.isNotEmpty()) {
            throw IllegalArgumentException("Basic validation failed: ${issues.joinToString { it.error.name }}")
        }
        server
    }
        .onFailure { error ->
            // The caller reports these skips together without logging every rejected link.
            if (error is InsecureTlsException) return@onFailure
            AndroidAppLogger.warn(
                ProxyServerImportLogTag,
                url.importFailureMessage(index = index, source = source),
                // URI exceptions can include credentials and private keys.
                null,
            )
        }
}

private fun String.importFailureMessage(
    index: Int,
    source: ProxyServerImportSource,
): String {
    val protocol = substringBefore("://", missingDelimiterValue = "").ifBlank { "<blank>" }
    return "Failed to import proxy server URL source=${source.logName} index=$index protocol=$protocol length=$length"
}

private fun String.embeddedProxyServerUrls(): Sequence<String> {
    return ProxyServerUrlRegex.findAll(this)
        .map { match -> match.value.trimEnd(',', ';') }
}

private fun String.startsWithProxyServerScheme(): Boolean {
    val lower = lowercase()
    return ProxyServerUrlPrefixes.any { prefix -> lower.startsWith(prefix) }
}

private val ProxyServerUrlPrefixes = listOf(
    V2rayNSharePrefix,
    "${ProxyServerConstants.PROTOCOL_HTTP}://",
    "https://",
    "socks5h://",
    "${ProxyServerConstants.PROTOCOL_SOCKS}://",
    "${ProxyServerConstants.PROTOCOL_SOCKS4}://",
    "${ProxyServerConstants.PROTOCOL_SOCKS5}://",
    "${ProxyServerConstants.PROTOCOL_SS}://",
    "${ProxyServerConstants.PROTOCOL_VMESS}://",
    "${ProxyServerConstants.PROTOCOL_VLESS}://",
    "${ProxyServerConstants.PROTOCOL_TROJAN}://",
    "${ProxyServerConstants.PROTOCOL_HY2}://",
    "${ProxyServerConstants.PROTOCOL_HYSTERIA2}://",
    "wg://",
    "${ProxyServerConstants.PROTOCOL_WIREGUARD}://",
    "${ProxyServerConstants.PROTOCOL_MASQUE}://",
)

private val HttpsProxyOptions = setOf("sni", "peer", "fp", "alpn", "ech", "pcs", "vcn")
private val NextUrlBoundary = Regex("""(?<!\s)\s+(?=[a-zA-Z][a-zA-Z0-9+.-]*://)""")

private val ProxyServerUrlRegex = Regex(
    "(?i)(?<![a-z0-9+._-])(?:https?|socks|socks4|socks5h?|ss|vmess|vless|v2rayn|trojan|hy2|hysteria2|wg|wireguard|masque)://[^\\s<>\"']+",
)

private const val ProxyServerImportLogTag = "ProxyServerImport"
