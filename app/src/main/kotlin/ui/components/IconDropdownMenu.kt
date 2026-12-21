// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import ui.layout.LocalPageBackdrop
import ui.layout.LocalPageTopBar

internal data class IconDropdownMenuEntry<T>(
    val title: String,
    val action: T? = null,
    val selected: Boolean = false,
    val children: List<IconDropdownMenuEntry<T>> = emptyList(),
)

@Composable
internal fun <T> IconDropdownMenu(
    symbol: VariableSymbol,
    contentDescription: String,
    entries: List<IconDropdownMenuEntry<T>>,
    onAction: (T) -> Unit,
    modifier: Modifier = Modifier,
    renderInRootScaffold: Boolean = true,
) {
    val hapticFeedback = LocalHapticFeedback.current
    MenuButton(symbol, contentDescription, modifier, renderInRootScaffold) { popup, anchor, icon ->
        GlassIconDropdownMenu(
            show = popup.expanded,
            onDismissRequest = popup::dismiss,
            modifier = popup.surfaceModifier,
            anchor = anchor,
            anchorContent = icon,
            entries = listOf(DropdownEntry(items = entries.toDropdownItems(hapticFeedback, onAction))),
            backdrop = LocalPageBackdrop.current,
            visuals = menuPopupVisuals(),
        )
    }
}

@Composable
internal fun MenuButton(
    symbol: VariableSymbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
    renderInRootScaffold: Boolean = true,
    menu: @Composable BoxScope.(MenuPopupState, GlassPopupAnchor, @Composable () -> Unit) -> Unit,
) {
    val popup = remember { MenuPopupState() }
    val anchor = rememberGlassPopupAnchor()
    val topBar = LocalPageTopBar.current
    val focusManager = LocalFocusManager.current
    val open = {
        if (topBar?.searchFocused == true) focusManager.clearFocus()
        popup.open()
    }
    val icon: @Composable (Modifier) -> Unit = { iconModifier ->
        Icon(
            painter = rememberSymbolPainter(symbol),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onBackground,
            modifier = if (topBar == null) iconModifier else iconModifier.size(26.dp),
        )
    }
    if (topBar != null) {
        GlassIconButton(
            modifier = modifier.glassPopupAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2, floating = true),
            onClick = open,
        ) {
            icon(Modifier.glassPopupAnchorContent(anchor))
        }
    } else {
        IconButton(
            modifier = modifier.glassPopupAnchor(anchor, cornerRadius = 20.dp),
            onClick = open,
        ) {
            icon(Modifier.glassPopupAnchorContent(anchor))
        }
    }
    MenuPopup(popup, renderInRootScaffold) {
        menu(popup, anchor) { icon(Modifier) }
    }
}

// MIUIX keeps the surface attached throughout its closing animation. Keep the host and
// the anchor alive until then, even after the menu has stopped accepting input.
internal class MenuPopupState {
    var expanded by mutableStateOf(false)
        private set
    private var attached by mutableStateOf(false)
    val mounted: Boolean get() = expanded || attached
    val surfaceModifier: Modifier = SurfaceElement(this)

    fun open() { expanded = true }
    fun dismiss() { expanded = false }

    private data class SurfaceElement(val state: MenuPopupState) : ModifierNodeElement<SurfaceNode>() {
        override fun create() = SurfaceNode(state)
        override fun update(node: SurfaceNode) {
            if (node.isAttached) {
                node.state.attached = false
                state.attached = true
            }
            node.state = state
        }

        override fun InspectorInfo.inspectableProperties() {
            name = "menuPopupSurface"
        }
    }

    private class SurfaceNode(var state: MenuPopupState) : Modifier.Node() {
        override fun onAttach() { state.attached = true }
        override fun onDetach() { state.attached = false }
    }
}

@Composable
internal fun MenuPopup(
    popup: MenuPopupState,
    renderInRootScaffold: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!popup.mounted) return
    val backdrop = if (renderInRootScaffold) LocalPageBackdrop.current else LocalPageTopBar.current?.backdrop
    PopupLayout(
        visible = remember { mutableStateOf(true) },
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
        renderInRootScaffold = renderInRootScaffold,
    ) {
        CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

internal fun <T> List<IconDropdownMenuEntry<T>>.toDropdownItems(
    hapticFeedback: HapticFeedback,
    onAction: (T) -> Unit,
): List<DropdownItem> {
    return map { entry ->
        DropdownItem(
            text = entry.title,
            selected = entry.selected,
            onClick = entry.action?.let { action ->
                {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    onAction(action)
                }
            },
            children = entry.children.takeIf { it.isNotEmpty() }?.toDropdownItems(hapticFeedback, onAction),
        )
    }
}
