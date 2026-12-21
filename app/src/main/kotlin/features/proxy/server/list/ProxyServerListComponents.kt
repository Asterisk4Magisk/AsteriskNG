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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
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
import features.proxy.server.display.displayProxyServerProtocolName
import app.modes.ProxyServerListLayoutAuto
import app.modes.ProxyServerListLayoutDouble
import app.modes.ProxyServerListLayoutMultiple
import app.modes.ProxyServerListLayoutSingle
import app.modes.ProxyServerListSortDefault
import app.modes.ProxyServerListSortLatency
import app.modes.ProxyServerListSortName
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.FloatingToolbar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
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
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import ui.components.MenuPopup
import ui.components.MenuPopupState
import ui.components.menuPopupVisuals
import ui.layout.LocalPageBackdrop
import ui.isInDarkTheme
import ui.components.IconDropdownMenu
import ui.components.IconDropdownMenuEntry
import ui.components.animateDraggedCardLift
import ui.components.draggedCardLift
import ui.components.toDropdownItems
import kotlin.math.floor
import kotlin.math.roundToInt

private val proxyServerLatencyNumberRegex = Regex("""\d+""")
private val ProxyServerListFloatingToolbarButtonSize = 52.dp
private val ProxyServerListFloatingToolbarVerticalPadding = 8.dp
private val ProxyServerListFloatingToolbarBottomSpacing = 16.dp
private val ProxyServerListFloatingToolbarContentGap = 12.dp
private val ProxyServerListGroupTabHeight = 36.dp
private val ProxyServerListGroupTabSpacing = 8.dp
// Compact (multi-column) cards fit a two-line title, a 2dp gap and the protocol/latency row.
private val ProxyServerListCompactCardHeight = 80.dp
private val ProxyServerListCompactCardPadding = 10.dp
private val ProxyServerTestRowHeight = 24.dp
private val ProxyServerChipShape = RoundedCornerShape(8.dp)
internal val ProxyServerListFloatingToolbarReservedBottomPadding =
    ProxyServerListFloatingToolbarButtonSize +
        ProxyServerListFloatingToolbarVerticalPadding +
        ProxyServerListFloatingToolbarVerticalPadding +
        ProxyServerListFloatingToolbarBottomSpacing +
        ProxyServerListFloatingToolbarContentGap

private data class ProxyServerListGroupTabBounds(
    val leftPx: Int,
    val widthPx: Int,
)

private fun linearInterpolate(start: Int, end: Int, fraction: Float): Int {
    return (start + (end - start) * fraction).roundToInt()
}

@Composable
internal fun ProxyServerListGroupTabs(
    groups: List<ProxyServerListGroupTabUi>,
    selectedGroupId: Int,
    pagerPage: Int,
    pagerOffsetFraction: Float,
    onGroupSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (groups.isEmpty()) return
    val density = LocalDensity.current
    val tabScrollState = rememberScrollState()
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var tabBounds by remember { mutableStateOf<Map<Int, ProxyServerListGroupTabBounds>>(emptyMap()) }
    val selectedIndex = groups.indexOfFirst { group -> group.id == selectedGroupId }
    val selectedBounds = tabBounds[selectedGroupId]
    val pagerPosition = (pagerPage + pagerOffsetFraction)
        .coerceIn(0f, groups.lastIndex.toFloat())
    val startIndex = floor(pagerPosition).toInt().coerceIn(0, groups.lastIndex)
    val endIndex = (startIndex + 1).coerceAtMost(groups.lastIndex)
    val indicatorStartBounds = tabBounds[groups[startIndex].id]
    val indicatorEndBounds = tabBounds[groups[endIndex].id] ?: indicatorStartBounds
    val indicatorFraction = pagerPosition - startIndex
    val indicatorLeftPx = if (indicatorStartBounds != null && indicatorEndBounds != null) {
        linearInterpolate(
            start = indicatorStartBounds.leftPx,
            end = indicatorEndBounds.leftPx,
            fraction = indicatorFraction,
        )
    } else {
        selectedBounds?.leftPx
    }
    val indicatorWidthPx = if (indicatorStartBounds != null && indicatorEndBounds != null) {
        linearInterpolate(
            start = indicatorStartBounds.widthPx,
            end = indicatorEndBounds.widthPx,
            fraction = indicatorFraction,
        )
    } else {
        selectedBounds?.widthPx
    }
    val indicatorOffset = with(density) { (indicatorLeftPx ?: 0).toDp() }
    val indicatorWidth = with(density) { (indicatorWidthPx ?: 0).toDp() }

    LaunchedEffect(selectedIndex, selectedBounds, viewportWidthPx) {
        if (selectedIndex < 0 || selectedBounds == null || viewportWidthPx <= 0) return@LaunchedEffect
        val visibleStart = tabScrollState.value
        val visibleEnd = visibleStart + viewportWidthPx
        val tabStart = selectedBounds.leftPx
        val tabEnd = selectedBounds.leftPx + selectedBounds.widthPx
        val targetScroll = when {
            tabStart < visibleStart -> tabStart
            tabEnd > visibleEnd -> tabEnd - viewportWidthPx
            else -> visibleStart
        }.coerceIn(0, tabScrollState.maxValue)
        if (targetScroll != visibleStart) {
            tabScrollState.animateScrollTo(targetScroll)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .onSizeChanged { size -> viewportWidthPx = size.width }
            .horizontalScroll(tabScrollState),
    ) {
        if (indicatorWidthPx != null && indicatorWidthPx > 0) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .height(ProxyServerListGroupTabHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(ProxyServerListGroupTabSpacing),
        ) {
            groups.forEach { group ->
                val selected = group.id == selectedGroupId
                val tabText = "${group.name} (${group.serverCount})"
                val interactionSource = remember(group.id) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .height(ProxyServerListGroupTabHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            onGroupSelected(group.id)
                        }
                        .onGloballyPositioned { coordinates ->
                            val leftPx = coordinates.positionInParent().x.roundToInt()
                            val bounds = ProxyServerListGroupTabBounds(
                                leftPx = leftPx,
                                widthPx = coordinates.size.width,
                            )
                            if (tabBounds[group.id] != bounds) {
                                tabBounds = tabBounds + (group.id to bounds)
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tabText,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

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
        contentDescription = stringResource(R.string.proxy_server_list_more),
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
            .padding(bottom = 12.dp)
            .draggedCardLift(dragLift)
            .then(dragModifier),
        colors = CardDefaults.defaultColors(
            color = if (selected) {
                MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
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
            .height(ProxyServerListCompactCardHeight)
            .semantics {
                isTraversalGroup = true
                this.selected = selected
            }
            // Clip the press indication and the background to the same MIUIX card outline.
            .squircleSurface(
                color = if (selected) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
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
    Box(
        modifier = modifier.padding(
            end = 20.dp,
            bottom = bottomPadding + ProxyServerListFloatingToolbarBottomSpacing,
        ),
    ) {
        FloatingToolbar(
            color = MiuixTheme.colorScheme.primary,
            cornerRadius = 32.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = ProxyServerListFloatingToolbarVerticalPadding),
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
                            tint = MiuixTheme.colorScheme.onPrimary,
                        )
                    }
                }
                IconButton(
                    modifier = Modifier.size(ProxyServerListFloatingToolbarButtonSize),
                    onClick = {
                        if (!serviceOperationInProgress) {
                            onToggleRunning()
                        }
                    },
                ) {
                    Icon(
                        modifier = Modifier.size(26.dp),
                        painter = rememberSymbolPainter(if (running) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play),
                        contentDescription = if (running) {
                            stringResource(R.string.proxy_server_list_stop_proxy)
                        } else {
                            stringResource(R.string.proxy_server_list_start_proxy)
                        },
                        tint = MiuixTheme.colorScheme.onPrimary.copy(
                            alpha = if (serviceOperationInProgress) 0.45f else 1f,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProxyServerListEmptyState(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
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
