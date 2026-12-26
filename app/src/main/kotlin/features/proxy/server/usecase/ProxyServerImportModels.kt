// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import engine.xray.CertificateEndpoint
import features.proxy.server.model.ProxyServer
import features.proxy.server.usecase.importer.MihomoProviderOptions
import features.proxy.server.usecase.importer.TlsPinBatch

internal data class ProxyServerImportResult(
    val urlCount: Int,
    val servers: List<ProxyServer<*>>,
    val skippedInsecureCount: Int = 0,
)

internal enum class ProxyServerImportSource(
    val logName: String,
    val decodeBase64: Boolean,
) {
    Clipboard(logName = "clipboard", decodeBase64 = false),
    File(logName = "file", decodeBase64 = true),
    QrCode(logName = "qr_code", decodeBase64 = false),
    SubscriptionUrl(logName = "subscription_url", decodeBase64 = true),
    MihomoProxyProviderUrl(logName = "mihomo_proxy_provider_url", decodeBase64 = true),
}

internal data class ProxyServerProviderRequest(
    val url: String,
    val headers: Map<String, List<String>> = emptyMap(),
)

internal fun interface ProxyServerProviderUrlFetcher {
    suspend fun fetch(request: ProxyServerProviderRequest): String
}

internal data class ProxyServerImportContext(
    val source: ProxyServerImportSource,
    val tlsPins: TlsPinBatch,
    val providerUrlFetcher: ProxyServerProviderUrlFetcher? = null,
    val providerDepth: Int = 0,
    val fetchedProviderUrls: Set<String> = emptySet(),
    val mihomoProviderOptions: List<MihomoProviderOptions> = emptyList(),
)

internal fun interface TlsCertificatePinResolver {
    suspend fun resolve(endpoint: CertificateEndpoint, timeoutMs: Long): String?
}

internal typealias ProxyServerPayloadParser = suspend (String, ProxyServerImportContext) -> ProxyServerImportResult

internal val EmptyProxyServerImportResult = ProxyServerImportResult(
    urlCount = 0,
    servers = emptyList(),
)
