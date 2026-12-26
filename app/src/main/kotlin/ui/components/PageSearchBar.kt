// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBarDefaults
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.hasFocusReassignBug
import ui.layout.LocalPageTopBar
import ui.layout.PageGap

@Composable
internal fun PageSearchBar(
    searchValue: String,
    onSearchValueChange: (String) -> Unit,
    label: String,
) {
    val topBar = checkNotNull(LocalPageTopBar.current)
    val focusManager = LocalFocusManager.current
    val backdrop = topBar.backdrop
    val [expanded, setExpanded] = remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (topBar.searchFocused) focusManager.clearFocus(force = true)
    }
    if (topBar.searchFocused) {
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val imeVisible = WindowInsets.isImeVisible
        var imeWasVisible by remember { mutableStateOf(false) }
        LaunchedEffect(windowFocused, imeVisible) {
            if (!windowFocused || (imeWasVisible && !imeVisible)) {
                focusManager.clearFocus()
            }
            imeWasVisible = imeVisible
        }
    }

    val glass = if (backdrop != null) {
        Modifier.glassPanel(
            backdrop = backdrop,
            shape = remember { GlassShape(SearchBarDefaults.InputFieldMinHeight / 2) },
            material = GlassSearchOverlayDefaults.material(),
            stroke = GlassSearchOverlayDefaults.stroke(),
            shadow = GlassSearchOverlayDefaults.shadow(),
            shading = false,
        )
    } else {
        Modifier
    }
    // On API 26–27 only the idle field may expand on tap. Recreate it on blur so MIUIX
    // cannot restore focus to the outgoing editor or clear the retained query on collapse.
    key(expanded) {
        InputField(
            query = searchValue,
            onQueryChange = onSearchValueChange,
            onSearch = { focusManager.clearFocus() },
            expanded = expanded,
            onExpandedChange = { if (hasFocusReassignBug && !expanded) setExpanded(it) },
            label = label,
            color = if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .padding(horizontal = SearchBarDefaults.InsideMargin.width)
                .padding(vertical = PageGap)
                .then(glass)
                .onFocusChanged {
                    if (topBar.searchFocused && !it.isFocused) setExpanded(false)
                    topBar.searchFocused = it.isFocused
                },
        )
    }
}
