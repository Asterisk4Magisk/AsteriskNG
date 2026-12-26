// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.LocalAppServices
import app.R
import features.proxy.app.model.AppPackageEntry
import features.proxy.app.model.loadProxyAppListPackages
import features.proxy.app.model.matchesSearch
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.components.BackNavigationIcon
import ui.components.IconDropdownMenu
import ui.components.IconDropdownMenuEntry
import ui.components.NavigationIcon
import ui.components.PageSearchBar
import ui.layout.AdaptiveTopAppBar
import ui.layout.LocalAdaptiveWindow
import ui.layout.LocalRailHandlesHorizontalInsets
import ui.layout.LocalSheetHandlesHorizontalInsets
import ui.layout.PageScaffold
import ui.layout.PageWidth
import ui.layout.SinglePaneWidth
import ui.layout.avoidFold
import ui.layout.canShowTwoColumns
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding
import ui.layout.rememberAdaptiveWindow
import ui.layout.singleColumnPageWidth

@Composable
internal fun AppPackagePickerAction(onClick: () -> Unit) {
    IconButton(
        modifier = Modifier.size(38.dp),
        onClick = onClick,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            painter = rememberSymbolPainter(MiuixIcons.Symbol.GridView),
            contentDescription = stringResource(R.string.proxy_app_list_pick_installed_apps),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun AppPackagePickerDialog(
    initialValues: List<String>,
    excludedPackageName: String,
    onDismissRequest: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val services = LocalAppServices.current
    val packageCatalog = services.packageCatalog
    val tipNotifier = services.tipNotifier
    val title = stringResource(R.string.proxy_app_list_picker_title)
    val loadFailedMessage = stringResource(R.string.proxy_app_list_load_failed)
    var selectedPackages by rememberSaveable { mutableStateOf(initialValues.distinct()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<AppPackageEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(showSystemApps, excludedPackageName) {
        loading = true
        val selectedOnLoad = selectedPackages.toSet()
        try {
            apps = packageCatalog.loadProxyAppListPackages(
                showSystemApps = showSystemApps,
                currentUserOnly = true,
                excludedPackageName = excludedPackageName,
            )
                .distinctBy(AppPackageEntry::packageName)
                .sortedBy { app -> app.packageName !in selectedOnLoad }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            tipNotifier.showError(error, loadFailedMessage)
            apps = emptyList()
        } finally {
            loading = false
        }
    }

    val visibleApps = remember(apps, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) apps else apps.filter { it.matchesSearch(query) }
    }

    val selectedNames = remember(selectedPackages) { selectedPackages.toSet() }
    AppPickerWindow(onDismissRequest) { wide ->
        val selectedApps = if (wide) {
            remember(apps, selectedNames) { apps.filter { it.packageName in selectedNames } }
        } else null
        val topAppBarScrollBehavior = MiuixScrollBehavior()
        PageScaffold(
            topBar = {
                AdaptiveTopAppBar(
                    title = title,
                    scrollBehavior = topAppBarScrollBehavior,
                    navigationIcon = {
                        BackNavigationIcon(onClick = onDismissRequest)
                    },
                    actions = {
                        IconDropdownMenu(
                            symbol = MiuixIcons.Symbol.More,
                            contentDescription = stringResource(R.string.common_more_actions),
                            entries = listOf(
                                IconDropdownMenuEntry(
                                    title = stringResource(R.string.proxy_app_list_show_system_apps),
                                    selected = showSystemApps,
                                    action = Unit,
                                ),
                            ),
                            onAction = { showSystemApps = !showSystemApps },
                        )
                        NavigationIcon(
                            onClick = { onConfirm(selectedPackages) },
                            symbol = MiuixIcons.Symbol.Ok,
                            contentDescription = stringResource(R.string.common_save),
                        )
                    },
                    bottomContent = {
                        Box(Modifier.singleColumnPageWidth()) {
                            PageSearchBar(
                                searchValue = searchQuery,
                                onSearchValueChange = { searchQuery = it },
                                label = stringResource(R.string.proxy_app_list_search_label),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            val contentPadding = if (LocalAdaptiveWindow.current.supportsWideContent) {
                innerPadding
            } else {
                pageContentPaddingWithCutout(innerPadding, PaddingValues())
            }
            Box(Modifier.fillMaxSize()) {
                AppPackageLists(
                    apps = visibleApps,
                    selectedApps = selectedApps,
                    key = AppPackageEntry::packageName,
                    contentPadding = contentPadding,
                    scrollBehavior = topAppBarScrollBehavior,
                    showEmpty = !loading,
                ) { app ->
                    ProxyAppListItemCard(
                        app = app,
                        checked = app.packageName in selectedNames,
                        enabled = true,
                        onCheckedChange = { checked ->
                            selectedPackages = togglePickedPackage(selectedPackages, app.packageName, checked)
                        },
                    )
                }
                if (loading && apps.isEmpty()) {
                    ProxyAppListLoadingState(Modifier.fillMaxSize().padding(pageListPadding(contentPadding)))
                }
            }
        }
    }
}

@Composable
private fun AppPickerWindow(
    onDismissRequest: () -> Unit,
    content: @Composable (wide: Boolean) -> Unit,
) {
    // The dialog has its own window, independent of the navigation rail and editor pane.
    val window = rememberAdaptiveWindow()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        CompositionLocalProvider(
            LocalAdaptiveWindow provides window,
            LocalRailHandlesHorizontalInsets provides false,
            LocalSheetHandlesHorizontalInsets provides window.supportsWideContent,
        ) {
            val wide = canShowTwoColumns()
            Box(Modifier.fillMaxSize().avoidFold(window), contentAlignment = Alignment.Center) {
                val panel = if (window.supportsWideContent) {
                    Modifier
                        .safeDrawingPadding()
                        .padding(24.dp)
                        .widthIn(max = if (wide) PageWidth else SinglePaneWidth)
                        .clip(RoundedCornerShape(28.dp))
                        .background(MiuixTheme.colorScheme.surface)
                        .padding(top = 8.dp)
                } else Modifier
                Box(panel.fillMaxSize()) { content(wide) }
            }
        }
    }
}

/**
 * Checking appends the package and unchecking removes it; every other value keeps its position,
 * so manually entered values (such as UIDs, paths or uninstalled packages) survive a picker round trip.
 */
internal fun togglePickedPackage(
    selected: List<String>,
    packageName: String,
    checked: Boolean,
): List<String> = when {
    checked && packageName !in selected -> selected + packageName
    !checked -> selected - packageName
    else -> selected
}
