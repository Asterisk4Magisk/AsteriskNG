// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.subscription.runtime

import engine.network.ProxyCredentials
import engine.proxy.LocalProxyOptions
import engine.proxy.availableLocalProxy

internal data class AndroidSubscriptionFetchOptions(
    val useRunningProxy: Boolean = false,
    val fallbackProxy: () -> LocalProxyOptions? = { null },
    val requestHeaders: Map<String, String>? = null,
    val ageSecretKey: String = "",
    val headers: Map<String, List<String>> = emptyMap(),
) {
    fun forProvider(headers: Map<String, List<String>>): AndroidSubscriptionFetchOptions =
        copy(requestHeaders = emptyMap(), headers = headers)
}

internal suspend fun AndroidSubscriptionFetchOptions.toProxy(): ProxyCredentials? {
    if (!useRunningProxy) return null
    return availableLocalProxy(fallbackProxy)
}
