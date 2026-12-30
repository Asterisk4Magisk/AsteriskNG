// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchorValue
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.LocalPageBackdrop

@Composable
internal fun DeferredDropdownPreference(
    title: String,
    items: List<DropdownItem>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null,
) {
    var mounted by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val haptics = LocalHapticFeedback.current

    BasicComponent(
        title = title,
        summary = summary,
        role = Role.DropdownList,
        holdDownState = mounted,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            mounted = true
            expanded = true
        },
        endActions = {
            Row(
                modifier = Modifier.glassPopupAnchorValue(anchor).onGloballyPositioned { bounds = it.boundsInWindow() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = MiuixTheme.colorScheme.onSurfaceVariantActions
                Text(
                    text = items.getOrNull(selectedIndex)?.text.orEmpty(),
                    color = tint,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                )
                DropdownArrowEndAction(actionColor = tint)
            }
        },
    )
    if (!mounted) return
    var pendingIndex by remember { mutableStateOf<Int?>(null) }
    // Keep Save from reading the old value while a selection is waiting for dismissal.
    MenuPopup(enableTouchBlocking = expanded || pendingIndex != null) {
        val selection = pendingIndex ?: selectedIndex
        val entry = remember(items, selection) {
            DropdownEntry(
                items = items.mapIndexed { index, item ->
                    item.copy(selected = index == selection, onClick = { pendingIndex = index })
                },
            )
        }
        GlassDropdownPopup(
            entry = entry,
            show = expanded,
            onDismissRequest = { expanded = false },
            // Switching language or opening a second editor can move the anchor mid-transition.
            onDismissFinished = {
                if (!expanded) {
                    mounted = false
                    pendingIndex?.let(onSelectedIndexChange)
                }
            },
            anchor = anchor,
            anchorBounds = bounds,
            backdrop = LocalPageBackdrop.current,
            visuals = menuPopupVisuals(),
        )
    }
}
