// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.logs.AndroidAppLogger
import features.proxy.server.model.ProxyServer
import features.proxy.server.usecase.EmptyProxyServerImportResult
import features.proxy.server.usecase.MaxProxyServerImportBytes
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.ProxyServerProviderRequest
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.nodes.Tag
import org.snakeyaml.engine.v2.resolver.CoreScalarResolver
import org.snakeyaml.engine.v2.resolver.JsonScalarResolver
import org.snakeyaml.engine.v2.schema.JsonSchema
import utils.toLogHost
import java.net.URI
import kotlin.coroutines.cancellation.CancellationException

private const val LogTag = "ProxyServerMihomoYamlImport"
private val MihomoYamlImportLoadSettings = LoadSettings.builder()
    // Resolve plain << during composition, retaining the original scalar and alias rules.
    .setSchema(object : JsonSchema() {
        override fun getScalarResolver() = JsonScalarResolver().apply {
            addImplicitResolver(Tag.MERGE, CoreScalarResolver.MERGE, "<")
        }
    })
    .setCodePointLimit(MaxProxyServerImportBytes)
    .build()

internal suspend fun parseProxyServersFromMihomoYamlConfig(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult {
    val source = context.source
    val root = runCatching {
        Load(MihomoYamlImportLoadSettings).loadFromString(text.trimStart(ImportByteOrderMark))
    }.onFailure { error ->
        AndroidAppLogger.warn(
            LogTag,
            "Failed to parse ${source.logName} as mihomo YAML (${error.javaClass.simpleName})",
        )
    }.getOrNull() ?: return EmptyProxyServerImportResult
    val configs = root.mihomoProxyConfigs()
    val providers = root.asStringMap()?.map("proxy-providers").orEmpty()
    if (configs.isEmpty() && providers.isEmpty()) {
        return EmptyProxyServerImportResult
    }

    val direct = configs.importMihomoNodes(source, context.mihomoProviderOptions)
    val servers = direct.servers.toMutableList()
    var skippedCount = direct.skippedCount
    var importedConfigCount = direct.urlCount + providers.size
    for ([name, raw] in providers) {
        val provider = raw.asStringMap() ?: continue
        val result = try {
            provider.importProvider(name, context)
        } catch (error: UnsupportedMihomoProviderException) {
            AndroidAppLogger.warn(LogTag, "Skipped mihomo proxy-provider name=$name reason=${error.message}")
            skippedCount++
            continue
        }
        servers += result.servers
        skippedCount += result.skippedCount
        importedConfigCount += result.urlCount
    }

    if (skippedCount > 0) {
        AndroidAppLogger.warn(
            LogTag,
            "Imported ${servers.size} ${source.logName} mihomo YAML Proxy Servers, " +
                "skipped $skippedCount/$importedConfigCount unsupported or invalid Proxy Servers",
        )
    }
    return ProxyServerImportResult(
        urlCount = importedConfigCount,
        servers = servers,
    )
}

private fun List<MihomoYamlMap>.importMihomoNodes(
    source: ProxyServerImportSource,
    options: List<MihomoProviderOptions>,
): MihomoImportResult {
    if (isEmpty()) return MihomoImportResult.Empty
    val selected = options.fold(this) { nodes, option -> option.apply(nodes) }
    val servers = selected.mapIndexedNotNull { index, config -> config.toMihomoProxyServerOrNull(source, index) }
    // Provider filters intentionally exclude nodes and do not count as failed imports.
    return MihomoImportResult(urlCount = size, servers = servers, skippedCount = selected.size - servers.size)
}

private fun MihomoYamlMap.toMihomoProxyServerOrNull(
    source: ProxyServerImportSource,
    index: Int,
): ProxyServer<*>? {
    val type = string("type")?.lowercase().orEmpty()
    val name = string("name").orEmpty()
    return runCatching {
        toMihomoProxyServer(type)
    }.onFailure { error ->
        val reason = if (error is UnsupportedMihomoProxyException) {
            error.message.orEmpty()
        } else {
            "invalid proxy config (${error.javaClass.simpleName})"
        }
        AndroidAppLogger.warn(
            LogTag,
            skippedMessage(source, index, name, type, reason),
        )
    }.getOrNull()
}

private fun MihomoYamlMap.toMihomoProxyServer(type: String): ProxyServer<*> {
    if (type.isBlank()) unsupported("missing proxy type")
    if (map("smux")?.boolean("enabled") == true) unsupported("smux is not supported")
    if (type in setOf("ss", "shadowsocks", "socks", "socks5") && boolean("udp-over-tcp") == true) {
        unsupported("udp-over-tcp is not supported")
    }
    if (type == "vmess" || type == "vless") {
        val encoding = string("packet-encoding")?.lowercase()
        val xudp = type == "vmess" && (encoding == "xudp" || boolean("xudp") == true)
        if (!xudp && (boolean("packet-addr") == true || encoding in setOf("packet", "packetaddr"))) {
            unsupported("packetaddr is not supported")
        }
    }
    ensureNoUnsupportedSecurityLayers()
    return when (type) {
        "http" -> toMihomoHttpProxyServer()
        "socks", "socks5" -> toMihomoSocksProxyServer()
        "ss", "shadowsocks" -> toMihomoShadowsocksProxyServer()
        "vmess" -> toMihomoVMessProxyServer()
        "vless" -> toMihomoVlessProxyServer()
        "trojan" -> toMihomoTrojanProxyServer()
        "hy2", "hysteria2" -> toMihomoHysteria2ProxyServer()
        "wg", "wireguard" -> toMihomoWireguardProxyServer()
        "masque" -> toMihomoMasqueProxyServer()
        else -> unsupported("unsupported proxy type")
    }.also { server ->
        val issues = server.validateBasic()
        if (issues.isNotEmpty()) {
            unsupported("validation failed: ${issues.joinToString { it.error.name }}")
        }
    }
}

private fun Any?.mihomoProxyConfigs(): List<MihomoYamlMap> {
    val rootMap = asStringMap()
    if (rootMap != null) {
        val proxies = rootMap.list("proxies")
        if (proxies != null) {
            return proxies.mapNotNull { item -> item.asStringMap() }
        }
        if (!rootMap.string("type").isNullOrBlank()) {
            return listOf(rootMap)
        }
    }
    return asList().orEmpty().mapNotNull { item -> item.asStringMap() }
}

private suspend fun MihomoYamlMap.importProvider(
    name: String,
    context: ProxyServerImportContext,
): MihomoImportResult {
    val type = string("type")?.lowercase()
    if (type != "inline" && type != "http") return MihomoImportResult.Empty
    val provider = MihomoProxyProvider(
        name = name,
        url = string("url"),
        payload = list("payload").orEmpty().mapNotNull { it.asStringMap() },
        options = MihomoProviderOptions.from(this),
        headers = if (type == "http") mihomoProviderHeaders() else emptyMap(),
    )
    return if (type == "inline") provider.importPayload(context) else provider.importHttpProvider(context)
}

private suspend fun MihomoProxyProvider.importHttpProvider(
    context: ProxyServerImportContext,
): MihomoImportResult {
    val providerUrl = url.normalizedProviderUrlOrNull()
    if (providerUrl == null) {
        AndroidAppLogger.warn(LogTag, "Skipped mihomo proxy-provider name=$name reason=invalid provider URL")
        return importPayload(context)
    }
    if (providerUrl in context.fetchedProviderUrls) {
        AndroidAppLogger.warn(LogTag, "Skipped mihomo proxy-provider name=$name reason=recursive provider URL")
        return importPayload(context)
    }
    val fetcher = context.providerUrlFetcher
    if (fetcher == null) {
        AndroidAppLogger.warn(LogTag, "Skipped mihomo proxy-provider name=$name reason=provider URL fetcher unavailable")
        return importPayload(context)
    }
    val result = runCatching {
        val text = fetcher.fetch(ProxyServerProviderRequest(providerUrl, headers))
        parseProxyServersFromMihomoProviderText(
            text = text,
            parentContext = context.copy(mihomoProviderOptions = listOf(options) + context.mihomoProviderOptions),
            providerUrl = providerUrl,
        )
    }.onFailure { error ->
        if (error is CancellationException) throw error
        AndroidAppLogger.warn(
            LogTag,
            "Failed to fetch mihomo proxy-provider name=$name urlHost=${providerUrl.toLogHost()} " +
                "(${error.javaClass.simpleName})",
        )
    }.getOrNull()
    return if (result != null && result.servers.isNotEmpty()) {
        MihomoImportResult(
            urlCount = 1 + result.urlCount,
            servers = result.servers,
        )
    } else {
        importPayload(context)
    }
}

private fun MihomoProxyProvider.importPayload(context: ProxyServerImportContext): MihomoImportResult =
    payload.importMihomoNodes(context.source, listOf(options) + context.mihomoProviderOptions)

private fun String?.normalizedProviderUrlOrNull(): String? {
    val value = this?.trim().orEmpty()
    if (value.isBlank()) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return uri.toString()
}

private fun skippedMessage(
    source: ProxyServerImportSource,
    index: Int,
    name: String,
    type: String,
    reason: String,
): String {
    return "Skipped mihomo YAML Proxy Server source=${source.logName} index=$index " +
        "type=${type.ifBlank { "<blank>" }} name=${name.ifBlank { "<blank>" }} reason=$reason"
}

private data class MihomoProxyProvider(
    val name: String,
    val url: String?,
    val payload: List<MihomoYamlMap>,
    val options: MihomoProviderOptions,
    val headers: Map<String, List<String>>,
)

private data class MihomoImportResult(
    val urlCount: Int,
    val servers: List<ProxyServer<*>>,
    val skippedCount: Int = 0,
) {
    companion object {
        val Empty = MihomoImportResult(
            urlCount = 0,
            servers = emptyList(),
        )
    }
}
