// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.PageGap
import ui.selectionTint

@Composable
internal fun PageTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val selected = selectionTint()
    // Animate only the opacity. Interpolating from transparent black darkens the transition.
    val unselected = selected.copy(alpha = 0f)
    BoxWithConstraints(modifier.padding(horizontal = PageGap)) {
        val width = maxOf(maxWidth, 96.dp * density.fontScale.coerceAtLeast(1f) * tabs.size)
        val index = selectedIndex.coerceIn(tabs.indices)
        val target = with(density) { (width / tabs.size * (index + 0.5f) - maxWidth / 2).roundToPx() }
        LaunchedEffect(target, width) {
            scroll.animateScrollTo(target.coerceAtLeast(0))
        }
        GlassTabRow(
            tabs = tabs,
            selectedIndex = index,
            onSelect = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onSelect(it)
            },
            backdrop = null,
            modifier = Modifier.horizontalScroll(scroll).width(width),
            surfaceAlpha = 0f,
            shadow = null,
            colors = GlassTabRowDefaults.primaryColors(
                selectedContainerColor = selected,
                containerColor = unselected,
            ).copy(
                selectedContentColor = MiuixTheme.colorScheme.primary,
                restingContainerColor = unselected,
                restingStrokeAlpha = 0f,
            ),
        )
    }
}
