// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import app.LocalNavigator
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import app.R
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.glass.GlassDialog
import ui.layout.LocalPageBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.LocalAdaptiveWindow
import ui.layout.avoidFold

@Composable
internal fun rememberEditorGuard(
    active: Boolean,
    onLeave: () -> Unit = {},
    dirty: () -> Boolean,
): (() -> Unit) -> Unit {
    val navigator = LocalNavigator.current
    val pending = remember { mutableStateOf<(() -> Unit)?>(null) }
    pending.value?.let { action ->
        WarningConfirmDialog(
            show = true,
            title = stringResource(R.string.editor_switch_unsaved_title),
            summary = stringResource(R.string.unsaved_close),
            dismissText = stringResource(R.string.editor_switch_cancel),
            confirmText = stringResource(R.string.unsaved_discard),
            onDismissRequest = { pending.value = null },
            onConfirm = {
                pending.value = null
                action()
            },
        )
    }
    val guard: (() -> Unit) -> Unit = { action ->
        if (active && dirty()) pending.value = action else action()
    }
    val onNavigate = rememberUpdatedState<(() -> Unit) -> Unit> { action ->
        guard {
            onLeave()
            action()
        }
    }
    if (active) {
        DisposableEffect(navigator) {
            val handler: (() -> Unit) -> Unit = { onNavigate.value(it) }
            navigator.editorGuard = handler
            onDispose { if (navigator.editorGuard === handler) navigator.editorGuard = null }
        }
    }
    return guard
}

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
