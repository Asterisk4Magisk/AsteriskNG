// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.app.model.AppPackageEntry
import features.proxy.app.model.ProxyAppListItem
import features.proxy.app.model.ProxyAppListPreparedData
import features.proxy.app.model.ProxyAppListUserSpaceTabUi
import features.proxy.app.model.loadProxyAppListPackages
import features.proxy.app.model.prepareProxyAppListData
import features.proxy.app.model.pruneProxyAppListSelectedApps
import features.proxy.app.model.sortedForProxyAppListRefresh
import features.proxy.app.model.toAndroidUserSpace
import features.proxy.app.model.toUserSpaceTabs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import system.AndroidPackageProvider
import system.AndroidUserSpaceProvider
import system.user.AndroidUserSpace
import ui.feedback.AndroidToastTipNotifier

@Composable
internal fun rememberProxyAppListPageState(): ProxyAppListPageState {
    return remember { ProxyAppListPageState() }
}

@Stable
internal class ProxyAppListPageState {
    var userSpaces by mutableStateOf<List<AndroidUserSpace>>(emptyList())
    var selectedUserId by mutableStateOf<Int?>(null)
    var appPackages by mutableStateOf<List<AppPackageEntry>>(emptyList())
    var loadingApps by mutableStateOf(false)
    var refreshingApps by mutableStateOf(false)
    var loadedPackageFilterKey by mutableStateOf<Pair<Boolean, Boolean>?>(null)
    var refreshSeed by mutableIntStateOf(0)
    var preparedAppListData by mutableStateOf(ProxyAppListPreparedData.Empty)
    var userTabs by mutableStateOf(emptyList<ProxyAppListUserSpaceTabUi>())
    var searchValue by mutableStateOf("")
    var debouncedSearchValue by mutableStateOf("")
    var showSystemApps by mutableStateOf(false)
    var scanProgress by mutableStateOf<ScanProgressState?>(null)

    fun requestRefresh() {
        if (!loadingApps) {
            loadingApps = true
            refreshingApps = true
            refreshSeed += 1
        }
    }
}

@Composable
internal fun ProxyAppListPageEffects(
    pageState: ProxyAppListPageState,
    selectedApps: List<String>,
    selectedAppKeys: Set<String>,
    isVpnServiceMode: Boolean,
    selfPackageName: String,
    selectedUserIndex: Int,
    userTabIds: List<Int>,
    userPagerState: PagerState,
    packageCatalog: AndroidPackageProvider,
    userSpaces: AndroidUserSpaceProvider,
    tipNotifier: AndroidToastTipNotifier,
    onSelectedAppsPruned: (previousSelection: List<String>, prunedSelection: List<String>) -> Unit,
) {
    ProxyAppListSearchEffect(pageState)
    ProxyAppListPreparedDataEffect(
        pageState = pageState,
        selectedAppKeys = selectedAppKeys,
    )
    ProxyAppListPagerEffect(
        pageState = pageState,
        selectedUserIndex = selectedUserIndex,
        userTabIds = userTabIds,
        userPagerState = userPagerState,
    )
    ProxyAppListPackageEffect(
        pageState = pageState,
        selectedApps = selectedApps,
        selectedAppKeys = selectedAppKeys,
        isVpnServiceMode = isVpnServiceMode,
        selfPackageName = selfPackageName,
        packageCatalog = packageCatalog,
        userSpaces = userSpaces,
        tipNotifier = tipNotifier,
        onSelectedAppsPruned = onSelectedAppsPruned,
    )
}

internal fun updateProxyAppListSelection(
    selectedApps: List<String>,
    item: ProxyAppListItem,
    isChecked: Boolean,
): List<String> {
    return if (isChecked) {
        (selectedApps + item.selectionKeys).distinct()
    } else {
        selectedApps - item.selectionKeys.toSet()
    }
}

internal const val ProxyAppListGlobalModeIndex = 2

@Composable
private fun ProxyAppListSearchEffect(
    pageState: ProxyAppListPageState,
) {
    LaunchedEffect(pageState.searchValue) {
        delay(150.milliseconds)
        pageState.debouncedSearchValue = pageState.searchValue
    }
}

@Composable
private fun ProxyAppListPreparedDataEffect(
    pageState: ProxyAppListPageState,
    selectedAppKeys: Set<String>,
) {
    LaunchedEffect(
        pageState.userSpaces,
        pageState.appPackages,
        pageState.debouncedSearchValue,
    ) {
        pageState.preparedAppListData = prepareProxyAppListData(
            userSpaces = pageState.userSpaces,
            appPackages = pageState.appPackages,
            searchValue = pageState.debouncedSearchValue,
        )
    }

    LaunchedEffect(pageState.preparedAppListData, selectedAppKeys) {
        pageState.userTabs = pageState.preparedAppListData.toUserSpaceTabs(selectedAppKeys)
    }
}

@Composable
private fun ProxyAppListPagerEffect(
    pageState: ProxyAppListPageState,
    selectedUserIndex: Int,
    userTabIds: List<Int>,
    userPagerState: PagerState,
) {
    LaunchedEffect(userTabIds) {
        val lastIndex = userTabIds.lastIndex
        if (lastIndex >= 0 && userPagerState.currentPage > lastIndex) {
            userPagerState.scrollToPage(lastIndex)
        }
    }

    LaunchedEffect(selectedUserIndex, userTabIds) {
        if (
            userTabIds.isNotEmpty() &&
            !userPagerState.isScrollInProgress &&
            userPagerState.currentPage != selectedUserIndex
        ) {
            userPagerState.animateScrollToPage(selectedUserIndex)
        }
    }

    LaunchedEffect(userPagerState, userTabIds) {
        snapshotFlow { userPagerState.targetPage }
            .collect { page ->
                pageState.userTabs.getOrNull(page)?.let { tab ->
                    if (pageState.selectedUserId != tab.id) {
                        pageState.selectedUserId = tab.id
                    }
                }
            }
    }
}

@Composable
private fun ProxyAppListPackageEffect(
    pageState: ProxyAppListPageState,
    selectedApps: List<String>,
    selectedAppKeys: Set<String>,
    isVpnServiceMode: Boolean,
    selfPackageName: String,
    packageCatalog: AndroidPackageProvider,
    userSpaces: AndroidUserSpaceProvider,
    tipNotifier: AndroidToastTipNotifier,
    onSelectedAppsPruned: (previousSelection: List<String>, prunedSelection: List<String>) -> Unit,
) {
    val loadFailedMessage = stringResource(R.string.proxy_app_list_load_failed)

    LaunchedEffect(pageState.showSystemApps, pageState.refreshSeed, isVpnServiceMode, selfPackageName) {
        val packageFilterKey = pageState.showSystemApps to isVpnServiceMode
        val replacingAppList = pageState.loadedPackageFilterKey != packageFilterKey
        val selectedAppKeysOnRefresh = selectedAppKeys

        if (replacingAppList) {
            pageState.appPackages = emptyList()
            pageState.preparedAppListData = ProxyAppListPreparedData.Empty
        }

        pageState.loadingApps = true
        try {
            withFrameNanos { }
            val current = userSpaces.fallbackCurrentUserSpace()
            val users = if (isVpnServiceMode) listOf(current) else loadProxyAppListUserSpaces(userSpaces, current)
            val rootUserIds = if (isVpnServiceMode) null else users.map { it.id }
            pageState.userSpaces = users
            if (users.none { it.id == pageState.selectedUserId }) {
                pageState.selectedUserId = users.first().id
            }
            val loadedPackages = packageCatalog.loadProxyAppListPackages(
                showSystemApps = pageState.showSystemApps,
                rootUserIds = rootUserIds,
                excludedPackageName = selfPackageName,
            )
            val installedPackages = if (pageState.showSystemApps || selectedApps.isEmpty()) {
                loadedPackages
            } else {
                packageCatalog.loadProxyAppListPackages(
                    showSystemApps = true,
                    rootUserIds = rootUserIds,
                    excludedPackageName = selfPackageName,
                )
            }
            val prunedSelection = pruneProxyAppListSelectedApps(
                selectedApps = selectedApps,
                installedApps = installedPackages,
                selfPackageName = selfPackageName,
            )
            if (prunedSelection != selectedApps) {
                onSelectedAppsPruned(selectedApps, prunedSelection)
            }
            pageState.appPackages = loadedPackages.sortedForProxyAppListRefresh(selectedAppKeysOnRefresh)
            pageState.loadedPackageFilterKey = packageFilterKey
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            tipNotifier.show(loadFailedMessage)
            pageState.appPackages = emptyList()
        } finally {
            pageState.loadingApps = false
            pageState.refreshingApps = false
        }
    }
}

private suspend fun AndroidUserSpaceProvider.fallbackCurrentUserSpace(): AndroidUserSpace {
    return runCatching {
        currentAndroidUserSpace()
    }.getOrElse {
        AndroidUserSpace(id = 0, name = "User 0")
    }
}

private suspend fun loadProxyAppListUserSpaces(
    userSpaces: AndroidUserSpaceProvider,
    fallbackCurrentUser: AndroidUserSpace,
): List<AndroidUserSpace> {
    val users = runCatching { userSpaces.listAndroidUsers() }.getOrNull()
    if (!users.isNullOrEmpty()) return users.map { it.toAndroidUserSpace() }
    return userSpaces.listAndroidUserSpaces().ifEmpty { listOf(fallbackCurrentUser) }
}
