// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.LocalAppServices
import app.LocalAppStateStore
import app.LocalUpdateAppState
import app.R
import app.collectAppState
import app.modes.ProxyAppListModeBlacklist
import app.modes.ProxyAppListModeGlobal
import app.modes.ProxyAppListModeWhitelist
import app.modes.RunModeVpnService
import app.requiresGlobalProxyAppMode
import features.logs.AndroidAppLogger
import features.proxy.app.model.ProxyAppListItem
import features.proxy.app.model.ProxyAppListUserSpaceTabUi
import features.proxy.app.model.name
import features.proxy.app.model.selectionKey
import features.proxy.app.usecase.ProxyAppListClipboardData
import features.proxy.app.usecase.applyProxyAppListClipboardImport
import features.proxy.app.usecase.decodeProxyAppListFromClipboard
import features.proxy.app.usecase.encodeProxyAppListForClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.clipboard.ClipboardImportException
import ui.clipboard.ClipboardImportFailure
import ui.clipboard.ClipboardImportMode
import ui.clipboard.getPlainText
import ui.clipboard.setPlainText
import ui.components.ImportModeDialog
import ui.components.PageSearchBar
import ui.components.PageTabs
import ui.layout.AdaptiveTopAppBar
import ui.layout.canShowTwoColumns
import ui.layout.PageGap
import ui.layout.PageScaffold
import ui.layout.PageWidth
import ui.layout.SinglePaneWidth
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding
import ui.layout.pageReadableWidth
import ui.text.formatTemplate
import kotlin.time.Duration.Companion.milliseconds

private const val ProxyAppListAutomaticLoadingMinVisibleMillis = 500L

@Composable
fun ProxyAppListPage(
    padding: PaddingValues,
) {
    val pageState = remember { ProxyAppListPageState() }
    val appState by LocalAppStateStore.current.collectAppState()
    val selfPackageName = LocalContext.current.applicationContext.packageName
    val packageManager: PackageManager = LocalContext.current.applicationContext.packageManager
    val updateAppState = LocalUpdateAppState.current
    val services = LocalAppServices.current
    val packageCatalog = services.packageCatalog
    val userSpaces = services.userSpaces
    val tipNotifier = services.tipNotifier
    val topAppBarScrollBehavior = MiuixScrollBehavior()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.common_copied)
    val clipboardEmptyMessage = stringResource(R.string.common_clipboard_empty)
    val unsupportedClipboardMessage = stringResource(R.string.common_clipboard_unsupported_format)
    val importTitle = stringResource(R.string.proxy_app_list_import_clipboard_title)
    val importMessageTemplate = stringResource(R.string.proxy_app_list_import_clipboard_message)
    val importedTemplate = stringResource(R.string.proxy_app_list_imported)
    val noValidAppsMessage = stringResource(R.string.proxy_app_list_import_no_valid_apps)
    val invalidEntryMessage = stringResource(R.string.proxy_app_list_import_invalid_entry)
    val invalidUserIdMessage = stringResource(R.string.proxy_app_list_import_invalid_user)
    val unsupportedModeMessage = stringResource(R.string.proxy_app_list_import_unsupported_mode)
    var pendingAppListImport by remember { mutableStateOf<ProxyAppListClipboardData?>(null) }
    var showHelpDialog by remember { mutableStateOf(false) }

    val scanSkippedGlobalMessage = stringResource(R.string.proxy_app_list_scan_china_skipped_global)
    val scanDoneTemplate = stringResource(R.string.proxy_app_list_scan_china_done)
    val scanNoMatchTemplate = stringResource(R.string.proxy_app_list_scan_china_no_match)
    val invertDoneMessage = stringResource(R.string.proxy_app_list_invert_done)
    val clearDoneMessage = stringResource(R.string.proxy_app_list_clear_done)
    var pendingScanJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val appSelectionKeyGroups = remember(pageState.appPackages) {
        pageState.appPackages.groupBy { entry ->
            val userId = entry.userId ?: 0
            entry.uid?.let { "$userId:uid:$it" } ?: "$userId:package:${entry.packageName}"
        }.values.map { entries ->
            entries.map { "${it.userId ?: 0}:${it.packageName}" }
        }
    }

    val proxyAppListModes = proxyAppListModeLabels()
    val modeIndex = appState.proxyAppListMode.coerceIn(proxyAppListModes.indices)
    val requiresGlobalProxyAppMode = appState.requiresGlobalProxyAppMode
    val fakeDnsGlobalModeMessage = stringResource(R.string.proxy_app_list_fake_dns_requires_global)
    val isVpnServiceMode = appState.runMode == RunModeVpnService
    val selectedAppKeys = remember(appState.proxyAppListSelectedApps) {
        appState.proxyAppListSelectedApps.toSet()
    }
    val vpnServiceUserId = if (isVpnServiceMode) {
        pageState.userSpaces.firstOrNull()?.id
    } else {
        null
    }
    val userTabIds = remember(pageState.userTabs) {
        pageState.userTabs.map { tab -> tab.id }
    }
    val selectedUserId = pageState.selectedUserId
        ?.takeIf { userId -> userId in userTabIds }
        ?: userTabIds.firstOrNull()
    val selectedUserIndex = remember(userTabIds, selectedUserId) {
        userTabIds.indexOf(selectedUserId)
            .coerceAtLeast(0)
    }
    val userPagerState = key(userTabIds) {
        rememberPagerState(
            initialPage = selectedUserIndex,
            pageCount = { userTabIds.size.coerceAtLeast(1) },
        )
    }

    ProxyAppListPageEffects(
        pageState = pageState,
        selectedApps = appState.proxyAppListSelectedApps,
        selectedAppKeys = selectedAppKeys,
        isVpnServiceMode = isVpnServiceMode,
        vpnServiceUserId = vpnServiceUserId,
        selfPackageName = selfPackageName,
        selectedUserIndex = selectedUserIndex,
        userTabIds = userTabIds,
        userPagerState = userPagerState,
        packageCatalog = packageCatalog,
        userSpaces = userSpaces,
        tipNotifier = tipNotifier,
        onSelectedAppsPruned = { previousSelection, prunedSelection ->
            updateAppState { state ->
                if (state.proxyAppListSelectedApps == previousSelection) {
                    state.copy(proxyAppListSelectedApps = prunedSelection)
                } else {
                    state
                }
            }
        },
    )

    PageScaffold(
        topBar = {
            ProxyAppListTopBar(
                modes = proxyAppListModes,
                modeIndex = modeIndex,
                requiresGlobalProxyAppMode = requiresGlobalProxyAppMode,
                scrollBehavior = topAppBarScrollBehavior,
                searchValue = pageState.searchValue,
                showSystemApps = pageState.showSystemApps,
                userTabs = pageState.userTabs,
                selectedUserIndex = selectedUserIndex,
                onModeChanged = { index ->
                    if (requiresGlobalProxyAppMode && index != ProxyAppListModeGlobal) {
                        scope.launch { tipNotifier.show(fakeDnsGlobalModeMessage) }
                    } else {
                        updateAppState { state -> state.copy(proxyAppListMode = index) }
                    }
                },
                onSearchValueChange = { value -> pageState.searchValue = value },
                onMoreAction = { action ->
                    when (action) {
                        ProxyAppListMoreAction.Help -> showHelpDialog = true

                        ProxyAppListMoreAction.ToggleSystemApps -> {
                            pageState.showSystemApps = !pageState.showSystemApps
                        }

                        ProxyAppListMoreAction.ImportClipboard -> {
                            scope.launch {
                                runCatching {
                                    decodeProxyAppListFromClipboard(
                                        text = clipboard.getPlainText().orEmpty(),
                                        currentUserId = selectedUserId ?: 0,
                                        selfPackageName = selfPackageName,
                                    )
                                }.onSuccess { imported ->
                                    pendingAppListImport = imported
                                }.onFailure { error ->
                                    tipNotifier.show(
                                        error.proxyAppListClipboardImportMessage(
                                            emptyClipboard = clipboardEmptyMessage,
                                            unsupportedFormat = unsupportedClipboardMessage,
                                            noValidApps = noValidAppsMessage,
                                            invalidEntry = invalidEntryMessage,
                                            invalidUserId = invalidUserIdMessage,
                                            unsupportedMode = unsupportedModeMessage,
                                        ),
                                    )
                                }
                            }
                        }

                        ProxyAppListMoreAction.ExportClipboard -> {
                            scope.launch {
                                clipboard.setPlainText(
                                    encodeProxyAppListForClipboard(
                                        selectedApps = appState.proxyAppListSelectedApps,
                                        mode = appState.proxyAppListMode,
                                    ),
                                )
                                tipNotifier.show(copiedMessage)
                            }
                        }

                        ProxyAppListMoreAction.InvertSelection -> {
                            val snapshot = pageState.appPackages
                            if (snapshot.isNotEmpty()) {
                                updateAppState { state ->
                                    state.copy(proxyAppListSelectedApps = invertSelectionForScan(
                                        matched = expandSelectionToSharedUids(state.proxyAppListSelectedApps, appSelectionKeyGroups),
                                        allKeys = snapshot.map { "${it.userId ?: 0}:${it.packageName}" },
                                    ))
                                }
                                scope.launch { tipNotifier.show(invertDoneMessage) }
                            }
                        }

                        ProxyAppListMoreAction.ClearSelection -> {
                            updateAppState { state ->
                                state.copy(proxyAppListSelectedApps = emptyList())
                            }
                            scope.launch { tipNotifier.show(clearDoneMessage) }
                        }

                        ProxyAppListMoreAction.ScanChinaApps -> {
                            val currentMode = appState.proxyAppListMode
                            if (currentMode == ProxyAppListModeGlobal) {
                                scope.launch {
                                    tipNotifier.show(scanSkippedGlobalMessage)
                                }
                            } else {
                                val snapshot = pageState.appPackages.chinaAppScanCandidates()
                                if (snapshot.isEmpty()) {
                                    scope.launch {
                                        tipNotifier.show(scanNoMatchTemplate.formatTemplate("scanned" to 0))
                                    }
                                } else {
                                    val snapshotMode = currentMode
                                    pageState.scanProgress = ScanProgressState(
                                        total = snapshot.size,
                                        scanned = 0,
                                        matched = emptyList(),
                                    )
                                    pendingScanJob?.cancel()
                                    pendingScanJob = scope.launch {
                                        try {
                                            val matchedEntries = LinkedHashMap<String, MatchedApp>()
                                            withContext(Dispatchers.IO) {
                                                snapshot.forEachIndexed { index, entry ->
                                                    ensureActive()
                                                    if (AppScanner.isChinaApp(entry.packageName, packageManager)) {
                                                        val label = entry.name
                                                        val key = entry.selectionKey()
                                                        synchronized(matchedEntries) {
                                                            matchedEntries[key] = MatchedApp(key, entry.packageName, label)
                                                        }
                                                    }
                                                    val currentScanned = index + 1
                                                    val currentMatched = synchronized(matchedEntries) {
                                                        matchedEntries.values.toList()
                                                    }
                                                    withContext(Dispatchers.Main) {
                                                        pageState.scanProgress = ScanProgressState(
                                                            total = snapshot.size,
                                                            scanned = currentScanned,
                                                            matched = currentMatched,
                                                        )
                                                    }
                                                }
                                            }
                                            val finalMatched = matchedEntries.values.toList()
                                            AndroidAppLogger.debug("AppScanner") {
                                                "App scan completed | scanned=${snapshot.size} | matched=${finalMatched.size}"
                                            }
                                            val finalKeys = expandSelectionToSharedUids(finalMatched.map { it.key }, appSelectionKeyGroups)
                                            updateAppState { state ->
                                                if (state.proxyAppListMode != snapshotMode) return@updateAppState state
                                                val nextSelection = when (snapshotMode) {
                                                    ProxyAppListModeBlacklist -> mergeSelectedAppsForScan(
                                                        current = state.proxyAppListSelectedApps,
                                                        matched = finalKeys,
                                                    )
                                                    ProxyAppListModeWhitelist -> whitelistSelectionForScan(
                                                        current = state.proxyAppListSelectedApps,
                                                        scanned = snapshot,
                                                        matched = finalKeys,
                                                    )
                                                    else -> state.proxyAppListSelectedApps
                                                }
                                                state.copy(proxyAppListSelectedApps = nextSelection)
                                            }
                                            if (finalMatched.isNotEmpty()) {
                                                tipNotifier.show(
                                                    String.format(scanDoneTemplate, snapshot.size, finalMatched.size),
                                                )
                                            } else {
                                                tipNotifier.show(
                                                    scanNoMatchTemplate.formatTemplate("scanned" to snapshot.size),
                                                )
                                            }
                                        } finally {
                                            if (pendingScanJob === coroutineContext[kotlinx.coroutines.Job]) {
                                                pageState.scanProgress = null
                                                pendingScanJob = null
                                            }
                                        }
                                    }
                                }
                            }
                        }

                    }
                },
                onSelectedUserIdChange = { userId -> pageState.selectedUserId = userId },
            )
        },
    ) { innerPadding ->
        val contentPadding = pageContentPaddingWithCutout(innerPadding, padding)

        ProxyAppListContent(
            pageState = pageState,
            selectedAppKeys = selectedAppKeys,
            modeIndex = modeIndex,
            contentPadding = contentPadding,
            scrollBehavior = topAppBarScrollBehavior,
            userPagerState = userPagerState,
            onAppCheckedChange = { item, isChecked ->
                updateAppState { state ->
                    state.copy(
                        proxyAppListSelectedApps = updateProxyAppListSelection(
                            selectedApps = state.proxyAppListSelectedApps,
                            item = item,
                            isChecked = isChecked,
                        ),
                    )
                }
            },
        )
    }

    val appListImport = pendingAppListImport
    ImportModeDialog(
        show = appListImport != null,
        title = importTitle,
        message = importMessageTemplate.formatTemplate("count" to appListImport?.selectedApps.orEmpty().size),
        onDismissRequest = { pendingAppListImport = null },
        onModeSelected = { importMode ->
            val imported = pendingAppListImport ?: return@ImportModeDialog
            var importedCount = 0
            var importedModeRestricted = false
            updateAppState { state ->
                val result = applyProxyAppListClipboardImport(
                    currentMode = state.proxyAppListMode,
                    currentSelectedApps = state.proxyAppListSelectedApps,
                    imported = imported,
                    mode = importMode,
                )
                importedCount = when (importMode) {
                    ClipboardImportMode.Replace -> result.selectedApps.size
                    ClipboardImportMode.Merge ->
                        (result.selectedApps.size - state.proxyAppListSelectedApps.size).coerceAtLeast(0)
                }
                importedModeRestricted = state.requiresGlobalProxyAppMode && result.mode != ProxyAppListModeGlobal
                state.copy(
                    proxyAppListMode = result.mode,
                    proxyAppListSelectedApps = result.selectedApps,
                )
            }
            pendingAppListImport = null
            scope.launch {
                tipNotifier.show(
                    if (importedModeRestricted) fakeDnsGlobalModeMessage
                    else importedTemplate.formatTemplate("count" to importedCount),
                )
            }
        },
    )
    ScanChinaAppsDialog(
        progress = pageState.scanProgress,
        onCancel = {
            pendingScanJob?.cancel()
            pendingScanJob = null
            pageState.scanProgress = null
        },
    )
    OverlayDialog(
        show = showHelpDialog,
        title = stringResource(R.string.proxy_app_list_help_title),
        onDismissRequest = { showHelpDialog = false },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = listOf(
                    stringResource(R.string.proxy_app_list_help_blacklist),
                    stringResource(R.string.proxy_app_list_help_global),
                    stringResource(R.string.proxy_app_list_help_whitelist),
                    stringResource(R.string.proxy_app_list_help_user_spaces),
                ).joinToString("\n\n"),
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(
                text = stringResource(R.string.common_close),
                onClick = { showHelpDialog = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
@Composable
private fun ProxyAppListTopBar(
    modes: List<String>,
    modeIndex: Int,
    requiresGlobalProxyAppMode: Boolean,
    scrollBehavior: ScrollBehavior,
    searchValue: String,
    showSystemApps: Boolean,
    userTabs: List<ProxyAppListUserSpaceTabUi>,
    selectedUserIndex: Int,
    onModeChanged: (Int) -> Unit,
    onSearchValueChange: (String) -> Unit,
    onMoreAction: (ProxyAppListMoreAction) -> Unit,
    onSelectedUserIdChange: (Int) -> Unit,
) {
    AdaptiveTopAppBar(
        title = stringResource(R.string.proxy_app_list_title),
        subtitle = modes[modeIndex],
        scrollBehavior = scrollBehavior,
        actions = {
            ProxyAppListModeMenu(
                modes = modes,
                selectedIndex = modeIndex,
                requiresGlobalProxyAppMode = requiresGlobalProxyAppMode,
                onSelectedIndexChange = onModeChanged,
            )
            ProxyAppListMoreActionsMenu(
                showSystemApps = showSystemApps,
                onAction = onMoreAction,
            )
        },
        bottomContent = {
            Column(Modifier.pageReadableWidth(maxWidth = SinglePaneWidth)) {
                PageSearchBar(
                    searchValue = searchValue,
                    onSearchValueChange = onSearchValueChange,
                    label = stringResource(R.string.proxy_app_list_search_label),
                )
                if (userTabs.size > 1) {
                    PageTabs(
                        tabs = userTabs.map { "${it.label} (${it.checkedCount})" },
                        selectedIndex = selectedUserIndex,
                        onSelect = { onSelectedUserIdChange(userTabs[it].id) },
                        modifier = Modifier.padding(bottom = PageGap),
                    )
                }
            }
        },
    )
}

@Composable
private fun ProxyAppListContent(
    pageState: ProxyAppListPageState,
    selectedAppKeys: Set<String>,
    modeIndex: Int,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    userPagerState: PagerState,
    onAppCheckedChange: (ProxyAppListItem, Boolean) -> Unit,
) {
    var showAutomaticLoading by remember { mutableStateOf(false) }
    var automaticLoadingStartedAtMillis by remember { mutableStateOf<Long?>(null) }
    val automaticLoading = pageState.loadingApps && !pageState.refreshingApps

    LaunchedEffect(pageState.loadingApps, pageState.refreshingApps) {
        when {
            automaticLoading -> {
                automaticLoadingStartedAtMillis = SystemClock.elapsedRealtime()
                showAutomaticLoading = true
            }

            pageState.refreshingApps -> {
                automaticLoadingStartedAtMillis = null
                showAutomaticLoading = false
            }

            showAutomaticLoading -> {
                val startedAt = automaticLoadingStartedAtMillis
                val elapsed = if (startedAt == null) {
                    ProxyAppListAutomaticLoadingMinVisibleMillis
                } else {
                    SystemClock.elapsedRealtime() - startedAt
                }
                val remaining = ProxyAppListAutomaticLoadingMinVisibleMillis - elapsed
                if (remaining > 0L) {
                    delay(remaining.milliseconds)
                }
                automaticLoadingStartedAtMillis = null
                showAutomaticLoading = false
            }
        }
    }

    val wide = canShowTwoColumns()
    val maxListWidth = if (wide) PageWidth else SinglePaneWidth
    Box(Modifier.pageReadableWidth(maxWidth = maxListWidth).fillMaxSize()) {
        PullToRefresh(
            isRefreshing = pageState.refreshingApps,
            onRefresh = pageState::requestRefresh,
            modifier = Modifier.fillMaxSize(),
            contentPadding = pageListPadding(contentPadding),
            topAppBarScrollBehavior = scrollBehavior,
            color = MiuixTheme.colorScheme.onSurfaceVariantActions,
            refreshTexts = listOf(
                stringResource(R.string.common_pull_to_refresh),
                stringResource(R.string.common_release_to_refresh),
                stringResource(R.string.proxy_app_list_refreshing),
                stringResource(R.string.common_refresh_complete),
            ),
        ) {
            HorizontalPager(
                state = userPagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 0,
                verticalAlignment = Alignment.Top,
            ) { page ->
                ProxyAppListUserPage(
                    userId = pageState.userTabs.getOrNull(page)?.id,
                    pageState = pageState,
                    selectedAppKeys = selectedAppKeys,
                    modeIndex = modeIndex,
                    contentPadding = contentPadding,
                    scrollBehavior = scrollBehavior,
                    onAppCheckedChange = onAppCheckedChange,
                    wide = wide,
                )
            }
        }
        if (showAutomaticLoading) {
            ProxyAppListLoadingState(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ProxyAppListUserPage(
    userId: Int?,
    pageState: ProxyAppListPageState,
    selectedAppKeys: Set<String>,
    modeIndex: Int,
    wide: Boolean,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    onAppCheckedChange: (ProxyAppListItem, Boolean) -> Unit,
) {
    val visibleApps = userId?.let { id ->
        pageState.preparedAppListData.visibleItemsByUser[id]
    }.orEmpty()
    val appRow: @Composable (ProxyAppListItem) -> Unit = { item ->
        ProxyAppListItemCard(
            app = item.app,
            checked = item.isSelected(selectedAppKeys),
            enabled = modeIndex != ProxyAppListGlobalModeIndex,
            onCheckedChange = { onAppCheckedChange(item, it) },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showSelected = wide && maxWidth >= SinglePaneWidth
        Row(Modifier.fillMaxSize()) {
            AppPackageList(
                apps = visibleApps,
                key = ProxyAppListItem::key,
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
                itemContent = appRow,
            )
            if (showSelected) {
                val allApps = pageState.preparedAppListData.allItemsByUser[userId].orEmpty()
                val selectedApps = remember(allApps, selectedAppKeys) {
                    allApps.filter { it.isSelected(selectedAppKeys) }
                }
                AppPackageList(
                    apps = selectedApps,
                    key = ProxyAppListItem::key,
                    contentPadding = contentPadding,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    title = stringResource(R.string.proxy_app_list_selected_apps, selectedApps.size),
                    itemContent = appRow,
                )
            }
        }
    }
}

@Composable
private fun proxyAppListModeLabels(): List<String> {
    return listOf(
        stringResource(R.string.proxy_app_list_mode_blacklist),
        stringResource(R.string.proxy_app_list_mode_whitelist),
        stringResource(R.string.proxy_app_list_mode_global),
    )
}

private fun Throwable.proxyAppListClipboardImportMessage(
    emptyClipboard: String,
    unsupportedFormat: String,
    noValidApps: String,
    invalidEntry: String,
    invalidUserId: String,
    unsupportedMode: String,
): String {
    return when ((this as? ClipboardImportException)?.failure) {
        ClipboardImportFailure.EmptyClipboard -> emptyClipboard
        ClipboardImportFailure.NoValidApps -> noValidApps
        ClipboardImportFailure.InvalidAppEntry -> invalidEntry
        ClipboardImportFailure.InvalidAppUserId -> invalidUserId
        ClipboardImportFailure.UnsupportedAppMode -> unsupportedMode
        ClipboardImportFailure.UnsupportedFormat -> unsupportedFormat
        else -> unsupportedFormat
    }
}
