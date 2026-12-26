// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import app.AppState
import app.ProxyServerState
import app.collectProxyServerLatency
import app.modes.ProxyServerListSortDefault
import app.navigation.Navigator
import app.navigation.Route
import data.AndroidAppStateStore
import features.proxy.server.model.supportsShareUrl
import features.proxy.server.model.usesXdrive
import features.proxy.server.usecase.ProxyServerCopyTextResult
import features.proxy.server.usecase.ProxyServerCopyTextType
import features.proxy.server.usecase.proxyServerCopyText
import features.proxy.server.validation.rememberProxyServerValidationMessageResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import ui.clipboard.setPlainText
import ui.components.longPressReorderDragHandle
import ui.components.rememberReorderPreview
import ui.components.reorderByIds
import ui.feedback.AndroidToastTipNotifier
import ui.layout.PageGap
import ui.layout.PageNotice
import ui.layout.PageScrollBar
import ui.layout.pageScrollModifiers

@Composable
internal fun ProxyServerListPager(
    groupPagerState: PagerState,
    groupState: ProxyServerListGroups,
    searchValue: String,
    servers: List<ProxyServerState>,
    selectedServerId: Int,
    columns: Int,
    sort: Int,
    unknownGroupName: String,
    itemTextFormatter: ProxyServerListItemTextFormatter,
    topAppBarScrollBehavior: ScrollBehavior,
    listPadding: PaddingValues,
    contentPadding: PaddingValues,
    stateStore: AndroidAppStateStore,
    updateAppState: ((AppState) -> AppState) -> Unit,
    navigator: Navigator?,
    clipboard: Clipboard,
    tipNotifier: AndroidToastTipNotifier,
    scope: CoroutineScope,
    messages: ProxyServerListMessages,
    resultKey: String,
    onSelectedServerIdChange: (Int) -> Unit,
    testingServerIds: Set<Int>,
    onTestServer: (ProxyServerState) -> Unit,
    onDeleteServer: (ProxyServerState) -> Unit,
) {
    val context = LocalContext.current
    val validationMessageOf = rememberProxyServerValidationMessageResolver()
    var qrCodeDialogState by remember { mutableStateOf<ProxyServerQrCodeDialogState?>(null) }

    qrCodeDialogState?.let { state ->
        ProxyServerQrCodeDialog(
            title = state.title,
            text = state.text,
            onDismissRequest = { qrCodeDialogState = null },
        )
    }

    fun copyServer(server: ProxyServerState, title: String, action: ProxyServerListCopyAction) {
        scope.launch {
            val basicIssues = server.server.validateBasic()
            if (basicIssues.isNotEmpty()) {
                tipNotifier.show(validationMessageOf(basicIssues.first()))
                return@launch
            }
            val copyTextType = when (action) {
                ProxyServerListCopyAction.QrCode,
                ProxyServerListCopyAction.Url -> ProxyServerCopyTextType.Url

                ProxyServerListCopyAction.FullJson -> ProxyServerCopyTextType.FullJson
            }
            when (
                val result = server.proxyServerCopyText(
                    context = context,
                    appState = stateStore.state.value,
                    type = copyTextType,
                )
            ) {
                is ProxyServerCopyTextResult.Success -> {
                    val partial = copyTextType == ProxyServerCopyTextType.Url && server.server.usesXdrive
                    if (action == ProxyServerListCopyAction.QrCode) {
                        if (partial) tipNotifier.show(messages.xdriveNotice)
                        qrCodeDialogState = ProxyServerQrCodeDialogState(title, result.text)
                    } else {
                        clipboard.setPlainText(result.text)
                        val message = if (partial) {
                            "${messages.copied}\n${messages.xdriveNotice}"
                        } else {
                            messages.copied
                        }
                        tipNotifier.show(message)
                    }
                }

                ProxyServerCopyTextResult.Unsupported -> {
                    tipNotifier.show(messages.unsupported)
                }

                ProxyServerCopyTextResult.InvalidConfig -> {
                    tipNotifier.show(messages.configInvalid)
                }
            }
        }
    }

    HorizontalPager(
        state = groupPagerState,
        overscrollEffect = if (navigator != null) rememberOverscrollEffect() else null,
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.Top,
    ) {
        val pageGroupId = groupState.groupTabs.getOrNull(it)?.id ?: groupState.selectedTabId
        val pageIsAllGroupsSelected = pageGroupId == AllProxyGroupId
        val pageServers = if (pageGroupId == groupState.selectedTabId) {
            groupState.currentFilteredServers
        } else {
            servers.forProxyGroup(pageGroupId, groupState.visibleGroupIds).matchingRemarks(searchValue)
        }.sortedForProxyServerList(sort)
        val reorderEnabled = navigator != null && columns == 1 && sort == ProxyServerListSortDefault

        ProxyServerLazyGrid(
            pageServers = pageServers,
            servers = servers,
            selectedServerId = selectedServerId,
            columns = columns,
            reorderEnabled = reorderEnabled,
            selectionOnly = navigator == null,
            groupName = { server ->
                if (pageIsAllGroupsSelected) groupState.groupNames[server.groupId] ?: unknownGroupName else null
            },
            itemTextFormatter = itemTextFormatter,
            topAppBarScrollBehavior = topAppBarScrollBehavior,
            listPadding = listPadding,
            contentPadding = contentPadding,
            stateStore = stateStore,
            updateAppState = updateAppState,
            onSelectedServerIdChange = onSelectedServerIdChange,
            testingServerIds = testingServerIds,
            onTestServer = onTestServer,
            onDeleteServer = onDeleteServer,
            onCopy = ::copyServer,
            onEdit = { server ->
                navigator?.navigateForResult(
                    route = Route.ProxyServerEditor(
                        ps = server.server,
                        serverId = server.id,
                        groupId = server.groupId,
                        returnGroupId = pageGroupId,
                        resultKey = resultKey,
                    ),
                    requestKey = resultKey,
                )
            },
        )
    }
}

@Composable
private fun ProxyServerLazyGrid(
    pageServers: List<ProxyServerState>,
    servers: List<ProxyServerState>,
    selectedServerId: Int,
    columns: Int,
    reorderEnabled: Boolean,
    selectionOnly: Boolean,
    groupName: (ProxyServerState) -> String?,
    itemTextFormatter: ProxyServerListItemTextFormatter,
    topAppBarScrollBehavior: ScrollBehavior,
    listPadding: PaddingValues,
    contentPadding: PaddingValues,
    stateStore: AndroidAppStateStore,
    updateAppState: ((AppState) -> AppState) -> Unit,
    onSelectedServerIdChange: (Int) -> Unit,
    testingServerIds: Set<Int>,
    onTestServer: (ProxyServerState) -> Unit,
    onDeleteServer: (ProxyServerState) -> Unit,
    onCopy: (ProxyServerState, String, ProxyServerListCopyAction) -> Unit,
    onEdit: (ProxyServerState) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val layoutDirection = LocalLayoutDirection.current
    val compact = columns > 1
    val gridHorizontalExtra = if (compact) PageGap else 0.dp
    val gridContentPadding = PaddingValues(
        top = listPadding.calculateTopPadding(),
        start = listPadding.calculateStartPadding(layoutDirection) + gridHorizontalExtra,
        end = listPadding.calculateEndPadding(layoutDirection) + gridHorizontalExtra,
        bottom = listPadding.calculateBottomPadding(),
    )
    val preview = rememberReorderPreview(pageServers, ProxyServerState::id, enabled = reorderEnabled) { ids ->
        updateAppState { state ->
            state.copy(proxyServers = state.proxyServers.reorderByIds(ids, ProxyServerState::id, allowSubset = true))
        }
        true
    }
    val reorderableLazyGridState = rememberReorderableLazyGridState(
        lazyGridState = gridState,
        scrollThresholdPadding = PaddingValues(
            top = listPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + PageGap,
        ),
    ) { from, to -> preview.onMove(from.index, to.index) }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.pageScrollModifiers(topAppBarScrollBehavior),
            contentPadding = gridContentPadding,
            verticalArrangement = if (pageServers.isEmpty()) Arrangement.Center else Arrangement.spacedBy(PageGap),
            horizontalArrangement = Arrangement.spacedBy(PageGap),
        ) {
            if (pageServers.isEmpty()) {
                item(
                    key = "proxy_empty",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "empty",
                ) {
                    PageNotice()
                }
            } else {
                items(
                    items = preview.items,
                    key = { server -> server.id },
                    contentType = { "proxy_server" },
                ) { server ->
                    val animation = Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = folmeSpring(damping = 0.9f, response = 0.38f),
                    )
                    val testing = server.latency.isBlank() && server.id in testingServerIds
                    val onTest = { onTestServer(server) }
                    val displayText = itemTextFormatter.displayOf(server, servers)
                    val selected = selectedServerId == server.id
                    val onSelect = { onSelectedServerIdChange(server.id) }
                    if (selectionOnly) {
                        ProxyServerCompactCard(
                            displayText = displayText,
                            latencyText = server.latency.trim(),
                            testing = testing,
                            selected = selected,
                            onSelect = onSelect,
                            onTest = onTest,
                            modifier = animation,
                        )
                        return@items
                    }
                    ReorderableItem(
                        state = reorderableLazyGridState,
                        key = server.id,
                        enabled = reorderEnabled,
                        modifier = Modifier.fillMaxWidth(),
                        animateItemModifier = animation,
                    ) { isDragging ->
                        val latency = stateStore.collectProxyServerLatency(
                            serverId = server.id,
                            initialLatency = server.latency,
                        ).value
                        ProxyServerListItemCard(
                            displayText = displayText,
                            latencyText = latency.trim(),
                            testing = testing,
                            onTest = onTest,
                            selected = selected,
                            onSelect = onSelect,
                            groupName = groupName(server),
                            copyActions = if (server.server.supportsShareUrl()) ShareActions else JsonOnlyActions,
                            onCopyAction = { onCopy(server, displayText.title, it) },
                            onEdit = { onEdit(server) },
                            onDelete = { onDeleteServer(server) },
                            compact = compact,
                            isDragging = isDragging && reorderEnabled,
                            modifier = Modifier.longPressReorderDragHandle(
                                scope = this,
                                enabled = reorderEnabled && pageServers.size > 1,
                                preview = preview,
                            ),
                        )
                    }
                }
            }
        }
        PageScrollBar(gridState, contentPadding, topAppBarScrollBehavior)
    }
}

private val ShareActions = listOf(
    ProxyServerListCopyAction.QrCode,
    ProxyServerListCopyAction.Url,
    ProxyServerListCopyAction.FullJson,
)
private val JsonOnlyActions = listOf(ProxyServerListCopyAction.FullJson)

private data class ProxyServerQrCodeDialogState(
    val title: String,
    val text: String,
)
