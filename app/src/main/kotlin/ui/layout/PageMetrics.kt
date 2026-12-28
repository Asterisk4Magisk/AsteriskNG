// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.layout

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val PageGap = 12.dp
internal val SinglePaneWidth = 760.dp
internal val PageWidth = 1120.dp

@Composable
internal fun PageNotice(
    text: String = stringResource(R.string.common_empty),
) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGap, vertical = 28.dp),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
    )
}
