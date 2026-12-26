// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.AppState
import app.LocalAppServices
import app.LocalAppStateStore
import app.LocalNavigator
import app.LocalUpdateAppState
import app.ProxyServerState
import app.R
import app.collectProxyServerListState
import app.modes.ProxyServerListLayoutAuto
import app.modes.ProxyServerListLayoutDouble
import app.navigation.Navigator
import engine.proxy.AndroidProxyEngine
import engine.proxy.DenyVpnPermission
import engine.proxy.ProxyServiceResult
import engine.proxy.VpnPermissionRequester
import engine.proxy.latency.AndroidProxyLatencyTester
import engine.proxy.latency.ProxyServerLatencyTestMode
import features.proxy.server.usecase.restartProxyServiceAfterSelection
import features.proxy.server.usecase.runProxyServerLatencyTest
import features.proxy.server.usecase.withSavedProxyServer
import features.subscription.DefaultSubscriptionGroupId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import ui.components.DeleteConfirmationDialog
import ui.feedback.AndroidToastTipNotifier
import ui.layout.LocalAdaptiveWindow
import ui.layout.PageGap
import ui.layout.PageScaffold
import ui.layout.PageWidth
import ui.layout.SinglePaneWidth
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding
import ui.layout.pageReadableWidth
import ui.text.formatTemplate

@Composable
fun ProxyServerListPage(
    padding: PaddingValues,
) {
    val services = LocalAppServices.current
    ProxyServerListContent(
        padding = padding,
        appScope = services.appScope,
        proxyEngine = services.proxyEngine,
        proxyLatencyTester = services.proxyLatencyTester,
        tipNotifier = services.tipNotifier,
        requestVpnPermission = services.requestVpnPermission,
        navigator = LocalNavigator.current,
    )
}

@Composable
internal fun ProxyServerListContent(
    padding: PaddingValues,
    appScope: CoroutineScope,
    proxyEngine: AndroidProxyEngine,
    proxyLatencyTester: AndroidProxyLatencyTester,
    tipNotifier: AndroidToastTipNotifier,
    requestVpnPermission: VpnPermissionRequester = DenyVpnPermission,
    navigator: Navigator? = null,
    topBarPadding: PaddingValues = PaddingValues(0.dp),
    extraActions: @Composable () -> Unit = {},
) {
    val topAppBarScrollBehavior = MiuixScrollBehavior()
    val stateStore = LocalAppStateStore.current
    val proxyListState by stateStore.collectProxyServerListState()
    val updateAppState = LocalUpdateAppState.current
    val services = if (navigator != null) LocalAppServices.current else null
    val proxyServiceUseCase = services?.proxyServiceUseCase
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var searchValue by rememberSaveable { mutableStateOf("") }
    // Derive the initial selectedGroupId from the persisted selectedProxyServerId
    // so the tab starts on the correct group after process death. rememberSaveable
    // cannot survive process kill, so we compute the initial value from proxyListState
    // (synchronously loaded from persistent storage) instead of defaulting to
    // DefaultSubscriptionGroupId.
    val initialSelectedGroupId = remember {
        proxyListState.proxyServers
            .firstOrNull { it.id == proxyListState.selectedProxyServerId }
            ?.groupId
            ?: DefaultSubscriptionGroupId
    }
    var selectedGroupId by rememberSaveable { mutableIntStateOf(initialSelectedGroupId) }
    var serviceOperationInProgress by rememberSaveable { mutableStateOf(false) }
    var pendingProxyServerDeletion by remember { mutableStateOf<ProxyServerState?>(null) }
    val servers = proxyListState.proxyServers
    val selectedServerId = proxyListState.selectedProxyServerId
    val selectedServer = servers.firstOrNull { server -> server.id == selectedServerId }
    val proxyRunning = proxyListState.proxyRunning
    val allGroupName = stringResource(R.string.proxy_server_list_all)
    val defaultGroupName = stringResource(R.string.subscription_default_group)
    val unknownGroupName = stringResource(R.string.common_unknown_group)
    val messages = proxyServerListMessages()
    val listLayout = if (navigator == null) ProxyServerListLayoutDouble else proxyListState.proxyServerListLayout
    val preferredColumns = listLayout.resolvedProxyServerListColumns(LocalAdaptiveWindow.current.supportsWideContent)
    val testingServers = remember { mutableStateMapOf<Int, Job>() }

    fun runProxyServiceOperation(operation: suspend () -> Unit) {
        if (serviceOperationInProgress) return
        serviceOperationInProgress = true
        appScope.launch {
            try {
                operation()
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    serviceOperationInProgress = false
                }
            }
        }
    }

    // The main page can stay composed behind the sheet. Only the tapped list owns the restart.
    fun selectServer(serverId: Int) {
        var changed = false
        updateAppState { state ->
            if (state.selectedProxyServerId == serverId || state.proxyServers.none { it.id == serverId }) {
                state
            } else {
                changed = true
                state.copy(selectedProxyServerId = serverId)
            }
        }
        if (!changed) return
        restartProxyServiceAfterSelection(
            serverId = serverId,
            scope = appScope,
            stateStore = stateStore,
            tipNotifier = tipNotifier,
            proxyEngine = proxyEngine,
            requestVpnPermission = requestVpnPermission,
            updateAppState = updateAppState,
        )
    }

    fun testProxyServerLatency(
        targetServers: List<ProxyServerState>,
        mode: ProxyServerLatencyTestMode,
        doneTemplate: String,
        showSingleResult: Boolean = false,
    ) {
        val test = runProxyServerLatencyTest(
            targetServers = targetServers,
            mode = mode,
            doneTemplate = doneTemplate,
            showSingleResult = showSingleResult,
            scope = appScope,
            stateStore = stateStore,
            updateAppState = updateAppState,
            proxyLatencyTester = proxyLatencyTester,
            tipNotifier = tipNotifier,
            noTestableServersMessage = messages.noTestableServers,
            latencyResultTemplate = messages.latencyResultTemplate,
            latencyFailedMessage = messages.latencyFailed,
            latencyUnsupportedMessage = messages.latencyHandshakeUnsupported,
        )
        targetServers.forEach { testingServers[it.id] = test }
        scope.launch {
            test.join()
            targetServers.forEach { server ->
                if (testingServers[server.id] === test) testingServers.remove(server.id)
            }
        }
    }

    fun testServer(server: ProxyServerState) {
        if (testingServers[server.id]?.isActive == true) return
        testProxyServerLatency(
            targetServers = listOf(server),
            mode = ProxyServerLatencyTestMode.RealConnection,
            doneTemplate = messages.realConnectionDoneTemplate,
            showSingleResult = true,
        )
    }

    fun deleteProxyServer(server: ProxyServerState) {
        if (serviceOperationInProgress || proxyServiceUseCase == null) return
        val remarks = server.server.getInfo().remarks

        fun removeServer(stopResult: ProxyServiceResult.Success? = null): Boolean {
            var deleted = false
            updateAppState { state ->
                val nextServers = state.proxyServers.filterNot { it.id == server.id }
                if (nextServers.size == state.proxyServers.size) {
                    stopResult?.let { result ->
                        state.copy(
                            proxyRunning = result.proxyRunning,
                            localProxyPort = result.appState?.localProxyPort ?: state.localProxyPort,
                        )
                    } ?: state
                } else {
                    deleted = true
                    val selectedProxyServerId = if (state.selectedProxyServerId == server.id) {
                        nextServers.firstOrNull()?.id ?: state.selectedProxyServerId
                    } else {
                        state.selectedProxyServerId
                    }
                    state.copy(
                        proxyServers = nextServers,
                        selectedProxyServerId = selectedProxyServerId,
                        proxyRunning = stopResult?.proxyRunning ?: state.proxyRunning,
                        localProxyPort = stopResult?.appState?.localProxyPort ?: state.localProxyPort,
                    )
                }
            }
            return deleted
        }

        val stateSnapshot = stateStore.state.value
        if (stateSnapshot.selectedProxyServerId != server.id || !stateSnapshot.proxyRunning) {
            if (removeServer()) {
                appScope.launch {
                    tipNotifier.show(messages.deletedTemplate.formatTemplate("name" to remarks))
                }
            }
            return
        }

        runProxyServiceOperation {
            when (val stopResult = proxyServiceUseCase.stop(stateStore.state.value.runMode)) {
                is ProxyServiceResult.Success -> {
                    if (removeServer(stopResult)) {
                        tipNotifier.show(messages.deletedTemplate.formatTemplate("name" to remarks))
                    }
                }

                ProxyServiceResult.MissingServer -> {
                    tipNotifier.show(messages.selectServerFirst)
                }

                is ProxyServiceResult.Failed -> {
                    updateAppState { state -> state.copy(proxyRunning = false) }
                    tipNotifier.showError(stopResult.error, messages.serviceStopped)
                }
            }
        }
    }

    fun requestProxyServerDeletion(server: ProxyServerState) {
        if (proxyListState.enableDeletionConfirmation) {
            pendingProxyServerDeletion = server
        } else {
            deleteProxyServer(server)
        }
    }

    if (navigator != null) ProxyServerEditResultHandler(
        navigator = navigator,
        messages = messages,
        updateAppState = updateAppState,
        tipNotifier = tipNotifier,
        onSelectedGroupIdChange = { selectedGroupId = it },
    )

    val groupState = proxyServerListGroups(
        state = proxyListState,
        selectedGroupId = selectedGroupId,
        searchValue = searchValue,
        allGroupName = allGroupName,
        defaultGroupName = defaultGroupName,
    )
    val itemTextFormatter = rememberProxyServerListItemTextFormatter(
        groupNames = groupState.groupNames,
        unknownGroupName = unknownGroupName,
    )
    val groupTabIds = groupState.groupTabs.map { group -> group.id }
    val groupPagerState = key(groupTabIds) {
        rememberPagerState(
            initialPage = groupState.selectedTabIndex,
            pageCount = { groupTabIds.size.coerceAtLeast(1) },
        )
    }
    LaunchedEffect(groupTabIds) {
        val lastIndex = groupTabIds.lastIndex
        if (lastIndex >= 0 && groupPagerState.currentPage > lastIndex) {
            groupPagerState.scrollToPage(lastIndex)
        }
    }

    LaunchedEffect(groupState.selectedTabIndex, groupTabIds) {
        if (
            groupTabIds.isNotEmpty() &&
            !groupPagerState.isScrollInProgress &&
            groupPagerState.currentPage != groupState.selectedTabIndex
        ) {
            groupPagerState.animateScrollToPage(groupState.selectedTabIndex)
        }
    }

    LaunchedEffect(groupPagerState, groupTabIds) {
        snapshotFlow { groupPagerState.targetPage }
            .collect { page ->
                groupState.groupTabs.getOrNull(page)?.let { group ->
                    if (selectedGroupId != group.id) {
                        selectedGroupId = group.id
                    }
                }
            }
    }

    val pageWidth = if (preferredColumns == 1) SinglePaneWidth else PageWidth
    PageScaffold(
        floatingToolbar = {
            if (proxyServiceUseCase != null) {
                val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Box(Modifier.pageReadableWidth(maxWidth = pageWidth), contentAlignment = Alignment.BottomEnd) {
                    ProxyServerListFloatingToolbar(
                        running = proxyRunning,
                        serviceOperationInProgress = serviceOperationInProgress,
                        bottomPadding = (padding.calculateBottomPadding() - systemBottom).coerceAtLeast(0.dp),
                        onToggleRunning = {
                            runProxyServiceOperation {
                                val snapshot = stateStore.state.value
                                when (
                                    val result = proxyServiceUseCase.toggle(
                                        state = snapshot,
                                        selectedServer = selectedServer,
                                    )
                                ) {
                                    is ProxyServiceResult.Success -> {
                                        updateAppState { state ->
                                            state.copy(
                                                proxyRunning = result.proxyRunning,
                                                localProxyPort = result.appState?.localProxyPort ?: state.localProxyPort,
                                            )
                                        }
                                        tipNotifier.show(
                                            if (result.proxyRunning) messages.serviceStarted else messages.serviceStopped,
                                        )
                                    }

                                    ProxyServiceResult.MissingServer -> {
                                        tipNotifier.show(messages.selectServerFirst)
                                    }

                                    is ProxyServiceResult.Failed -> {
                                        updateAppState { state -> state.copy(proxyRunning = false) }
                                        if (result.stopping) {
                                            tipNotifier.showError(result.error, messages.serviceStopped)
                                        } else {
                                            tipNotifier.showStartFailure(result.error, snapshot.runMode)
                                        }
                                    }
                                }
                            }
                        },
                        onRealConnectionTest = {
                            if (selectedServer == null) {
                                scope.launch { tipNotifier.show(messages.selectServerFirst) }
                            } else {
                                testServer(selectedServer)
                            }
                        },
                    )
                }
            }
        },
        topBar = {
            ProxyServerListTopBar(
                contentWidth = pageWidth,
                scrollBehavior = topAppBarScrollBehavior,
                searchValue = searchValue,
                onSearchValueChange = { searchValue = it },
                groupState = groupState,
                selectedServer = selectedServer,
                proxyListState = proxyListState,
                stateStore = stateStore,
                updateAppState = updateAppState,
                navigator = navigator,
                services = services,
                topBarPadding = topBarPadding,
                extraActions = extraActions,
                clipboard = clipboard,
                tipNotifier = tipNotifier,
                scope = scope,
                backgroundScope = appScope,
                messages = messages,
                serviceOperationInProgress = serviceOperationInProgress,
                runProxyServiceOperation = ::runProxyServiceOperation,
                onSelectedGroupIdChange = { selectedGroupId = it },
                onTestProxyServerLatency = ::testProxyServerLatency,
            )
        },
    ) { innerPadding ->
        val contentPadding = pageContentPaddingWithCutout(innerPadding, padding)
        val listPadding = pageListPadding(
            contentPadding = contentPadding,
            bottomExtra = if (proxyServiceUseCase == null) PageGap else ProxyServerListFloatingToolbarReservedBottomPadding,
        )

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val direction = LocalLayoutDirection.current
            val availableWidth = maxWidth - listPadding.calculateStartPadding(direction) -
                listPadding.calculateEndPadding(direction)
            val minCardWidth = 208.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val fittingColumns = ((availableWidth - PageGap) / (minCardWidth + PageGap)).toInt().coerceAtLeast(1)
            val columns = if (listLayout == ProxyServerListLayoutAuto) {
                minOf(preferredColumns, fittingColumns)
            } else {
                preferredColumns
            }
            val contentWidth = if (columns == 1) SinglePaneWidth else PageWidth
            Box(Modifier.pageReadableWidth(maxWidth = contentWidth).fillMaxSize()) {
                ProxyServerListPager(
                    groupPagerState = groupPagerState,
                    groupState = groupState,
                    searchValue = searchValue,
                    servers = servers,
                    selectedServerId = selectedServerId,
                    columns = columns,
                    sort = proxyListState.proxyServerListSort,
                    unknownGroupName = unknownGroupName,
                    itemTextFormatter = itemTextFormatter,
                    topAppBarScrollBehavior = topAppBarScrollBehavior,
                    listPadding = listPadding,
                    contentPadding = contentPadding,
                    stateStore = stateStore,
                    updateAppState = updateAppState,
                    navigator = navigator,
                    clipboard = clipboard,
                    tipNotifier = tipNotifier,
                    scope = scope,
                    messages = messages,
                    onSelectedServerIdChange = ::selectServer,
                    testingServerIds = testingServers.keys,
                    onTestServer = ::testServer,
                    onDeleteServer = ::requestProxyServerDeletion,
                )
            }
        }
    }

    pendingProxyServerDeletion?.let { server ->
        DeleteConfirmationDialog(
            show = true,
            title = stringResource(R.string.deletion_confirmation_delete_proxy_server),
            onDismissRequest = { pendingProxyServerDeletion = null },
            onConfirm = {
                pendingProxyServerDeletion = null
                deleteProxyServer(server)
            },
        )
    }
}

@Composable
internal fun ProxyServerEditResultHandler(
    navigator: Navigator,
    messages: ProxyServerListMessages,
    updateAppState: ((AppState) -> AppState) -> Unit,
    tipNotifier: AndroidToastTipNotifier,
    onSelectedGroupIdChange: (Int) -> Unit,
) {
    LaunchedEffect(navigator, tipNotifier, messages.savedTemplate, messages.joinedTemplate) {
        navigator.collectProxyServerEdits { result ->
            var existingGroupId = result.groupId
            var wasExisting = false
            updateAppState { state ->
                val applyResult = state.withSavedProxyServer(
                    serverId = result.serverId,
                    server = result.server,
                    groupId = result.groupId,
                )
                wasExisting = applyResult.wasExisting
                existingGroupId = applyResult.existingGroupId
                applyResult.state
            }
            if (wasExisting) {
                onSelectedGroupIdChange(result.returnGroupId ?: existingGroupId ?: DefaultSubscriptionGroupId)
                tipNotifier.show(messages.savedTemplate.formatTemplate("name" to result.server.getInfo().remarks))
            } else if (result.groupId != null) {
                onSelectedGroupIdChange(result.returnGroupId ?: result.groupId)
                tipNotifier.show(messages.joinedTemplate.formatTemplate("name" to result.server.getInfo().remarks))
            }
        }
    }
}
