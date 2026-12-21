// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import engine.xray.DefaultMuxConcurrency
import engine.xray.DefaultMuxXudpConcurrency
import engine.xray.MaxMuxConcurrency
import engine.xray.MaxMuxXudpConcurrency
import engine.xray.MuxUdp443Values
import app.R
import androidx.compose.ui.res.stringResource
import features.settings.MuxSettingsDraft
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import ui.layout.LocalPageBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.components.AnimatedFieldMessage
import utils.toIntInRangeOrNull

private fun sanitizeMuxIntegerInput(input: String): String {
    return input
        .filterIndexed { index, char -> char.isDigit() || (char == '-' && index == 0) }
        .take(5)
}

internal fun sanitizeMuxUdp443Index(index: Int): Int {
    return index.coerceIn(MuxUdp443Values.indices)
}

internal fun MuxSettingsDraft.canSave(): Boolean =
    !hasInvalidConcurrency && !hasInvalidXudpConcurrency

internal fun MuxSettingsDraft.normalized(): MuxSettingsDraft = copy(
    concurrency = normalizeMuxInteger(concurrency, DefaultMuxConcurrency),
    xudpConcurrency = normalizeMuxInteger(xudpConcurrency, DefaultMuxXudpConcurrency),
    xudpProxyUdp443 = sanitizeMuxUdp443Index(xudpProxyUdp443),
)

private val MuxSettingsDraft.hasInvalidConcurrency: Boolean
    get() = enabled && !isMuxConcurrencyValid(concurrency)

private val MuxSettingsDraft.hasInvalidXudpConcurrency: Boolean
    get() = enabled && !isMuxXudpConcurrencyValid(xudpConcurrency)

@Composable
internal fun MuxSettingsFields(
    draft: MuxSettingsDraft,
    onDraftChange: (MuxSettingsDraft) -> Unit,
) {
    SwitchPreference(
        title = stringResource(R.string.settings_mux_enabled),
        summary = stringResource(R.string.settings_mux_enabled_summary),
        checked = draft.enabled,
        onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
    )
    AnimatedVisibility(
        visible = draft.enabled,
        enter = fadeIn() + expandVertically(),
        exit = shrinkVertically() + fadeOut(),
        label = "mux-settings",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            MuxStatusText(stringResource(R.string.settings_mux_description))
            MuxNumberField(
                value = draft.concurrency,
                onValueChange = { onDraftChange(draft.copy(concurrency = it)) },
                label = stringResource(R.string.settings_mux_concurrency),
                helpText = stringResource(R.string.settings_mux_concurrency_summary),
                errorText = if (draft.hasInvalidConcurrency) {
                    stringResource(R.string.settings_mux_concurrency_error)
                } else {
                    null
                },
            )
            MuxNumberField(
                value = draft.xudpConcurrency,
                onValueChange = { onDraftChange(draft.copy(xudpConcurrency = it)) },
                label = stringResource(R.string.settings_mux_xudp_concurrency),
                helpText = stringResource(R.string.settings_mux_xudp_concurrency_summary),
                errorText = if (draft.hasInvalidXudpConcurrency) {
                    stringResource(R.string.settings_mux_xudp_concurrency_error)
                } else {
                    null
                },
            )
            GlassDropdownPreference(
                backdrop = LocalPageBackdrop.current,
                title = stringResource(R.string.settings_mux_udp443),
                items = muxUdp443Options(),
                selectedIndex = sanitizeMuxUdp443Index(draft.xudpProxyUdp443),
                onSelectedIndexChange = { onDraftChange(draft.copy(xudpProxyUdp443 = sanitizeMuxUdp443Index(it))) },
            )
        }
    }
}

@Composable
private fun MuxNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    helpText: String,
    errorText: String?,
) {
    SheetTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        sanitizeInput = ::sanitizeMuxIntegerInput,
    )
    MuxStatusText(helpText)
    AnimatedFieldMessage(errorText) { MuxStatusText(text = it, error = true) }
}

@Composable
private fun MuxStatusText(
    text: String,
    error: Boolean = false,
) {
    Text(
        text = text,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun muxUdp443Options(): List<String> {
    return listOf(
        stringResource(R.string.settings_mux_udp443_reject),
        stringResource(R.string.settings_mux_udp443_allow),
        stringResource(R.string.settings_mux_udp443_skip),
    )
}

private fun isMuxConcurrencyValid(value: String): Boolean {
    return value.toIntInRangeOrNull(-1..MaxMuxConcurrency) != null
}

private fun isMuxXudpConcurrencyValid(value: String): Boolean {
    return value.toIntInRangeOrNull(-1..MaxMuxXudpConcurrency) != null
}

private fun normalizeMuxInteger(value: String, fallback: String): String {
    return value.trim().toIntOrNull()?.toString() ?: fallback
}
