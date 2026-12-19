// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import ui.layout.pageReadableWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import app.LocalAppServices
import app.LocalAppStateStore
import app.LocalIsWideScreen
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
import engine.proxy.VpnPermissionRequester
import engine.proxy.latency.AndroidProxyLatencyTester
import engine.proxy.latency.ProxyServerLatencyTestMode
import engine.proxy.ProxyServiceResult
import features.proxy.server.usecase.restartProxyServiceAfterSelection
import features.proxy.server.usecase.runProxyServerLatencyTest
import features.subscription.DefaultSubscriptionGroupId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding
import ui.components.DeleteConfirmationDialog
import ui.feedback.AndroidToastTipNotifier
import ui.text.formatTemplate

private const val ProxyServerEditResultKey = "proxy-server-edit-result"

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
    navigationIcon: @Composable () -> Unit = {},
    extraActions: @Composable () -> Unit = {},
) {
    val isWideScreen = LocalIsWideScreen.current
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
    val preferredColumns = listLayout.resolvedProxyServerListColumns(isWideScreen)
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
        if (navigator == null) {
            targetServers.forEach { testingServers[it.id] = test }
            scope.launch {
                test.join()
                targetServers.forEach { server ->
                    if (testingServers[server.id] === test) testingServers.remove(server.id)
                }
            }
        }
    }

    fun testServer(server: ProxyServerState) {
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
        resultKey = ProxyServerEditResultKey,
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
    val groupPagerOffsetFraction by remember(groupPagerState) {
        derivedStateOf { groupPagerState.currentPageOffsetFraction }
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

    Scaffold(
        topBar = {
            ProxyServerListTopBar(
                contentWidth = if (preferredColumns == 1) 800.dp else 1200.dp,
                isWideScreen = isWideScreen,
                scrollBehavior = topAppBarScrollBehavior,
                searchValue = searchValue,
                onSearchValueChange = { searchValue = it },
                groupState = groupState,
                groupPagerPage = groupPagerState.currentPage,
                groupPagerOffsetFraction = groupPagerOffsetFraction,
                selectedServer = selectedServer,
                proxyListState = proxyListState,
                stateStore = stateStore,
                updateAppState = updateAppState,
                navigator = navigator,
                services = services,
                navigationIcon = navigationIcon,
                extraActions = extraActions,
                clipboard = clipboard,
                tipNotifier = tipNotifier,
                scope = scope,
                backgroundScope = appScope,
                messages = messages,
                resultKey = ProxyServerEditResultKey,
                serviceOperationInProgress = serviceOperationInProgress,
                runProxyServiceOperation = ::runProxyServiceOperation,
                onSelectedGroupIdChange = { selectedGroupId = it },
                onTestProxyServerLatency = ::testProxyServerLatency,
            )
        },
    ) { innerPadding ->
        val contentPadding = pageContentPaddingWithCutout(
            innerPadding = innerPadding,
            outerPadding = padding,
            isWideScreen = isWideScreen,
        )
        val floatingToolbarBottomPadding = contentPadding.calculateBottomPadding()
        val listPadding = pageListPadding(
            contentPadding = contentPadding,
            bottomExtra = if (navigator == null) 12.dp else ProxyServerListFloatingToolbarReservedBottomPadding,
        )
        val dragScrollThresholdBottomPadding = pageListPadding(contentPadding).calculateBottomPadding()

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val direction = LocalLayoutDirection.current
            val availableWidth = maxWidth - listPadding.calculateStartPadding(direction) -
                listPadding.calculateEndPadding(direction)
            val minCardWidth = 208.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val fittingColumns = ((availableWidth - 12.dp) / (minCardWidth + 12.dp)).toInt().coerceAtLeast(1)
            val columns = if (listLayout == ProxyServerListLayoutAuto) {
                minOf(preferredColumns, fittingColumns)
            } else {
                preferredColumns
            }
            val contentWidth = if (columns == 1) 800.dp else 1200.dp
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
                    dragScrollThresholdBottomPadding = dragScrollThresholdBottomPadding,
                    contentPadding = contentPadding,
                    stateStore = stateStore,
                    updateAppState = updateAppState,
                    navigator = navigator,
                    clipboard = clipboard,
                    tipNotifier = tipNotifier,
                    scope = scope,
                    messages = messages,
                    resultKey = ProxyServerEditResultKey,
                    onSelectedServerIdChange = ::selectServer,
                    testingServerIds = testingServers.keys,
                    onTestServer = ::testServer,
                    onDeleteServer = ::requestProxyServerDeletion,
                )
                if (proxyServiceUseCase != null) ProxyServerListFloatingToolbar(
                    running = proxyRunning,
                    serviceOperationInProgress = serviceOperationInProgress,
                    bottomPadding = floatingToolbarBottomPadding,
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
                    modifier = Modifier.align(Alignment.BottomEnd),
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
