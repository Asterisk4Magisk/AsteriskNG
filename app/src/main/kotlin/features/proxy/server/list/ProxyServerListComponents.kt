// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onLongClick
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
import sh.calvin.reorderable.ReorderableCollectionItemScope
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
import ui.components.ReorderPreview
import ui.components.animateDraggedCardLift
import ui.components.draggedCardLift
import ui.components.longPressReorderDragHandle
import ui.components.menuPopupVisuals
import ui.components.toDropdownItems
import ui.isInDarkTheme
import ui.layout.LocalPageBackdrop
import ui.layout.PageGap
import ui.selectionTint

private val proxyServerLatencyNumberRegex = Regex("""\d+""")
private val ToolbarHeight = 68.dp
private val ToolbarButtonWidth = 72.dp
private val ToolbarSplitButtonWidth = 66.dp
private val ToolbarBottomGap = 24.dp
// Compact (multi-column) cards fit a two-line title, a 2dp gap and the protocol/latency row.
private val ProxyServerListCompactCardHeight = 80.dp
private val ProxyServerListCompactCardPadding = 10.dp
private val ProxyServerTestRowHeight = 24.dp
private val ProxyServerChipShape = RoundedCornerShape(8.dp)
internal val ProxyServerListFloatingToolbarReservedBottomPadding =
    ToolbarHeight + ToolbarBottomGap + PageGap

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
private fun proxyServerCardColor(selected: Boolean): Color {
    val surface = MiuixTheme.colorScheme.surface
    return if (selected) selectionTint().compositeOver(surface) else surface
}

@Composable
internal fun ReorderableCollectionItemScope.ProxyServerListItemCard(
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
    groupName: String?,
    compact: Boolean,
    isDragging: Boolean,
    reorderEnabled: Boolean,
    preview: ReorderPreview<*>,
) {
    val dragLift = animateDraggedCardLift(isDragging, label = "proxyServerDrag")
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
            modifier = Modifier.draggedCardLift(dragLift),
            reorderEnabled = reorderEnabled,
            preview = preview,
        )
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageGap)
            .draggedCardLift(dragLift)
            .longPressReorderDragHandle(this, reorderEnabled, preview),
        colors = CardDefaults.defaultColors(
            color = proxyServerCardColor(selected),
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProtocolChip(
                    text = displayText.protocol,
                    selected = selected,
                )
                if (latencyText.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = latencyText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = proxyServerLatencyColor(latencyText),
                    )
                }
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

private class CompactCardGesture {
    var dragging = false
    var released = false
}

@Composable
private fun ReorderableCollectionItemScope.ProxyServerListCompactItemCard(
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
    reorderEnabled: Boolean,
    preview: ReorderPreview<*>,
) {
    val actionMenu = remember { MenuPopupState() }
    var actionMenuOffset by remember { mutableStateOf(IntOffset.Zero) }
    val hapticFeedback = LocalHapticFeedback.current
    val gesture = remember { CompactCardGesture() }
    val currentPreview by rememberUpdatedState(preview)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(reorderEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    actionMenuOffset = down.position.round()
                    gesture.released = false
                    if (!reorderEnabled) {
                        awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    // Intercept a hold before either the card or the latency row treats it as a tap.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    if (!reorderEnabled || gesture.dragging) {
                        val up = currentEvent.changes.firstOrNull { it.changedToUp() } ?: return@awaitEachGesture
                        up.consume()
                        if (reorderEnabled) gesture.released = true else actionMenu.open()
                    }
                }
            }
            .longPressDraggableHandle(
                enabled = reorderEnabled,
                onDragStarted = {
                    gesture.dragging = true
                    currentPreview.onDragStarted()
                },
                onDragStopped = {
                    gesture.dragging = false
                    // The library also stops on cancellation and disposal.
                    currentPreview.onDragStopped(if (gesture.released) actionMenu::open else null)
                },
            ),
    ) {
        ProxyServerCompactCard(
            displayText = displayText,
            latencyText = latencyText,
            selected = selected,
            onSelect = onSelect,
            testing = testing,
            onTest = onTest,
            onLongPress = null,
            modifier = Modifier.semantics {
                onLongClick {
                    actionMenu.open()
                    true
                }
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
            val entry = proxyServerListCardMenuEntry(copyActions, onCopyAction, onEdit, onDelete)
            MenuPopup(enableTouchBlocking = actionMenu.expanded) {
                GlassIconDropdownMenu(
                    show = actionMenu.expanded,
                    onDismissRequest = actionMenu::dismiss,
                    modifier = actionMenu.surfaceModifier,
                    anchor = anchor,
                    anchorContent = {},
                    entry = entry,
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
    onLongPress: (() -> Unit)? = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(ProxyServerListCompactCardHeight)
            .semantics {
                isTraversalGroup = true
                this.selected = selected
            }
            // Clip the press indication and the background to the same MIUIX card outline.
            .squircleSurface(
                color = proxyServerCardColor(selected),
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
            Text(
                text = when {
                    testing -> stringResource(R.string.proxy_server_list_testing)
                    latencyText.isEmpty() -> stringResource(R.string.proxy_server_list_not_tested)
                    else -> latencyText
                },
                modifier = Modifier.padding(end = 8.dp),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = if (testing || latencyText.isEmpty()) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    proxyServerLatencyColor(latencyText)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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
private fun proxyServerListCardMenuEntry(
    copyActions: List<ProxyServerListCopyAction>,
    onCopyAction: (ProxyServerListCopyAction) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
): DropdownEntry {
    val hapticFeedback = LocalHapticFeedback.current
    return DropdownEntry(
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
    val buttonWidth by animateDpAsState(
        targetValue = if (running) ToolbarSplitButtonWidth else ToolbarButtonWidth,
        label = "proxyToolbarButtonWidth",
    )
    // Keep the icon positions fixed while the two hit areas meet at the midpoint.
    val iconInset = (ToolbarButtonWidth - buttonWidth).coerceAtLeast(0.dp)
    GlassFloatingToolbar(
        modifier = modifier.padding(bottom = bottomPadding),
        backdrop = LocalPageBackdrop.current,
        // Scaffold already offsets the floating toolbar by 4 dp.
        outSidePadding = PaddingValues(end = 32.dp, bottom = ToolbarBottomGap - 4.dp),
    ) {
        Row(
            modifier = Modifier.clip(RoundedCornerShape(50)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = running,
                enter = slideInHorizontally(initialOffsetX = { width -> width }) +
                    expandHorizontally(expandFrom = Alignment.End),
                exit = slideOutHorizontally(targetOffsetX = { width -> width }) +
                    shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                Box(
                    modifier = Modifier
                        .size(buttonWidth, ToolbarHeight)
                        .clickable(role = Role.Button, onClick = onRealConnectionTest)
                        .padding(start = iconInset),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        modifier = Modifier.size(26.dp),
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Stopwatch),
                        contentDescription = stringResource(R.string.proxy_server_list_real_connection_test),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(buttonWidth, ToolbarHeight)
                    .clickable(enabled = !serviceOperationInProgress, role = Role.Button, onClick = onToggleRunning)
                    .padding(end = iconInset),
                contentAlignment = Alignment.Center,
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
    onLongPress: (() -> Unit)?,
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
                .height(ProxyServerTestRowHeight)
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
