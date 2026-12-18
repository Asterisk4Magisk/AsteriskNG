// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.resources

import app.AppState
import engine.network.ProxyCredentials
import engine.network.toPortOrNull
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyOptions
import engine.proxy.availableLocalProxy

internal fun AppState.resourceFileUpdateOptions(): ResourceFileUpdateOptions {
    return ResourceFileUpdateOptions(
        useRunningProxy = proxyRunning,
        fallbackProxyPort = localProxyPort.toPortOrNull(),
        fallbackProxyUsername = localProxyUsername.trim(),
        fallbackProxyPassword = localProxyPassword,
    )
}

internal suspend fun ResourceFileUpdateOptions.resolveResourceProxy(): ProxyCredentials? {
    if (!useRunningProxy) return null
    return availableLocalProxy {
        fallbackProxyPort?.let { port ->
            LocalProxyOptions(LocalProxyLoopbackAddress, port, fallbackProxyUsername, fallbackProxyPassword)
        }
    }
}
