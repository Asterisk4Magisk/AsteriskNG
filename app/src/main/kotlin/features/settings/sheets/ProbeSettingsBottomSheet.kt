// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import app.ConnectionTestConcurrentRange
import app.DefaultConnectionTestUrl
import app.R
import app.isValidConnectionTestUrl
import engine.xray.LeastLoadMinIntervalSeconds
import engine.xray.ObservatoryHttpMethods
import engine.xray.ObservatorySamplingRange
import engine.xray.XrayObservatorySettings
import engine.xray.isValidLeastLoadInterval
import engine.xray.isValidObservatoryDuration
import features.settings.ProbeSettingsDraft
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import ui.components.AdaptiveBottomSheet
import utils.toIntInRangeOrNull

@Composable
internal fun ProbeSettingsBottomSheet(
    show: Boolean,
    draft: ProbeSettingsDraft,
    onDraftChange: (ProbeSettingsDraft) -> Unit,
    onDismissRequest: () -> Unit,
    onSave: (String, Int, XrayObservatorySettings) -> Unit,
) {
    val url = draft.url.trim().ifBlank { DefaultConnectionTestUrl }
    val urlValid = isValidConnectionTestUrl(url)
    val concurrent = draft.concurrent.toIntInRangeOrNull(ConnectionTestConcurrentRange)
    val sampling = draft.sampling.toIntInRangeOrNull(ObservatorySamplingRange)
    val observatory = draft.observatory
    val leastPingIntervalValid = isValidObservatoryDuration(observatory.leastPingInterval)
    val leastLoadIntervalValid = isValidLeastLoadInterval(
        observatory.leastLoadInterval,
        sampling ?: ObservatorySamplingRange.first,
    )
    val timeoutValid = isValidObservatoryDuration(observatory.leastLoadTimeout)
    val fieldsValid = urlValid && leastPingIntervalValid && leastLoadIntervalValid && timeoutValid
    AdaptiveBottomSheet(
        show = show,
        title = stringResource(R.string.settings_probe),
        startAction = { TextButton(text = stringResource(R.string.common_cancel), onClick = onDismissRequest) },
        endAction = {
            TextButton(
                text = stringResource(R.string.common_save),
                enabled = fieldsValid && concurrent != null && sampling != null,
                onClick = {
                    if (fieldsValid && concurrent != null && sampling != null) {
                        onSave(url, concurrent, observatory.copy(leastLoadSampling = sampling).normalized())
                    }
                },
            )
        },
        onDismissRequest = onDismissRequest,
    ) {
        key(show) {
            SettingsSheetContent {
                SettingsSheetSectionTitle(text = stringResource(R.string.settings_connection_test))
                SettingsTextField(
                    value = draft.url,
                    onValueChange = { onDraftChange(draft.copy(url = it)) },
                    label = stringResource(R.string.settings_connection_test_url),
                    errorText = if (urlValid) null else stringResource(R.string.settings_connection_test_url_invalid),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                SettingsTextField(
                    value = draft.concurrent,
                    onValueChange = { onDraftChange(draft.copy(concurrent = it)) },
                    label = stringResource(R.string.settings_connection_test_concurrent),
                    errorText = if (concurrent != null) null else stringResource(
                        R.string.settings_connection_test_concurrent_invalid,
                        ConnectionTestConcurrentRange.first,
                        ConnectionTestConcurrentRange.last,
                    ),
                    keyboardOptions = fiveDigitKeyboardOptions(),
                    sanitizeInput = { it.filter(Char::isDigit) },
                )
                SettingsSheetSectionTitle(text = stringResource(R.string.settings_observatory))
                SettingsTextField(
                    value = observatory.leastPingInterval,
                    label = stringResource(R.string.settings_observatory_least_ping_interval),
                    onValueChange = { onDraftChange(draft.copy(observatory = observatory.copy(leastPingInterval = it))) },
                    errorText = if (leastPingIntervalValid) null else stringResource(R.string.settings_observatory_duration_invalid),
                    summary = stringResource(R.string.settings_observatory_least_ping_interval_summary),
                )
                SettingsTextField(
                    value = observatory.leastLoadInterval,
                    label = stringResource(R.string.settings_observatory_least_load_interval),
                    onValueChange = { onDraftChange(draft.copy(observatory = observatory.copy(leastLoadInterval = it))) },
                    errorText = if (leastLoadIntervalValid) null else stringResource(
                        R.string.settings_observatory_least_load_interval_invalid,
                        LeastLoadMinIntervalSeconds,
                    ),
                )
                WindowDropdownPreference(
                    title = stringResource(R.string.settings_observatory_least_load_method),
                    items = ObservatoryHttpMethods,
                    selectedIndex = ObservatoryHttpMethods.indexOf(observatory.leastLoadMethod),
                    modifier = Modifier.padding(bottom = SettingsSheetFieldSpacing),
                    onSelectedIndexChange = {
                        onDraftChange(draft.copy(observatory = observatory.copy(leastLoadMethod = ObservatoryHttpMethods[it])))
                    },
                )
                SettingsTextField(
                    value = draft.sampling,
                    onValueChange = { onDraftChange(draft.copy(sampling = it)) },
                    label = stringResource(R.string.settings_observatory_least_load_sampling),
                    errorText = if (sampling != null) null else stringResource(
                        R.string.settings_observatory_sampling_invalid,
                        ObservatorySamplingRange.first,
                        ObservatorySamplingRange.last,
                    ),
                    keyboardOptions = fiveDigitKeyboardOptions(),
                    sanitizeInput = { it.filter(Char::isDigit) },
                )
                SettingsTextField(
                    value = observatory.leastLoadTimeout,
                    label = stringResource(R.string.settings_observatory_least_load_timeout),
                    onValueChange = { onDraftChange(draft.copy(observatory = observatory.copy(leastLoadTimeout = it))) },
                    errorText = if (timeoutValid) null else stringResource(R.string.settings_observatory_duration_invalid),
                )
            }
        }
    }
}
