// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.DpSize
import app.R
import top.yukonga.miuix.kmp.glass.GlassDialog
import ui.layout.LocalPageBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.LocalAdaptiveWindow
import ui.layout.avoidFold

@Composable
internal fun WarningConfirmDialog(
    show: Boolean,
    title: String,
    summary: String,
    dismissText: String,
    confirmText: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    detailsMaxHeight: Dp = 240.dp,
    details: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val window = LocalAdaptiveWindow.current
    val folded = window.hasSeparatingFold
    val warningColor = MiuixTheme.colorScheme.error
    GlassDialog(
        show = show,
        backdrop = LocalPageBackdrop.current,
        onDismissRequest = onDismissRequest,
        largeScreen = true,
        maxWidth = 460.dp,
        insideMargin = DpSize(20.dp, 20.dp),
        outsideMargin = DpSize(16.dp, 16.dp),
        modifier = if (folded) Modifier.avoidFold(window) else Modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(warningColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "!",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = warningColor,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                fontSize = MiuixTheme.textStyles.title4.fontSize,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(warningColor.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(
                    text = summary,
                    modifier = Modifier.fillMaxWidth(),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = warningColor,
                    textAlign = TextAlign.Start,
                )
            }
            if (details != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .heightIn(max = detailsMaxHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .background(warningColor.copy(alpha = 0.06f))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    content = details,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    text = dismissText,
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = confirmText,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun DeleteConfirmationDialog(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    WarningConfirmDialog(
        show = show,
        title = title,
        summary = stringResource(R.string.deletion_confirmation_summary),
        dismissText = stringResource(R.string.common_cancel),
        confirmText = stringResource(R.string.common_delete),
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
    )
}
