// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.isInDarkTheme
import ui.layout.LocalPageBackdrop
import ui.layout.WithMenuHost

@Composable
internal fun menuPopupVisuals(): GlassPopupVisuals {
    val dark = isInDarkTheme()
    val tint = MiuixTheme.colorScheme.surfaceContainerHigh
    val material = remember(dark, tint) {
        GlassMaterials.puredThinGlass(dark).copy(
            blurRadius = 17.dp,
            third = GlassColorLayer(tint.copy(alpha = if (dark) 0.40f else 0.32f), GlassColorBlendMode.SrcOver),
        )
    }
    return GlassPopupDefaults.visuals(material = material, stroke = GlassNavigationBarDefaults.stroke())
}

@Composable
internal fun DropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    WithMenuHost {
        GlassDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
            backdrop = LocalPageBackdrop.current,
            renderInRootScaffold = false,
            visuals = menuPopupVisuals(),
        )
    }
}
