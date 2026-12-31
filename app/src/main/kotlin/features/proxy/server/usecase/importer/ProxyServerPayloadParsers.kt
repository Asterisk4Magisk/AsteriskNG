// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.usecase.EmptyProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import utils.decodeFlexibleBase64StringOrNull

private const val MaxMihomoProviderDepth = 2

private fun String.importPayloads(source: ProxyServerImportSource): List<String> {
    return if (source.decodeBase64) {
        listOfNotNull(trimStart(ImportByteOrderMark).decodeFlexibleBase64StringOrNull(), this).distinct()
    } else {
        listOf(this)
    }
}

internal const val ImportByteOrderMark = '\uFEFF'

internal suspend fun parseProxyServersFromPayloads(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult {
    for (payload in text.importPayloads(context.source)) {
        // Recognized but invalid entries must not fall through to a different parser.
        return parseWireguardConfig(payload, context)
            ?: parseProxyServersFromJsonConfig(payload, context)
            ?: parseProxyServersFromMihomoYamlConfig(payload, context)
            ?: parseProxyServersFromUrls(payload, context)
            ?: continue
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
    return parseProxyServersFromPayloads(text, context)
}
