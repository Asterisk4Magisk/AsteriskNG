// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
    MenuButton(symbol, contentDescription, modifier, renderInRootScaffold) { show, dismiss, anchor, icon ->
        GlassIconDropdownMenu(
            show = show,
            onDismissRequest = dismiss,
            anchor = anchor,
            anchorContent = icon,
            entries = listOf(DropdownEntry(items = entries.toDropdownItems(hapticFeedback, onAction))),
            backdrop = LocalPageBackdrop.current,
        )
    }
}

@Composable
internal fun MenuButton(
    symbol: VariableSymbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
    renderInRootScaffold: Boolean = true,
    menu: @Composable BoxScope.(Boolean, () -> Unit, GlassPopupAnchor, @Composable () -> Unit) -> Unit,
) {
    val expanded = remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val topBar = LocalPageTopBar.current
    val focusManager = LocalFocusManager.current
    val open = {
        if (topBar?.searchFocused == true) focusManager.clearFocus()
        expanded.value = true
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
    MenuPopup(expanded, renderInRootScaffold) { show, dismiss ->
        menu(show, dismiss, anchor) { icon(Modifier) }
    }
}

@Composable
internal fun MenuPopup(
    expanded: MutableState<Boolean>,
    renderInRootScaffold: Boolean = true,
    content: @Composable BoxScope.(Boolean, () -> Unit) -> Unit,
) {
    if (!expanded.value) return
    val backdrop = if (renderInRootScaffold) LocalPageBackdrop.current else LocalPageTopBar.current?.backdrop
    PopupLayout(
        visible = expanded,
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        renderInRootScaffold = renderInRootScaffold,
    ) {
        CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
            Box(Modifier.fillMaxSize()) {
                content(expanded.value) { expanded.value = false }
            }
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
