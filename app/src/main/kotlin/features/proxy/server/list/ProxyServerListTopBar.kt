// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.AppServices
import app.AppState
import app.ProxyServerListState
import app.ProxyServerState
import app.R
import app.navigation.Navigator
import data.AndroidAppStateStore
import engine.proxy.latency.ProxyServerLatencyTestMode
import kotlinx.coroutines.CoroutineScope
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import ui.components.DeleteConfirmationDialog
import ui.components.PageSearchBar
import ui.components.PageTabs
import ui.feedback.AndroidToastTipNotifier
import ui.layout.AdaptiveTopAppBar
import ui.layout.PageGap
import ui.layout.pageReadableWidth

@Composable
internal fun ProxyServerListTopBar(
    contentWidth: Dp,
    isWideScreen: Boolean,
    scrollBehavior: ScrollBehavior,
    searchValue: String,
    onSearchValueChange: (String) -> Unit,
    groupState: ProxyServerListGroups,
    selectedServer: ProxyServerState?,
    proxyListState: ProxyServerListState,
    stateStore: AndroidAppStateStore,
    updateAppState: ((AppState) -> AppState) -> Unit,
    navigator: Navigator?,
    services: AppServices?,
    topBarPadding: PaddingValues,
    extraActions: @Composable () -> Unit,
    clipboard: Clipboard,
    tipNotifier: AndroidToastTipNotifier,
    scope: CoroutineScope,
    backgroundScope: CoroutineScope,
    messages: ProxyServerListMessages,
    resultKey: String,
    serviceOperationInProgress: Boolean,
    runProxyServiceOperation: (suspend () -> Unit) -> Unit,
    onSelectedGroupIdChange: (Int) -> Unit,
    onTestProxyServerLatency: (List<ProxyServerState>, ProxyServerLatencyTestMode, String, Boolean) -> Unit,
) {
    var pendingDeletionAction by remember { mutableStateOf<ProxyServerListToolAction?>(null) }

    fun executeToolAction(action: ProxyServerListToolAction) {
        handleProxyServerListToolAction(
            action = action,
            groupState = groupState,
            selectedServer = selectedServer,
            proxyListState = proxyListState,
            stateStore = stateStore,
            updateAppState = updateAppState,
            services = services,
            clipboard = clipboard,
            tipNotifier = tipNotifier,
            scope = scope,
            backgroundScope = backgroundScope,
            messages = messages,
            serviceOperationInProgress = serviceOperationInProgress,
            runProxyServiceOperation = runProxyServiceOperation,
            onTestProxyServerLatency = onTestProxyServerLatency,
        )
    }

    fun requestToolAction(action: ProxyServerListToolAction) {
        if (action.isDeletion && proxyListState.enableDeletionConfirmation) {
            pendingDeletionAction = action
        } else {
            executeToolAction(action)
        }
    }

    AdaptiveTopAppBar(
        title = stringResource(R.string.proxy_server_list_title),
        isWideScreen = isWideScreen || navigator == null,
        scrollBehavior = scrollBehavior,
        modifier = Modifier.padding(topBarPadding),
        actions = {
            extraActions()
            if (navigator != null && services != null) ProxyServerListAddMenu { action ->
                handleProxyServerListAddAction(
                    action = action,
                    groupState = groupState,
                    proxyListState = proxyListState,
                    stateStore = stateStore,
                    updateAppState = updateAppState,
                    navigator = navigator,
                    qrScanner = services.qrScanner,
                    proxyServerImportFileUseCase = services.proxyServerImportFileUseCase,
                    subscriptionFetcher = services.subscriptionFetcher,
                    clipboard = clipboard,
                    tipNotifier = tipNotifier,
                    scope = scope,
                    backgroundScope = backgroundScope,
                    messages = messages,
                    resultKey = resultKey,
                )
            }
            ProxyServerListToolsMenu(
                layout = proxyListState.proxyServerListLayout,
                sort = proxyListState.proxyServerListSort,
                selectionOnly = navigator == null,
            ) { action -> requestToolAction(action) }
        },
        bottomContent = {
            Column(Modifier.pageReadableWidth(maxWidth = contentWidth)) {
                PageSearchBar(
                    searchValue = searchValue,
                    onSearchValueChange = onSearchValueChange,
                    label = stringResource(R.string.proxy_server_list_search_label),
                )
                if (groupState.showGroupTabs) {
                    PageTabs(
                        tabs = groupState.groupTabs.map { "${it.name} (${it.serverCount})" },
                        selectedIndex = groupState.selectedTabIndex,
                        onSelect = { onSelectedGroupIdChange(groupState.groupTabs[it].id) },
                        modifier = Modifier.padding(bottom = PageGap),
                    )
                }
            }
        },
    )

    pendingDeletionAction?.let { action ->
        DeleteConfirmationDialog(
            show = true,
            title = androidx.compose.ui.res.stringResource(action.deletionConfirmationTitleResId),
            onDismissRequest = { pendingDeletionAction = null },
            onConfirm = {
                pendingDeletionAction = null
                executeToolAction(action)
            },
        )
    }
}

private val ProxyServerListToolAction.isDeletion: Boolean
    get() = when (this) {
        ProxyServerListToolAction.DeleteDuplicateServers,
        ProxyServerListToolAction.DeleteInvalidServers,
        ProxyServerListToolAction.DeleteAllServers,
        -> true

        else -> false
    }

private val ProxyServerListToolAction.deletionConfirmationTitleResId: Int
    get() = when (this) {
        ProxyServerListToolAction.DeleteDuplicateServers -> R.string.proxy_server_list_delete_duplicates
        ProxyServerListToolAction.DeleteInvalidServers -> R.string.proxy_server_list_delete_invalid
        ProxyServerListToolAction.DeleteAllServers -> R.string.proxy_server_list_delete_all
        else -> error("Deletion confirmation is only available for deletion actions")
    }
