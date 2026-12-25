// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.subscription.usecase

import utils.toLogHost
import app.AppState
import app.SubscriptionGroupState
import engine.xray.configuredLocalProxy
import engine.xray.customXrayConfig
import engine.xray.usesCustomInbounds
import features.logs.AndroidAppLogger
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.ProxyServer
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.ProxyServerListSubscriptionFailure
import features.proxy.server.usecase.ProxyServerListSubscriptionUpdate
import features.proxy.server.usecase.ProxyServerListSubscriptionUpdateResult
import features.proxy.server.usecase.importProxyServersFromText
import features.proxy.server.usecase.subscriptionFetchIdentity
import features.subscription.compileSubscriptionAliasFilter
import features.subscription.runtime.AndroidSubscriptionFetchOptions
import features.subscription.runtime.AndroidSubscriptionResponse
import features.subscription.runtime.AndroidSubscriptionFetcher
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ui.text.formatTemplate
import kotlin.time.Clock

private const val LogTag = "SubscriptionUpdateUseCase"

private class EmptySubscriptionException(val skippedInsecureCount: Int, message: String) : IllegalArgumentException(message)

internal suspend fun updateSubscriptions(
    groups: List<SubscriptionGroupState>,
    subscriptionFetcher: AndroidSubscriptionFetcher,
    fetchOptions: (SubscriptionGroupState) -> AndroidSubscriptionFetchOptions,
): ProxyServerListSubscriptionUpdateResult = updateSubscriptions(
    groups = groups,
    fetchOptions = fetchOptions,
    fetchResponse = { url, userAgent, options ->
        subscriptionFetcher.fetchSubscription(url, userAgent, options)
    },
)

internal suspend fun updateSubscriptions(
    groups: List<SubscriptionGroupState>,
    fetchOptions: (SubscriptionGroupState) -> AndroidSubscriptionFetchOptions,
    fetchResponse: suspend (String, String, AndroidSubscriptionFetchOptions) -> AndroidSubscriptionResponse,
    coordinator: SubscriptionUpdateCoordinator = DefaultSubscriptionUpdateCoordinator,
): ProxyServerListSubscriptionUpdateResult = supervisorScope {
    val results = groups.map { group ->
        async {
            group to coordinator.withGroup(group.id) {
                updateSubscriptionGroup(
                    group = group,
                    fetchResponse = fetchResponse,
                    fetchOptions = fetchOptions(group),
                )
            }
        }
    }.awaitAll()
    val updates = results
        .mapNotNull { [_, result] -> result.getOrNull() }
    val failures = results.mapNotNull { [group, result] ->
        result.exceptionOrNull()?.let { error ->
            ProxyServerListSubscriptionFailure(groupId = group.id, error = error)
        }
    }
    ProxyServerListSubscriptionUpdateResult(
        updates = updates,
        failures = failures,
        updatedAtMillis = Clock.System.now().toEpochMilliseconds(),
    )
}

private suspend fun updateSubscriptionGroup(
    group: SubscriptionGroupState,
    fetchResponse: suspend (String, String, AndroidSubscriptionFetchOptions) -> AndroidSubscriptionResponse,
    fetchOptions: AndroidSubscriptionFetchOptions,
): Result<ProxyServerListSubscriptionUpdate> {
    return runCatching {
        val aliasFilter = group.aliasFilter.compileSubscriptionAliasFilter()
        val response = fetchResponse(group.url, group.userAgent, fetchOptions)
        val text = response.text
        val importResult = importProxyServersFromText(
            text = text,
            source = ProxyServerImportSource.SubscriptionUrl,
            providerUrlFetcher = { request ->
                fetchResponse(
                    request.url,
                    group.userAgent,
                    fetchOptions.forProvider(request.headers),
                ).text
            },
        )
        if (importResult.servers.isEmpty()) {
            throw EmptySubscriptionException(
                importResult.skippedInsecureCount,
                "Subscription update imported no proxy servers parsedProxyServerCount=${importResult.urlCount} " +
                    "skippedInsecureCount=${importResult.skippedInsecureCount} responseLength=${text.length}",
            )
        }
        ProxyServerListSubscriptionUpdate(
            groupId = group.id,
            sourceIdentity = group.subscriptionFetchIdentity(),
            urlCount = importResult.urlCount,
            servers = aliasFilter?.let(importResult.servers::filterSubscriptionAliases) ?: importResult.servers,
            remoteName = response.remoteName,
            skippedInsecureCount = importResult.skippedInsecureCount,
        )
    }.onFailure { error ->
        AndroidAppLogger.warn(
            LogTag,
            "Subscription update failed ${group.logIdentity()}",
            error,
        )
    }
}

private fun List<ProxyServer<*>>.filterSubscriptionAliases(filter: Regex): List<ProxyServer<*>> {
    val remaining = withIndex().filterNot { [_, server] -> filter.containsMatchIn(server.getInfo().remarks) }
    if (remaining.size == size) return this
    val remainingIndexes = remaining.mapTo(mutableSetOf()) { it.index }
    val usable = remaining.filter { [_, server] ->
        server !is ChainProxy || server.proxyServerIds.count { it >= 0 || -it - 1 in remainingIndexes } >= 2
    }
    val newIndexes = usable.mapIndexed { index, entry -> entry.index to index }.toMap()
    return usable.map { [_, server] ->
        if (server is ChainProxy) {
            // Imported chains refer to batch-local indexes encoded as negative IDs.
            server.copy(proxyServerIds = server.proxyServerIds.mapNotNull { id ->
                if (id >= 0) id else newIndexes[-id - 1]?.let { -it - 1 }
            })
        } else server
    }
}

internal class SubscriptionUpdateCoordinator {
    private val mutexes = ConcurrentHashMap<Int, Mutex>()

    suspend fun <T> withGroup(groupId: Int, block: suspend () -> T): T {
        return mutexes.computeIfAbsent(groupId) { Mutex() }.withLock { block() }
    }
}

private val DefaultSubscriptionUpdateCoordinator = SubscriptionUpdateCoordinator()

internal fun AppState.toSubscriptionFetchOptions(group: SubscriptionGroupState): AndroidSubscriptionFetchOptions {
    return AndroidSubscriptionFetchOptions(
        useRunningProxy = group.updateViaProxy,
        fallbackProxy = {
            val server = proxyServers.firstOrNull { it.id == selectedProxyServerId }
            val custom = server?.takeIf { it.usesCustomInbounds }?.customXrayConfig()
            configuredLocalProxy(custom)
        },
        requestHeaders = group.requestHeaders,
        ageSecretKey = group.ageSecretKey,
    )
}

internal fun subscriptionUpdateMessage(
    result: ProxyServerListSubscriptionUpdateResult,
    successTemplate: String,
    failedTemplate: String,
    skippedInsecureTemplate: String,
): String {
    val template = if (result.failedGroupCount > 0) failedTemplate else successTemplate
    val message = template.formatTemplate(
        "groupCount" to result.updatedGroupCount,
        "failedCount" to result.failedGroupCount,
        "serverCount" to result.importedServerCount,
    )
    val skipped = result.updates.sumOf { it.skippedInsecureCount } +
        result.failures.sumOf { (it.error as? EmptySubscriptionException)?.skippedInsecureCount ?: 0 }
    return if (skipped > 0) message + "\n" + skippedInsecureTemplate.formatTemplate("count" to skipped) else message
}

private fun SubscriptionGroupState.logIdentity(): String {
    return "groupId=$id groupName=${name.ifBlank { "<blank>" }} " +
        "urlHost=${url.toLogHost()} userAgent=${userAgent.ifBlank { "<blank>" }}"
}
