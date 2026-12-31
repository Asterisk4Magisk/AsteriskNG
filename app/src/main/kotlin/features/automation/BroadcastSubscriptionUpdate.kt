// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.automation

import app.AsteriskApplication
import app.R
import features.subscription.usecase.toSubscriptionFetchOptions
import features.subscription.usecase.updateSubscriptions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun AsteriskApplication.updateBroadcastSubscriptions(progress: BroadcastUpdateProgress): Boolean {
    val ids = stateStore.state.value.subscriptionGroups.filter { it.url.isNotBlank() }.map { it.id }
    var failures = 0
    for (id in ids) {
        currentCoroutineContext().ensureActive()
        if (progress.completed(id.toString())) continue
        val group = stateStore.state.value.subscriptionGroups.firstOrNull { it.id == id } ?: continue
        if (group.url.isBlank()) continue
        val result = updateSubscriptions(
            logFailures = false, // The worker reports the entire broadcast once.
            groups = listOf(group),
            subscriptionFetcher = subscriptionFetcher,
            fetchOptions = { stateStore.state.value.toSubscriptionFetchOptions(it) },
        )
        currentCoroutineContext().ensureActive()
        result.applyUpdates(getString(R.string.subscription_group_name_duplicate), stateStore::update)
        stateStore.awaitPersistence()
        progress.record(id.toString(), result.failures.isEmpty())
        failures += result.failures.size
    }
    return failures == 0 && progress.succeeded()
}
