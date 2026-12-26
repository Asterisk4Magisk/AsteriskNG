// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.logs.AndroidAppLogger
import features.proxy.server.model.InvalidTlsPinException
import features.proxy.server.model.ParsedProxyUrl
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyServerConstants
import features.proxy.server.model.setCertificatePin
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.coroutineScope

internal suspend fun parseProxyServersFromUrls(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult = coroutineScope {
    val source = context.source
    val seenUrls = linkedSetOf<String>()
    val candidates = mutableListOf<ProxyUrlImportCandidate>()
    var urlCount = 0
    val pending = mutableMapOf<Int, Deferred<String?>>()

    fun importCandidate(url: String): Boolean {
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
        val parsed = result.getOrElse { error ->
            if (error !is InvalidTlsPinException) return false
            // Do not retry an invalid pin as an embedded URL with the last comma removed.
            context.tlsPins.skipInvalid()
            return true
        }
        if (parsed.needsTlsPin) {
            pending[candidates.size] = context.tlsPins.request(this, parsed.server) ?: return true
        }
        candidates += ProxyUrlImportCandidate(parsed.server)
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

    // Resolve in input order before assigning v2rayN group and chain member indexes.
    val ready = if (pending.isEmpty()) candidates else candidates.filterIndexed { index, candidate ->
        val probe = pending[index] ?: return@filterIndexed true
        val pin = context.tlsPins.awaitPin(probe) ?: return@filterIndexed false
        candidate.server.setCertificatePin(pin)
        true
    }
    ProxyServerImportResult(
        urlCount = urlCount,
        servers = resolveV2rayNImportCandidates(ready)
            .applyMihomoProviderServerOptions(context.mihomoProviderOptions),
    )
}

private fun parseProxyServerUrl(
    url: String,
    index: Int,
    source: ProxyServerImportSource,
): Result<ParsedProxyUrl> {
    return runCatching {
        val parsed = ProxyServer.parseForImport(url)
        val issues = parsed.server.validateBasic()
        if (issues.isNotEmpty()) {
            throw IllegalArgumentException("Basic validation failed: ${issues.joinToString { it.error.name }}")
        }
        parsed
    }
        .onFailure { error ->
            // The caller reports these skips together without logging every rejected link.
            if (error is InvalidTlsPinException) return@onFailure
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

private val HttpsProxyOptions = setOf("sni", "peer", "fp", "alpn", "ech", "pcs", "pinsha256", "vcn")
private val NextUrlBoundary = Regex("""(?<!\s)\s+(?=[a-zA-Z][a-zA-Z0-9+.-]*://)""")

private val ProxyServerUrlRegex = Regex(
    "(?i)(?<![a-z0-9+._-])(?:https?|socks|socks4|socks5h?|ss|vmess|vless|v2rayn|trojan|hy2|hysteria2|wg|wireguard|masque)://[^\\s<>\"']+",
)

private const val ProxyServerImportLogTag = "ProxyServerImport"
