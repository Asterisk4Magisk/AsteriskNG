// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.resources

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialog
import ui.layout.LocalPageBackdrop
import ui.components.AnimatedFieldMessage

@Composable
internal fun ResourceAutoUpdatePreferences(
    enabled: Boolean,
    interval: String,
    reserveIntervalSpace: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onIntervalChange: (String) -> Unit,
    layout: @Composable (toggle: @Composable () -> Unit, intervalPreference: @Composable () -> Unit) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val draft = rememberTextFieldState(initialText = interval)
    val valid = resourceAutoUpdateIntervalMillis(true, draft.text.toString()) != null
    val intervalPreference: @Composable (Boolean) -> Unit = { visible ->
        ArrowPreference(
            title = stringResource(R.string.settings_resource_files_auto_update_interval_title),
            summary = stringResource(R.string.settings_resource_files_auto_update_hours, interval),
            modifier = if (visible) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
            enabled = enabled && visible,
            onClick = {
                draft.setTextAndPlaceCursorAtEnd(interval)
                editing = true
            },
        )
    }
    layout(
        {
            SwitchPreference(
                title = stringResource(R.string.settings_resource_files_auto_update_title),
                summary = stringResource(R.string.settings_resource_files_auto_update_summary),
                checked = enabled,
                onCheckedChange = onEnabledChange,
            )
        },
        {
            if (reserveIntervalSpace) {
                // Keep the grid header height stable when its interval cell fades in or out.
                AnimatedContent(
                    targetState = enabled,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "resource-update-interval",
                ) { visible ->
                    intervalPreference(visible)
                }
            } else {
                AnimatedVisibility(
                    visible = enabled,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    intervalPreference(true)
                }
            }
        },
    )
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = editing,
        title = stringResource(R.string.settings_resource_files_auto_update_interval_title),
        onDismissRequest = { editing = false },
        content = {
            Column {
                TextField(
                    state = draft,
                    label = stringResource(R.string.settings_resource_files_auto_update_interval),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                AnimatedFieldMessage(stringResource(R.string.common_error_update_interval).takeUnless { valid }) {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                Row(modifier = Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    TextButton(
                        text = stringResource(R.string.common_cancel),
                        onClick = { editing = false },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.common_save),
                        enabled = valid,
                        onClick = {
                            onIntervalChange(draft.text.toString().trim())
                            editing = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    )
}
