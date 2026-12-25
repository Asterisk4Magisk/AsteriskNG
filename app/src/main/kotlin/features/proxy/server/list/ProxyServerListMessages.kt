// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.R

internal data class ProxyServerListMessages(
    val savedTemplate: String,
    val joinedTemplate: String,
    val deletedTemplate: String,
    val serviceRestarted: String,
    val noTestableServers: String,
    val latencyDoneTemplate: String,
    val realConnectionDoneTemplate: String,
    val subscriptionInstallExistingUrlTemplate: String,
    val subscriptionUpdateResultTemplate: String,
    val subscriptionUpdateResultWithFailedTemplate: String,
    val noSubscriptionUpdates: String,
    val subscriptionGroupNameDuplicateTemplate: String,
    val serviceStarted: String,
    val serviceStopped: String,
    val selectServerFirst: String,
    val latencyResultTemplate: String,
    val latencyFailed: String,
    val latencyHandshakeUnsupported: String,
    val importResultTemplate: String,
    val skippedInsecureTemplate: String,
    val copied: String,
    val shareSummaryTemplate: String,
    val xdriveNotice: String,
    val unsupported: String,
    val configInvalid: String,
    val duplicatesDeletedTemplate: String,
    val noDuplicates: String,
    val invalidServersDeletedTemplate: String,
    val noInvalidServers: String,
    val allServersDeletedTemplate: String,
    val noServersToDelete: String,
)

@Composable
internal fun proxyServerListMessages(): ProxyServerListMessages {
    return ProxyServerListMessages(
        savedTemplate = stringResource(R.string.proxy_server_list_saved),
        joinedTemplate = stringResource(R.string.proxy_server_list_joined),
        deletedTemplate = stringResource(R.string.proxy_server_list_deleted),
        serviceRestarted = stringResource(R.string.proxy_server_list_service_restarted),
        noTestableServers = stringResource(R.string.proxy_server_list_no_testable),
        latencyDoneTemplate = stringResource(R.string.proxy_server_list_latency_done),
        realConnectionDoneTemplate = stringResource(R.string.proxy_server_list_real_connection_done),
        subscriptionInstallExistingUrlTemplate = stringResource(R.string.subscription_install_existing_url),
        subscriptionUpdateResultTemplate = stringResource(R.string.proxy_server_list_subscription_update_result),
        subscriptionUpdateResultWithFailedTemplate =
            stringResource(R.string.proxy_server_list_subscription_update_result_with_failed),
        noSubscriptionUpdates = stringResource(R.string.proxy_server_list_no_subscription_updates),
        subscriptionGroupNameDuplicateTemplate = stringResource(R.string.subscription_group_name_duplicate),
        serviceStarted = stringResource(R.string.proxy_server_list_service_started),
        serviceStopped = stringResource(R.string.proxy_server_list_service_stopped),
        selectServerFirst = stringResource(R.string.proxy_server_list_select_first),
        latencyResultTemplate = stringResource(R.string.proxy_server_list_latency_result),
        latencyFailed = stringResource(R.string.common_failed),
        latencyHandshakeUnsupported = stringResource(R.string.proxy_server_list_latency_handshake_unsupported),
        importResultTemplate = stringResource(R.string.proxy_server_list_import_result),
        skippedInsecureTemplate = stringResource(R.string.proxy_server_list_skipped_insecure),
        copied = stringResource(R.string.common_copied),
        shareSummaryTemplate = stringResource(R.string.proxy_server_share_summary),
        xdriveNotice = stringResource(R.string.proxy_server_share_xdrive_notice),
        unsupported = stringResource(R.string.common_unsupported),
        configInvalid = stringResource(R.string.proxy_server_config_invalid),
        duplicatesDeletedTemplate = stringResource(R.string.proxy_server_list_duplicates_deleted),
        noDuplicates = stringResource(R.string.proxy_server_list_no_duplicates),
        invalidServersDeletedTemplate = stringResource(R.string.proxy_server_list_invalid_deleted),
        noInvalidServers = stringResource(R.string.proxy_server_list_no_invalid),
        allServersDeletedTemplate = stringResource(R.string.proxy_server_list_all_deleted),
        noServersToDelete = stringResource(R.string.proxy_server_list_no_servers_to_delete),
    )
}
