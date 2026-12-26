// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import app.R
import app.modes.ProxyServerListLayoutAuto
import app.modes.ProxyServerListLayoutDouble
import app.modes.ProxyServerListLayoutMultiple
import app.modes.ProxyServerListLayoutSingle
import app.modes.ProxyServerListSortDefault
import app.modes.ProxyServerListSortLatency
import app.modes.ProxyServerListSortName
import features.proxy.server.display.displayProxyServerProtocolName
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.components.IconDropdownMenu
import ui.components.IconDropdownMenuEntry
import ui.components.MenuPopup
import ui.components.MenuPopupState
import ui.components.animateDraggedCardLift
import ui.components.draggedCardLift
import ui.components.menuPopupVisuals
import ui.components.toDropdownItems
import ui.isInDarkTheme
import ui.layout.LocalPageBackdrop
import ui.layout.PageGap

private val proxyServerLatencyNumberRegex = Regex("""\d+""")
private val ProxyServerListFloatingToolbarButtonSize = 48.dp
private val ToolbarInset = 4.dp
// Compact (multi-column) cards fit a two-line title, a 2dp gap and the protocol/latency row.
private val ProxyServerListCompactCardHeight = 80.dp
private val ProxyServerListCompactCardPadding = 10.dp
private val ProxyServerTestRowHeight = 24.dp
private val ProxyServerChipShape = RoundedCornerShape(8.dp)
// The scaffold offset (4 dp) and toolbar inset (8 dp) make up the lower gap.
internal val ProxyServerListFloatingToolbarReservedBottomPadding =
    ProxyServerListFloatingToolbarButtonSize + ToolbarInset * 2 + PageGap * 2

@Composable
internal fun ProxyServerListAddMenu(
    onAction: (ProxyServerListAddAction) -> Unit,
) {
    IconDropdownMenu(
        symbol = MiuixIcons.Symbol.Add,
        contentDescription = stringResource(R.string.proxy_server_list_add),
        entries = proxyServerListAddMenuEntries(),
        onAction = onAction,
    )
}

@Composable
internal fun ProxyServerListToolsMenu(
    layout: Int,
    sort: Int,
    selectionOnly: Boolean,
    onAction: (ProxyServerListToolAction) -> Unit,
) {
    IconDropdownMenu(
        symbol = MiuixIcons.Symbol.More,
        contentDescription = stringResource(R.string.common_more_actions),
        entries = if (selectionOnly) {
            proxyServerSelectionMenuEntries(layout = null, sort = sort)
        } else {
            proxyServerListToolMenuEntries(layout, sort)
        },
        onAction = onAction,
    )
}

@Composable
internal fun ProxyServerListItemCard(
    latency: String,
    testing: Boolean,
    onTest: () -> Unit,
    displayText: ProxyServerListItemDisplayText,
    selected: Boolean,
    onSelect: () -> Unit,
    copyActions: List<ProxyServerListCopyAction>,
    onCopyAction: (ProxyServerListCopyAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    groupName: String? = null,
    compact: Boolean = false,
    isDragging: Boolean = false,
    dragModifier: Modifier = Modifier,
) {
    val latencyText = latency.trim()
    if (compact) {
        ProxyServerListCompactItemCard(
            latencyText = latencyText,
            testing = testing,
            onTest = onTest,
            displayText = displayText,
            selected = selected,
            onSelect = onSelect,
            copyActions = copyActions,
            onCopyAction = onCopyAction,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = modifier,
            isDragging = isDragging,
            dragModifier = dragModifier,
        )
    } else {
        ProxyServerListExpandedItemCard(
            testing = testing,
            latencyText = latencyText,
            displayText = displayText,
            selected = selected,
            onSelect = onSelect,
            copyActions = copyActions,
            onCopyAction = onCopyAction,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = modifier,
            groupName = groupName,
            isDragging = isDragging,
            dragModifier = dragModifier,
        )
    }
}

@Composable
private fun ProxyServerListExpandedItemCard(
    testing: Boolean,
    latencyText: String,
    displayText: ProxyServerListItemDisplayText,
    selected: Boolean,
    onSelect: () -> Unit,
    copyActions: List<ProxyServerListCopyAction>,
    onCopyAction: (ProxyServerListCopyAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
    groupName: String?,
    isDragging: Boolean,
    dragModifier: Modifier,
) {
    val dragLift = animateDraggedCardLift(isDragging, label = "proxyServerDrag")

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .draggedCardLift(dragLift)
            .then(dragModifier),
        colors = CardDefaults.defaultColors(
            color = if (selected) {
                MiuixTheme.colorScheme.primaryContainer
            } else {
                MiuixTheme.colorScheme.surface
            },
        ),
        insideMargin = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 10.dp),
        onClick = onSelect,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayText.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = displayText.summary,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (groupName != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = groupName,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProtocolChip(text = displayText.protocol, selected = selected)
                Spacer(Modifier.width(8.dp))
                LatencyLabel(testing, latencyText)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconDropdownMenu(
                    symbol = MiuixIcons.Symbol.Copy,
                    contentDescription = stringResource(R.string.common_share),
                    entries = proxyServerListCopyMenuEntries(copyActions),
                    onAction = onCopyAction,
                )
                IconButton(onClick = onEdit) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                        contentDescription = stringResource(R.string.common_edit),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                        contentDescription = stringResource(R.string.common_delete),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProxyServerListCompactItemCard(
    latencyText: String,
    testing: Boolean,
    onTest: () -> Unit,
    displayText: ProxyServerListItemDisplayText,
    selected: Boolean,
    onSelect: () -> Unit,
    copyActions: List<ProxyServerListCopyAction>,
    onCopyAction: (ProxyServerListCopyAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
    isDragging: Boolean,
    dragModifier: Modifier,
) {
    val actionMenu = remember { MenuPopupState() }
    var actionMenuOffset by remember { mutableStateOf(IntOffset.Zero) }
    val hapticFeedback = LocalHapticFeedback.current
    val dragLift = animateDraggedCardLift(isDragging, label = "proxyServerCompactDrag")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .draggedCardLift(dragLift)
            .then(dragModifier)
            .pointerInput(Unit) {
                // Both touch targets open the same menu at the original press position.
                awaitEachGesture {
                    actionMenuOffset = awaitFirstDown(pass = PointerEventPass.Initial).position.round()
                }
            },
    ) {
        ProxyServerCompactCard(
            displayText = displayText,
            latencyText = latencyText,
            selected = selected,
            onSelect = onSelect,
            testing = testing,
            onTest = onTest,
            onLongPress = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                actionMenu.open()
            },
        )
        if (actionMenu.mounted) {
            val anchor = rememberGlassPopupAnchor()
            // Keep the radius constant so the closing spring can't overshoot below zero.
            Box(
                Modifier
                    .offset { actionMenuOffset }
                    .size(1.dp)
                    .glassPopupAnchor(anchor, cornerRadius = GlassPopupDefaults.CornerRadius),
            )
            val entries = proxyServerListCardMenuEntries(copyActions, onCopyAction, onEdit, onDelete)
            MenuPopup(actionMenu) {
                GlassIconDropdownMenu(
                    show = actionMenu.expanded,
                    onDismissRequest = actionMenu::dismiss,
                    modifier = actionMenu.surfaceModifier,
                    anchor = anchor,
                    anchorContent = {},
                    entries = entries,
                    backdrop = LocalPageBackdrop.current,
                    visuals = menuPopupVisuals(),
                    horizontalAlignment = Alignment.Start,
                )
            }
        }
    }
}

@Composable
internal fun ProxyServerCompactCard(
    displayText: ProxyServerListItemDisplayText,
    latencyText: String,
    selected: Boolean,
    onSelect: () -> Unit,
    testing: Boolean,
    onTest: () -> Unit,
    modifier: Modifier = Modifier,
    // Consume holds in the selection sheet without selecting or testing on release.
    onLongPress: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(ProxyServerListCompactCardHeight * LocalDensity.current.fontScale.coerceAtLeast(1f))
            .semantics {
                isTraversalGroup = true
                this.selected = selected
            }
            // Clip the press indication and the background to the same MIUIX card outline.
            .squircleSurface(
                color = if (selected) {
                    MiuixTheme.colorScheme.primaryContainer
                } else {
                    MiuixTheme.colorScheme.surface
                },
                cornerRadius = CardDefaults.CornerRadius,
            )
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onLongPress,
                hapticFeedbackEnabled = false,
            )
            .padding(ProxyServerListCompactCardPadding),
    ) {
        Text(
            text = displayText.title,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        ProxyServerProtocolRow(testing, onTest, onLongPress) {
            ProtocolChip(
                text = displayText.protocol.displayProxyServerProtocolName(compact = true),
                modifier = Modifier.weight(1f).wrapContentWidth(Alignment.Start),
                compact = true,
                selected = selected,
            )
            LatencyLabel(testing, latencyText)
        }
    }
}

@Composable
private fun LatencyLabel(testing: Boolean, latencyText: String) {
    Text(
        text = when {
            testing -> stringResource(R.string.proxy_server_list_testing)
            latencyText.isEmpty() -> stringResource(R.string.proxy_server_list_not_tested)
            else -> latencyText
        },
        modifier = Modifier.padding(end = 8.dp),
        style = MiuixTheme.textStyles.body2,
        color = if (testing || latencyText.isEmpty()) MiuixTheme.colorScheme.onSurfaceVariantSummary
            else proxyServerLatencyColor(latencyText),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun proxyServerListCopyMenuEntries(
    actions: List<ProxyServerListCopyAction>,
): List<IconDropdownMenuEntry<ProxyServerListCopyAction>> {
    return actions.map { action ->
        IconDropdownMenuEntry(
            title = when (action) {
                ProxyServerListCopyAction.QrCode -> stringResource(R.string.proxy_server_copy_qr_code)
                ProxyServerListCopyAction.Url -> stringResource(R.string.proxy_server_copy_url)
                ProxyServerListCopyAction.FullJson -> stringResource(R.string.proxy_server_copy_full_json)
            },
            action = action,
        )
    }
}

@Composable
private fun proxyServerListCardMenuEntries(
    copyActions: List<ProxyServerListCopyAction>,
    onCopyAction: (ProxyServerListCopyAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
): List<DropdownEntry> {
    val hapticFeedback = LocalHapticFeedback.current
    return listOf(
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = stringResource(R.string.common_share),
                    children = proxyServerListCopyMenuEntries(copyActions).toDropdownItems(hapticFeedback, onCopyAction),
                ),
                DropdownItem(
                    text = stringResource(R.string.common_edit),
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onEdit()
                    },
                ),
                DropdownItem(
                    text = stringResource(R.string.common_delete),
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDelete()
                    },
                ),
            ),
        ),
    )
}

@Composable
internal fun ProxyServerListFloatingToolbar(
    running: Boolean,
    serviceOperationInProgress: Boolean,
    bottomPadding: Dp,
    onToggleRunning: () -> Unit,
    onRealConnectionTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassFloatingToolbar(
        modifier = modifier.padding(bottom = bottomPadding),
        backdrop = LocalPageBackdrop.current,
    ) {
        Row(
            modifier = Modifier.padding(ToolbarInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = running,
                enter = slideInHorizontally(initialOffsetX = { width -> width }) +
                    expandHorizontally(expandFrom = Alignment.End),
                exit = slideOutHorizontally(targetOffsetX = { width -> width }) +
                    shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                IconButton(
                    modifier = Modifier.size(ProxyServerListFloatingToolbarButtonSize),
                    onClick = onRealConnectionTest,
                ) {
                    Icon(
                        modifier = Modifier.size(26.dp),
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Stopwatch),
                        contentDescription = stringResource(R.string.proxy_server_list_real_connection_test),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(
                modifier = Modifier.size(ProxyServerListFloatingToolbarButtonSize),
                enabled = !serviceOperationInProgress,
                onClick = onToggleRunning,
            ) {
                Icon(
                    modifier = Modifier.size(26.dp),
                    painter = rememberSymbolPainter(if (running) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play),
                    contentDescription = if (running) {
                        stringResource(R.string.proxy_server_list_stop_proxy)
                    } else {
                        stringResource(R.string.proxy_server_list_start_proxy)
                    },
                    tint = MiuixTheme.colorScheme.primary.copy(
                        alpha = if (serviceOperationInProgress) 0.45f else 1f,
                    ),
                )
            }
        }
    }
    }

@Composable
private fun proxyServerLatencyColor(text: String): Color {
    val latency = proxyServerLatencyNumberRegex.find(text)?.value?.toLongOrNull()
    val darkTheme = isInDarkTheme()
    val handshakeUnsupportedText = stringResource(R.string.proxy_server_list_latency_handshake_unsupported)
    return when {
        text.isBlank() || text == handshakeUnsupportedText -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        latency == null -> if (darkTheme) Color(0xFFF12522) else Color(0xFFE94634)
        latency < 100 -> if (darkTheme) Color(0xFF6BD58A) else Color(0xFF128A3C)
        latency < 200 -> if (darkTheme) Color(0xFFFFC857) else Color(0xFFD18A00)
        latency < 300 -> if (darkTheme) Color(0xFFFF9B63) else Color(0xFFE06400)
        else -> if (darkTheme) Color(0xFFF12522) else Color(0xFFE94634)
    }
}

@Composable
private fun ProxyServerProtocolRow(
    testing: Boolean,
    onTest: () -> Unit,
    onLongPress: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    // Keep the test target inside the row. The surrounding card padding selects the node.
    val viewConfiguration = LocalViewConfiguration.current
    val rowViewConfiguration = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val minimumTouchTargetSize = DpSize(ProxyServerTestRowHeight, ProxyServerTestRowHeight)
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalViewConfiguration provides rowViewConfiguration) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ProxyServerTestRowHeight * LocalDensity.current.fontScale.coerceAtLeast(1f))
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.proxy_server_list_real_connection_test),
                    onClick = { if (!testing) onTest() },
                    onLongClick = onLongPress,
                    hapticFeedbackEnabled = false,
                )
                .wrapContentHeight()
                .clip(ProxyServerChipShape)
                .indication(interactionSource, LocalIndication.current),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun ProtocolChip(
    text: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    selected: Boolean = false,
) {
    val color = MiuixTheme.colorScheme.primary
    Box(
        modifier = modifier
            .background(
                color = if (selected) color else color.copy(alpha = 0.14f),
                shape = ProxyServerChipShape,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            fontSize = if (compact) 10.sp else 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun proxyServerListAddMenuEntries() = listOf(
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_scan_qr_code), ProxyServerListAddAction.ScanQrCode),
    IconDropdownMenuEntry(stringResource(R.string.common_import_from_clipboard), ProxyServerListAddAction.Clipboard),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_import_file), ProxyServerListAddAction.File),
    IconDropdownMenuEntry(
        title = stringResource(R.string.proxy_server_list_manual_input),
        children = proxyServerListManualInputMenuEntries(),
    ),
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_add_strategy_group),
        ProxyServerListAddAction.StrategyGroup,
    ),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_chain_proxy), ProxyServerListAddAction.ChainProxy),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_custom), ProxyServerListAddAction.Custom),
)

@Composable
private fun proxyServerListManualInputMenuEntries() = listOf(
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_http), ProxyServerListAddAction.HTTP),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_vmess), ProxyServerListAddAction.VMess),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_vless), ProxyServerListAddAction.VLESS),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_trojan), ProxyServerListAddAction.Trojan),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_shadowsocks), ProxyServerListAddAction.Shadowsocks),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_socks), ProxyServerListAddAction.Socks),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_hysteria2), ProxyServerListAddAction.Hysteria2),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_wireguard), ProxyServerListAddAction.Wireguard),
    IconDropdownMenuEntry(stringResource(R.string.proxy_server_list_add_masque), ProxyServerListAddAction.Masque),
)

@Composable
private fun proxyServerListToolMenuEntries(
    layout: Int,
    sort: Int,
): List<IconDropdownMenuEntry<ProxyServerListToolAction>> = listOf(
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_restart_service),
        ProxyServerListToolAction.RestartService,
    ),
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_update_subscriptions),
        ProxyServerListToolAction.UpdateSubscriptions,
    ),
) + proxyServerSelectionMenuEntries(layout, sort) + listOf(
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_copy_all_urls),
        ProxyServerListToolAction.CopyAllUrls,
    ),
    IconDropdownMenuEntry(
        title = stringResource(R.string.proxy_server_list_delete_proxy_servers),
        children = listOf(
            IconDropdownMenuEntry(
                stringResource(R.string.proxy_server_list_delete_duplicates),
                ProxyServerListToolAction.DeleteDuplicateServers,
            ),
            IconDropdownMenuEntry(
                stringResource(R.string.proxy_server_list_delete_invalid),
                ProxyServerListToolAction.DeleteInvalidServers,
            ),
            IconDropdownMenuEntry(
                stringResource(R.string.proxy_server_list_delete_all),
                ProxyServerListToolAction.DeleteAllServers,
            ),
        ),
    ),
)

@Composable
private fun proxyServerSelectionMenuEntries(
    layout: Int?,
    sort: Int,
): List<IconDropdownMenuEntry<ProxyServerListToolAction>> = listOfNotNull(
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_latency_test),
        ProxyServerListToolAction.TestLatency,
    ),
    IconDropdownMenuEntry(
        stringResource(R.string.proxy_server_list_real_connection_test),
        ProxyServerListToolAction.TestRealConnection,
    ),
    if (layout == null) null else IconDropdownMenuEntry(
        title = stringResource(R.string.proxy_server_list_option_layout),
        children = listOf(
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_layout_auto),
                action = ProxyServerListToolAction.SetLayoutAuto,
                selected = layout == ProxyServerListLayoutAuto,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_layout_single),
                action = ProxyServerListToolAction.SetLayoutSingle,
                selected = layout == ProxyServerListLayoutSingle,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_layout_double),
                action = ProxyServerListToolAction.SetLayoutDouble,
                selected = layout == ProxyServerListLayoutDouble,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_layout_multiple),
                action = ProxyServerListToolAction.SetLayoutMultiple,
                selected = layout == ProxyServerListLayoutMultiple,
            ),
        ),
    ),
    IconDropdownMenuEntry(
        title = stringResource(R.string.proxy_server_list_option_sort),
        children = listOf(
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_sort_default),
                action = ProxyServerListToolAction.SetSortDefault,
                selected = sort == ProxyServerListSortDefault,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_sort_name),
                action = ProxyServerListToolAction.SetSortName,
                selected = sort == ProxyServerListSortName,
            ),
            IconDropdownMenuEntry(
                title = stringResource(R.string.proxy_server_list_option_sort_latency),
                action = ProxyServerListToolAction.SetSortLatency,
                selected = sort == ProxyServerListSortLatency,
            ),
        ),
    ),
)
