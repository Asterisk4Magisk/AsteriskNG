// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

@file:OptIn(ExperimentalScrollBarApi::class)

package features.proxy.server.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.modes.ProxyServerListSortDefault
import app.AppState
import app.ProxyServerState
import app.R
import app.collectProxyServerLatency
import app.navigation.Navigator
import app.navigation.Route
import data.AndroidAppStateStore
import features.proxy.server.model.supportsShareUrl
import features.proxy.server.model.usesXdrive
import features.proxy.server.validation.rememberProxyServerValidationMessageResolver
import features.proxy.server.usecase.ProxyServerCopyTextResult
import features.proxy.server.usecase.ProxyServerCopyTextType
import features.proxy.server.usecase.proxyServerCopyText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import ui.clipboard.setPlainText
import ui.components.rememberReorderPreview
import ui.components.reorderByIds
import ui.components.longPressReorderDragHandle
import ui.components.rememberAsteriskReorderableLazyGridState
import ui.components.rememberReorderableScrollThresholdPadding
import ui.feedback.AndroidToastTipNotifier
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
    dragScrollThresholdBottomPadding: Dp,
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
    var qrCodeDialogState by remember { mutableStateOf<ProxyServerQrCodeDialogState?>(null) }

    qrCodeDialogState?.let { state ->
        ProxyServerQrCodeDialog(
            title = state.title,
            text = state.text,
            onDismissRequest = { qrCodeDialogState = null },
        )
    }

    HorizontalPager(
        state = groupPagerState,
        overscrollEffect = if (navigator != null) rememberOverscrollEffect() else null,
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.Top,
    ) {
        val pageGroupId = groupState.groupTabs.getOrNull(it)?.id ?: groupState.selectedTabId
        val pageIsAllGroupsSelected = pageGroupId == AllProxyGroupId
        val keyword = searchValue.trim()
        val pageServers = servers.filterPageServers(
            pageGroupId = pageGroupId,
            pageIsAllGroupsSelected = pageIsAllGroupsSelected,
            visibleGroupIds = groupState.visibleGroupIds,
            keyword = keyword,
        ).sortedForProxyServerList(sort)
        val reorderEnabled = navigator != null && columns == 1 && sort == ProxyServerListSortDefault

        Box(Modifier.fillMaxSize()) {
            ProxyServerLazyGrid(
                pageServers = pageServers,
                servers = servers,
                selectedServerId = selectedServerId,
                columns = columns,
                reorderEnabled = reorderEnabled,
                pageIsAllGroupsSelected = pageIsAllGroupsSelected,
                pageGroupId = pageGroupId,
                unknownGroupName = unknownGroupName,
                itemTextFormatter = itemTextFormatter,
                groupState = groupState,
                topAppBarScrollBehavior = topAppBarScrollBehavior,
                listPadding = listPadding,
                dragScrollThresholdBottomPadding = dragScrollThresholdBottomPadding,
                contentPadding = contentPadding,
                stateStore = stateStore,
                updateAppState = updateAppState,
                navigator = navigator,
                clipboard = clipboard,
                context = context,
                tipNotifier = tipNotifier,
                scope = scope,
                messages = messages,
                resultKey = resultKey,
                onSelectedServerIdChange = onSelectedServerIdChange,
                testingServerIds = testingServerIds,
                onTestServer = onTestServer,
                onDeleteServer = onDeleteServer,
                onShowQrCode = { title, text ->
                    qrCodeDialogState = ProxyServerQrCodeDialogState(title, text)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ProxyServerLazyGrid(
    pageServers: List<ProxyServerState>,
    servers: List<ProxyServerState>,
    selectedServerId: Int,
    columns: Int,
    reorderEnabled: Boolean,
    pageIsAllGroupsSelected: Boolean,
    pageGroupId: Int,
    unknownGroupName: String,
    itemTextFormatter: ProxyServerListItemTextFormatter,
    groupState: ProxyServerListGroups,
    topAppBarScrollBehavior: ScrollBehavior,
    listPadding: PaddingValues,
    dragScrollThresholdBottomPadding: Dp,
    contentPadding: PaddingValues,
    stateStore: AndroidAppStateStore,
    updateAppState: ((AppState) -> AppState) -> Unit,
    navigator: Navigator?,
    clipboard: Clipboard,
    context: android.content.Context,
    tipNotifier: AndroidToastTipNotifier,
    scope: CoroutineScope,
    messages: ProxyServerListMessages,
    resultKey: String,
    onSelectedServerIdChange: (Int) -> Unit,
    testingServerIds: Set<Int>,
    onTestServer: (ProxyServerState) -> Unit,
    onDeleteServer: (ProxyServerState) -> Unit,
    onShowQrCode: (title: String, text: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    val layoutDirection = LocalLayoutDirection.current
    val compact = columns > 1
    val gridHorizontalExtra = if (compact) ProxyServerListGridSpacing else 0.dp
    val gridItemSpacing = if (compact) ProxyServerListGridSpacing else 0.dp
    val gridContentPadding = PaddingValues(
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
    val reorderableLazyGridState = rememberAsteriskReorderableLazyGridState(
        lazyGridState = gridState,
        itemCount = pageServers.size,
        scrollThresholdPadding = rememberReorderableScrollThresholdPadding(
            bottom = dragScrollThresholdBottomPadding,
        ),
        onMove = preview.onMove,
    )

    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier
                .padding(top = listPadding.calculateTopPadding())
                .pageScrollModifiers(topAppBarScrollBehavior),
            contentPadding = gridContentPadding,
            verticalArrangement = Arrangement.spacedBy(gridItemSpacing),
            horizontalArrangement = Arrangement.spacedBy(gridItemSpacing),
        ) {
            if (pageServers.isEmpty()) {
                item(
                    key = "proxy_empty",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "empty",
                ) {
                    ProxyServerListEmptyState(text = stringResource(R.string.common_empty))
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
                    if (navigator == null) {
                        ProxyServerCompactCard(
                            displayText = itemTextFormatter.displayOf(server, servers),
                            latencyText = server.latency.trim(),
                            testing = server.latency.isBlank() && server.id in testingServerIds,
                            selected = selectedServerId == server.id,
                            onSelect = { onSelectedServerIdChange(server.id) },
                            onTest = { onTestServer(server) },
                            modifier = animation,
                        )
                        return@items
                    }
                    ReorderableItem(
                        state = reorderableLazyGridState.reorderableState,
                        key = server.id,
                        enabled = reorderEnabled,
                        modifier = Modifier.fillMaxWidth(),
                        animateItemModifier = animation,
                    ) { isDragging ->
                        ProxyServerListItem(
                            server = server,
                            servers = servers,
                            selectedServerId = selectedServerId,
                            pageIsAllGroupsSelected = pageIsAllGroupsSelected,
                            pageGroupId = pageGroupId,
                            unknownGroupName = unknownGroupName,
                            itemTextFormatter = itemTextFormatter,
                            groupState = groupState,
                            stateStore = stateStore,
                            navigator = navigator,
                            clipboard = clipboard,
                            context = context,
                            tipNotifier = tipNotifier,
                            scope = scope,
                            messages = messages,
                            resultKey = resultKey,
                            onSelectedServerIdChange = onSelectedServerIdChange,
                            onDeleteServer = onDeleteServer,
                            onShowQrCode = onShowQrCode,
                            compact = compact,
                            isDragging = isDragging && reorderEnabled,
                            dragModifier = Modifier.longPressReorderDragHandle(
                                scope = this,
                                enabled = reorderEnabled && pageServers.size > 1,
                                state = reorderableLazyGridState,
                                onDragStarted = preview.onDragStarted,
                                onDragStopped = preview.onDragStopped,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(gridState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            trackPadding = contentPadding,
        )
    }
}

@Composable
private fun ProxyServerListItem(
    server: ProxyServerState,
    servers: List<ProxyServerState>,
    selectedServerId: Int,
    pageIsAllGroupsSelected: Boolean,
    pageGroupId: Int,
    unknownGroupName: String,
    itemTextFormatter: ProxyServerListItemTextFormatter,
    groupState: ProxyServerListGroups,
    stateStore: AndroidAppStateStore,
    navigator: Navigator,
    clipboard: Clipboard,
    context: android.content.Context,
    tipNotifier: AndroidToastTipNotifier,
    scope: CoroutineScope,
    messages: ProxyServerListMessages,
    resultKey: String,
    onSelectedServerIdChange: (Int) -> Unit,
    onDeleteServer: (ProxyServerState) -> Unit,
    onShowQrCode: (title: String, text: String) -> Unit,
    compact: Boolean,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
    dragModifier: Modifier,
) {
    val latency = stateStore.collectProxyServerLatency(
        serverId = server.id,
        initialLatency = server.latency,
    ).value
    val validationMessageOf = rememberProxyServerValidationMessageResolver()
    val displayText = itemTextFormatter.displayOf(server, servers)
    val node = server.server
    val copyActions = if (node.supportsShareUrl()) {
        listOf(
            ProxyServerListCopyAction.QrCode,
            ProxyServerListCopyAction.Url,
            ProxyServerListCopyAction.FullJson,
        )
    } else {
        listOf(ProxyServerListCopyAction.FullJson)
    }

    ProxyServerListItemCard(
        latency = latency,
        displayText = displayText,
        selected = selectedServerId == server.id,
        modifier = modifier,
        groupName = if (pageIsAllGroupsSelected) {
            groupState.groupNames[server.groupId] ?: unknownGroupName
        } else {
            null
        },
        compact = compact,
        isDragging = isDragging,
        dragModifier = dragModifier,
        onSelect = { onSelectedServerIdChange(server.id) },
        copyActions = copyActions,
        onCopyAction = { action ->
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
                            onShowQrCode(displayText.title, result.text)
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
        },
        onEdit = {
            navigator.navigateForResult(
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
        onDelete = {
            onDeleteServer(server)
        },
    )
}

private data class ProxyServerQrCodeDialogState(
    val title: String,
    val text: String,
)

private fun List<ProxyServerState>.filterPageServers(
    pageGroupId: Int,
    pageIsAllGroupsSelected: Boolean,
    visibleGroupIds: Set<Int>,
    keyword: String,
): List<ProxyServerState> {
    return filter { server ->
        val groupMatches = if (pageIsAllGroupsSelected) {
            server.groupId in visibleGroupIds
        } else {
            server.groupId == pageGroupId
        }
        groupMatches && (
            keyword.isEmpty() ||
                server.server.getInfo().remarks.contains(keyword, ignoreCase = true)
            )
    }
}

private val ProxyServerListGridSpacing = 12.dp
