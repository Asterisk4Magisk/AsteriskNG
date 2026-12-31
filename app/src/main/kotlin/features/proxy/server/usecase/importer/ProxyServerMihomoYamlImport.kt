// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.logs.AndroidAppLogger
import features.proxy.server.model.ProxyServer
import features.proxy.server.usecase.MaxProxyServerImportBytes
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerProviderRequest
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.nodes.Tag
import org.snakeyaml.engine.v2.resolver.CoreScalarResolver
import org.snakeyaml.engine.v2.resolver.JsonScalarResolver
import org.snakeyaml.engine.v2.schema.JsonSchema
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
): ProxyServerImportResult? {
    val source = context.source
    val root = runCatching {
        Load(MihomoYamlImportLoadSettings).loadFromString(text.trimStart(ImportByteOrderMark))
    }.onFailure { error ->
        AndroidAppLogger.debug(LogTag) {
            "Mihomo YAML parse failed | source=${source.logName} error=${error.javaClass.simpleName}"
        }
    }.getOrNull() ?: return null
    val configs = root.mihomoProxyConfigs()
    val providers = root.asStringMap()?.map("proxy-providers").orEmpty()
    if (configs.isEmpty() && providers.isEmpty()) {
        return null
    }

    val direct = configs.importMihomoNodes(context.mihomoProviderOptions)
    val servers = direct.servers.toMutableList()
    var skippedCount = direct.skippedCount
    var importedConfigCount = direct.urlCount + providers.size
    for (raw in providers.values) {
        val provider = raw.asStringMap() ?: continue
        val result = try {
            provider.importProvider(context)
        } catch (_: UnsupportedMihomoProviderException) {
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
            "Mihomo YAML import skipped entries | source=${source.logName} imported=${servers.size} " +
                "skipped=$skippedCount total=$importedConfigCount",
        )
    }
    return ProxyServerImportResult(
        urlCount = importedConfigCount,
        servers = servers,
    )
}

private fun List<MihomoYamlMap>.importMihomoNodes(
    options: List<MihomoProviderOptions>,
): MihomoImportResult {
    if (isEmpty()) return MihomoImportResult.Empty
    val selected = options.fold(this) { nodes, option -> option.apply(nodes) }
    val servers = selected.mapNotNull { config ->
        val type = config.string("type")?.lowercase().orEmpty()
        runCatching { config.toMihomoProxyServer(type) }.getOrNull()
    }
    // Provider filters intentionally exclude nodes and do not count as failed imports.
    return MihomoImportResult(urlCount = size, servers = servers, skippedCount = selected.size - servers.size)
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

private suspend fun MihomoYamlMap.importProvider(context: ProxyServerImportContext): MihomoImportResult {
    val type = string("type")?.lowercase()
    if (type != "inline" && type != "http") return MihomoImportResult.Empty
    val payload = list("payload").orEmpty().mapNotNull { it.asStringMap() }
    val options = listOf(MihomoProviderOptions.from(this)) + context.mihomoProviderOptions
    fun importPayload() = payload.importMihomoNodes(options)
    if (type == "inline") return importPayload()

    val headers = mihomoProviderHeaders()
    val providerUrl = string("url").normalizedProviderUrlOrNull()
    if (providerUrl == null) {
        AndroidAppLogger.debug(LogTag, "Mihomo provider skipped | reason=invalid_url")
        return importPayload()
    }
    if (providerUrl in context.fetchedProviderUrls) {
        AndroidAppLogger.debug(LogTag, "Mihomo provider skipped | reason=recursive_url")
        return importPayload()
    }
    val fetcher = context.providerUrlFetcher
    if (fetcher == null) {
        AndroidAppLogger.debug(LogTag, "Mihomo provider skipped | reason=no_fetcher")
        return importPayload()
    }
    val result = runCatching {
        val text = fetcher.fetch(ProxyServerProviderRequest(providerUrl, headers))
        parseProxyServersFromMihomoProviderText(
            text = text,
            parentContext = context.copy(mihomoProviderOptions = options),
            providerUrl = providerUrl,
        )
    }.onFailure { error ->
        if (error is CancellationException) throw error
        AndroidAppLogger.debug(LogTag) { "Mihomo provider fetch failed | error=${error.javaClass.simpleName}" }
    }.getOrNull()
    return if (result != null && result.servers.isNotEmpty()) {
        MihomoImportResult(
            urlCount = 1 + result.urlCount,
            servers = result.servers,
        )
    } else {
        importPayload()
    }
}

private fun String?.normalizedProviderUrlOrNull(): String? {
    val value = this?.trim().orEmpty()
    if (value.isBlank()) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return uri.toString()
}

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
