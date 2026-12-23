// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import ui.layout.LocalAdaptiveWindow
import app.R
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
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
            .padding(horizontal = LogEntryCardOuterPadding)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(CardDefaults.CornerRadius)),
        showIndication = true,
        onClick = onClick,
    ) {
        // Keep the minimum touch target inside the card even for single-line entries.
        val contentModifier = Modifier
            .heightIn(min = 48.dp)
            .wrapContentHeight()
            .padding(horizontal = LogEntryCardContentPadding, vertical = 12.dp)
        val aligned = showMetadata && LocalAdaptiveWindow.current.showTwoColumns &&
            LocalDensity.current.fontScale <= 1.3f
        val style = MiuixTheme.textStyles.body2
        val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        if (aligned) {
            Row(modifier = contentModifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(entry.time, modifier = Modifier.width(124.dp), style = style, color = color)
                Text(entry.level.uppercase(), modifier = Modifier.width(80.dp), style = style, color = color)
                Text(entry.message, modifier = Modifier.weight(1f), style = style, color = color)
            }
        } else {
            Text(entry.displayText(showMetadata), modifier = contentModifier, style = style, color = color)
        }
    }
}
