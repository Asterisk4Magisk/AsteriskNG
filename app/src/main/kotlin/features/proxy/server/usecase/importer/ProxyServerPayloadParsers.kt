// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.usecase.EmptyProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.ProxyServerPayloadParser
import utils.decodeFlexibleBase64StringOrNull

private const val MaxMihomoProviderDepth = 2

internal fun String.importPayloads(source: ProxyServerImportSource): List<String> {
    return if (source.decodeBase64) {
        listOfNotNull(trimStart(ImportByteOrderMark).decodeFlexibleBase64StringOrNull(), this).distinct()
    } else {
        listOf(this)
    }
}

internal const val ImportByteOrderMark = '\uFEFF'

internal suspend fun parseProxyServersFromPayloads(
    payloads: List<String>,
    context: ProxyServerImportContext,
): ProxyServerImportResult {
    for (payload in payloads) {
        for (parser in ProxyServerImportParsers) {
            val result = parser(payload, context)
            if (result.urlCount > 0) {
                return result
            }
        }
    }
    return EmptyProxyServerImportResult
}

internal suspend fun parseProxyServersFromMihomoProviderText(
    text: String,
    parentContext: ProxyServerImportContext,
    providerUrl: String,
): ProxyServerImportResult {
    if (parentContext.providerDepth >= MaxMihomoProviderDepth) {
        return EmptyProxyServerImportResult
    }
    val context = parentContext.copy(
        source = ProxyServerImportSource.MihomoProxyProviderUrl,
        providerDepth = parentContext.providerDepth + 1,
        fetchedProviderUrls = parentContext.fetchedProviderUrls + providerUrl,
    )
    return parseProxyServersFromPayloads(
        payloads = text.importPayloads(context.source),
        context = context,
    )
}

private val ProxyServerImportParsers: List<ProxyServerPayloadParser> = listOf(
    ::parseWireguardConfig,
    ::parseProxyServersFromJsonConfig,
    ::parseProxyServersFromMihomoYamlConfig,
    ::parseProxyServersFromUrls,
)
