// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.logs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import ui.layout.LocalAdaptiveWindow
import app.R
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val LogEntryCardOuterPadding = 12.dp
private val LogEntryCardContentPadding = 14.dp

@Composable
internal fun LogOutputTitle() {
    SmallTitle(
        text = stringResource(R.string.logs_output),
        modifier = Modifier.padding(horizontal = LogEntryCardOuterPadding),
        insideMargin = PaddingValues(horizontal = LogEntryCardContentPadding, vertical = 8.dp),
    )
}

@Composable
internal fun LogEmptyCard(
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
            text = stringResource(R.string.common_empty),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun LogEntryCard(
    entry: CoreLogEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showMetadata: Boolean = false,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = LogEntryCardOuterPadding)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = LogEntryCardContentPadding, vertical = 12.dp),
    ) {
        val aligned = showMetadata && LocalAdaptiveWindow.current.showTwoColumns &&
            LocalDensity.current.fontScale <= 1.3f
        val style = MiuixTheme.textStyles.body2
        val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        if (aligned) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(entry.time, modifier = Modifier.width(124.dp), style = style, color = color)
                Text(entry.level.uppercase(), modifier = Modifier.width(80.dp), style = style, color = color)
                Text(entry.message, modifier = Modifier.weight(1f), style = style, color = color)
            }
        } else {
            Text(entry.displayText(showMetadata), style = style, color = color)
        }
    }
}
