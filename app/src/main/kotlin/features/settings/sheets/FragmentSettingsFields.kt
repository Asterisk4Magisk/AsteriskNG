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
import engine.xray.DefaultFragmentInterval
import engine.xray.DefaultFragmentLength
import engine.xray.DefaultFragmentPackets
import engine.xray.FragmentPacketsValues
import engine.xray.MaxFragmentInputLength
import app.R
import androidx.compose.ui.res.stringResource
import features.settings.FragmentSettingsDraft
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import ui.layout.LocalPageBackdrop
import utils.toIntInRangeOrNull

private fun sanitizeFragmentRangeInput(input: String): String {
    return input
        .filter { char -> char.isDigit() || char == '-' }
        .take(MaxFragmentInputLength)
}

internal fun FragmentSettingsDraft.canSave(): Boolean =
    !hasInvalidLength && !hasInvalidInterval

internal fun FragmentSettingsDraft.normalized(): FragmentSettingsDraft = copy(
    packets = normalizeFragmentPackets(packets),
    length = normalizeFragmentRange(length, DefaultFragmentLength, min = 1),
    interval = normalizeFragmentRange(interval, DefaultFragmentInterval, min = 0),
)

private val FragmentSettingsDraft.hasInvalidLength: Boolean
    get() = enabled && !isFragmentRangeValid(length, min = 1)

private val FragmentSettingsDraft.hasInvalidInterval: Boolean
    get() = enabled && !isFragmentRangeValid(interval, min = 0)

@Composable
internal fun FragmentSettingsFields(
    draft: FragmentSettingsDraft,
    onDraftChange: (FragmentSettingsDraft) -> Unit,
) {
    SwitchPreference(
        title = stringResource(R.string.settings_fragment_enabled),
        summary = stringResource(R.string.settings_fragment_description),
        checked = draft.enabled,
        onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
    )
    AnimatedVisibility(
        visible = draft.enabled,
        enter = fadeIn() + expandVertically(),
        exit = shrinkVertically() + fadeOut(),
        label = "fragment-settings",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            GlassDropdownPreference(
                backdrop = LocalPageBackdrop.current,
                title = stringResource(R.string.settings_fragment_packets),
                items = FragmentPacketsValues,
                selectedIndex = FragmentPacketsValues.indexOf(normalizeFragmentPackets(draft.packets)),
                modifier = Modifier.padding(bottom = 12.dp),
                onSelectedIndexChange = { index ->
                    onDraftChange(draft.copy(packets = FragmentPacketsValues[index.coerceIn(FragmentPacketsValues.indices)]))
                },
            )
            SettingsTextField(
                value = draft.length,
                onValueChange = { onDraftChange(draft.copy(length = it)) },
                label = stringResource(R.string.settings_fragment_length),
                errorText = if (draft.hasInvalidLength) stringResource(R.string.settings_fragment_length_error) else null,
                sanitizeInput = ::sanitizeFragmentRangeInput,
            )
            SettingsTextField(
                value = draft.interval,
                onValueChange = { onDraftChange(draft.copy(interval = it)) },
                label = stringResource(R.string.settings_fragment_interval),
                errorText = if (draft.hasInvalidInterval) stringResource(R.string.settings_fragment_interval_error) else null,
                sanitizeInput = ::sanitizeFragmentRangeInput,
            )
        }
    }
}

private fun isFragmentRangeValid(
    value: String,
    min: Int,
): Boolean {
    return parseFragmentRange(value, min) != null
}

private fun normalizeFragmentPackets(value: String): String {
    val normalized = value.trim().lowercase()
    return normalized.takeIf { it in FragmentPacketsValues } ?: DefaultFragmentPackets
}

private fun normalizeFragmentRange(
    value: String,
    fallback: String,
    min: Int,
): String {
    val range = parseFragmentRange(value, min) ?: return fallback
    return range.end?.let { end -> "${range.start}-$end" } ?: range.start.toString()
}

private data class FragmentRange(
    val start: Int,
    val end: Int?,
)

private fun parseFragmentRange(
    value: String,
    min: Int,
): FragmentRange? {
    val parts = value.trim().split("-")
    if (parts.size !in 1..2 || parts.any(String::isBlank)) {
        return null
    }

    val range = min..Int.MAX_VALUE
    val start = parts[0].toIntInRangeOrNull(range) ?: return null
    val end = if (parts.size == 2) parts[1].toIntInRangeOrNull(range) ?: return null else start
    if (start > end) {
        return null
    }

    return FragmentRange(
        start = start,
        end = end.takeIf { it != start },
    )
}
