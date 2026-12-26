// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.R
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
internal fun NavigationIcon(
    onClick: () -> Unit,
    symbol: VariableSymbol,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val layoutDirection = LocalLayoutDirection.current
    GlassIconButton(
        modifier = modifier,
        onClick = onClick,
    ) {
        Icon(
            modifier = iconModifier.size(26.dp).graphicsLayer {
                if (symbol == MiuixIcons.Symbol.Back && layoutDirection == LayoutDirection.Rtl) scaleX = -1f
            },
            painter = rememberSymbolPainter(symbol),
            contentDescription = contentDescription,
            tint = colorScheme.onBackground,
        )
    }
}

@Composable
internal fun BackNavigationIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationIcon(
        onClick = onClick,
        symbol = MiuixIcons.Symbol.Back,
        contentDescription = stringResource(R.string.common_go_back),
        modifier = modifier,
    )
}
