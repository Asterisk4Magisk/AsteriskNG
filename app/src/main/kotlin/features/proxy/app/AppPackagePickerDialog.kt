// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import ui.layout.PageScaffold
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding

/**
 * Header action that lets a [ui.components.StringListEditor] holding Android package names be
 * maintained by checking installed apps. Values that are not installed packages stay untouched.
 */
@Composable
internal fun AppPackagePickerAction(
    values: List<String>,
    excludeSelf: Boolean = false,
    onValuesChange: (List<String>) -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    IconButton(
        modifier = Modifier.size(38.dp),
        onClick = { showPicker = true },
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            painter = rememberSymbolPainter(MiuixIcons.Symbol.GridView),
            contentDescription = stringResource(R.string.proxy_app_list_pick_installed_apps),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
    if (showPicker) {
        AppPackagePickerDialog(
            initialValues = values,
            excludedPackageName = if (excludeSelf) LocalContext.current.applicationContext.packageName else "",
            onDismissRequest = { showPicker = false },
            onConfirm = { nextValues ->
                showPicker = false
                onValuesChange(nextValues)
            },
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

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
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
                        PageSearchBar(
                            searchValue = searchQuery,
                            onSearchValueChange = { searchQuery = it },
                            label = stringResource(R.string.proxy_app_list_search_label),
                        )
                    },
                )
            },
        ) { innerPadding ->
            val contentPadding = pageContentPaddingWithCutout(innerPadding, PaddingValues())
            Box(Modifier.fillMaxSize()) {
                AppPackageList(
                    apps = visibleApps,
                    key = AppPackageEntry::packageName,
                    contentPadding = contentPadding,
                    modifier = Modifier.fillMaxSize(),
                    scrollBehavior = topAppBarScrollBehavior,
                    showEmpty = !loading,
                ) { app ->
                    ProxyAppListItemCard(
                        app = app,
                        checked = app.packageName in selectedPackages,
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
