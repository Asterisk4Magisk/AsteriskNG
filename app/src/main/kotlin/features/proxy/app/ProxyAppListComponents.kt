// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.R
import app.modes.ProxyAppListModeGlobal
import coil3.compose.AsyncImage
import features.proxy.app.model.AppPackageEntry
import features.proxy.app.model.ProxyAppIconRequest
import features.proxy.app.model.name
import system.ANDROID_APP_ICON_SIZE_DP
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.components.IconDropdownMenu
import ui.components.IconDropdownMenuEntry
import ui.components.MenuButton
import ui.components.menuPopupVisuals
import ui.layout.CenterListNotice
import ui.layout.LocalPageBackdrop
import ui.layout.PageGap
import ui.layout.PageNotice
import ui.layout.PageScrollBar
import ui.layout.SinglePaneWidth
import ui.layout.pageListPadding
import ui.layout.pageScrollModifiers

internal enum class ProxyAppListMoreAction {
    ToggleSystemApps,
    ScanChinaApps,
    InvertSelection,
    ClearSelection,
    ImportClipboard,
    ExportClipboard,
    Help,
}

@Composable
internal fun ProxyAppListMoreActionsMenu(
    showSystemApps: Boolean,
    onAction: (ProxyAppListMoreAction) -> Unit,
) {
    IconDropdownMenu(
        symbol = MiuixIcons.Symbol.More,
        contentDescription = stringResource(R.string.common_more_actions),
        entries = listOf(
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_app_list_show_system_apps),
                selected = showSystemApps,
                action = ProxyAppListMoreAction.ToggleSystemApps,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_app_list_scan_china_apps),
                action = ProxyAppListMoreAction.ScanChinaApps,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_app_list_invert_selection),
                action = ProxyAppListMoreAction.InvertSelection,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_app_list_clear_selection),
                action = ProxyAppListMoreAction.ClearSelection,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.common_import_from_clipboard),
                action = ProxyAppListMoreAction.ImportClipboard,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.common_export_to_clipboard),
                action = ProxyAppListMoreAction.ExportClipboard,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_app_list_help),
                action = ProxyAppListMoreAction.Help,
            ),
        ),
        onAction = onAction,
    )
}

@Composable
internal fun ProxyAppListModeMenu(
    modes: List<String>,
    selectedIndex: Int,
    requiresGlobalProxyAppMode: Boolean,
    onSelectedIndexChange: (Int) -> Unit,
) {
    val hapticFeedback = LocalHapticFeedback.current
    MenuButton(
        symbol = MiuixIcons.Symbol.Tune,
        contentDescription = stringResource(R.string.proxy_app_list_mode),
    ) { popup, anchor, icon ->
        // MenuButton mounts on demand. Start closed so MIUIX can animate from the icon.
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { ready = true }
        GlassTransformPopup(
            show = ready && popup.expanded,
            onDismissRequest = popup::dismiss,
            modifier = popup.surfaceModifier,
            anchor = anchor,
            anchorContent = icon,
            backdrop = LocalPageBackdrop.current,
            visuals = menuPopupVisuals(),
        ) {
            modes.forEachIndexed { index, mode ->
                // Keep unavailable modes tappable so an attempt can show a brief tip.
                GlassPopupItem(
                    text = mode,
                    selected = selectedIndex == index,
                    modifier = Modifier.graphicsLayer {
                        alpha = if (requiresGlobalProxyAppMode && index != ProxyAppListModeGlobal) 0.38f else 1f
                    },
                    onClick = {
                        popup.dismiss()
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSelectedIndexChange(index)
                    },
                )
            }
        }
    }
}

@Composable
internal fun <T> AppPackageLists(
    apps: List<T>,
    selectedApps: List<T>?,
    key: (T) -> String,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    showEmpty: Boolean = true,
    itemContent: @Composable (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showSelected = maxWidth >= SinglePaneWidth
        Row(Modifier.fillMaxSize()) {
            AppPackageList(
                apps = apps,
                key = key,
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
                showEmpty = showEmpty,
                itemContent = itemContent,
            )
            if (selectedApps != null && showSelected) {
                AppPackageList(
                    apps = selectedApps,
                    key = key,
                    contentPadding = contentPadding,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    title = stringResource(R.string.proxy_app_list_selected_apps, selectedApps.size),
                    showEmpty = showEmpty,
                    itemContent = itemContent,
                )
            }
        }
    }
}

@Composable
private fun <T> AppPackageList(
    apps: List<T>,
    key: (T) -> String,
    contentPadding: PaddingValues,
    modifier: Modifier,
    scrollBehavior: ScrollBehavior? = null,
    title: String? = null,
    showEmpty: Boolean = true,
    itemContent: @Composable (T) -> Unit,
) {
    val listState = rememberLazyListState()
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = if (scrollBehavior != null) Modifier.pageScrollModifiers(scrollBehavior) else Modifier.fillMaxSize(),
            contentPadding = pageListPadding(contentPadding),
            verticalArrangement = if (apps.isEmpty()) CenterListNotice else Arrangement.spacedBy(PageGap),
        ) {
            if (title != null) {
                item(key = "selected_apps_title", contentType = "title") {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.title4,
                        modifier = Modifier.padding(horizontal = PageGap, vertical = 8.dp),
                    )
                }
            }
            if (apps.isEmpty() && showEmpty) {
                item(key = "app_empty", contentType = "empty") { PageNotice() }
            } else {
                items(items = apps, key = key, contentType = { "app" }) { itemContent(it) }
            }
        }
        PageScrollBar(listState, contentPadding, scrollBehavior)
    }
}

@Composable
internal fun ProxyAppListLoadingState(modifier: Modifier) {
    Column(
        modifier = modifier.background(MiuixTheme.colorScheme.surface),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        InfiniteProgressIndicator(
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            size = 28.dp,
            strokeWidth = 2.dp,
            orbitingDotSize = 2.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.proxy_app_list_loading),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun ProxyAppListItemCard(
    app: AppPackageEntry,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val toggle = {
        if (enabled) {
            onCheckedChange(!checked)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGap),
        colors = CardDefaults.defaultColors(
            color = if (app.system) {
                MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)
            } else {
                MiuixTheme.colorScheme.surface
            },
        ),
        insideMargin = PaddingValues(14.dp),
        onClick = toggle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app = app, enabled = enabled)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.disabledOnSecondaryVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.body2,
                    color = if (enabled) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        MiuixTheme.colorScheme.disabledOnSecondaryVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Checkbox(
                state = ToggleableState(checked),
                onClick = toggle,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun AppIcon(
    app: AppPackageEntry,
    enabled: Boolean,
) {
    val iconSize = ANDROID_APP_ICON_SIZE_DP.dp
    val backgroundColor by animateColorAsState(
        targetValue = if (enabled) {
            MiuixTheme.colorScheme.primary.copy(alpha = if (app.system) 0.10f else 0.16f)
        } else {
            MiuixTheme.colorScheme.disabledOnSecondaryVariant.copy(alpha = 0.10f)
        },
        animationSpec = tween(180),
        label = "per-app-icon-background",
    )
    val appIconAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.42f,
        animationSpec = tween(180),
        label = "per-app-icon-alpha",
    )
    val appIconColorFilter = if (enabled) {
        null
    } else {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    Box(
        modifier = Modifier
            .size(iconSize)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ProxyAppIconRequest(
                packageName = app.packageName,
                sizePx = with(LocalDensity.current) { iconSize.roundToPx() },
            ),
            contentDescription = app.name,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = appIconAlpha
                },
            contentScale = ContentScale.Fit,
            colorFilter = appIconColorFilter,
        )
    }
}
