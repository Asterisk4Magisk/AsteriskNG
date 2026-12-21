// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import app.R
import features.settings.TransportSettingsDraft
import ui.components.AdaptiveBottomSheet

@Composable
internal fun TransportSettingsBottomSheet(
    show: Boolean,
    draft: TransportSettingsDraft,
    onDraftChange: (TransportSettingsDraft) -> Unit,
    onDismissRequest: () -> Unit,
    onSave: (TransportSettingsDraft) -> Unit,
) {
    val canSave = draft.mux.canSave() && draft.fragment.canSave()
    AdaptiveBottomSheet(
        show = show,
        title = stringResource(R.string.settings_transport),
        onDismissRequest = onDismissRequest,
        saveEnabled = canSave,
        onSave = {
            onSave(draft.copy(mux = draft.mux.normalized(), fragment = draft.fragment.normalized()))
        },
    ) {
        key(show) {
            SettingsSheetContent {
                SettingsSheetSectionTitle(text = stringResource(R.string.settings_mux))
                MuxSettingsFields(
                    draft = draft.mux,
                    onDraftChange = { onDraftChange(draft.copy(mux = it)) },
                )
                SettingsSheetSectionTitle(text = stringResource(R.string.settings_fragment))
                FragmentSettingsFields(
                    draft = draft.fragment,
                    onDraftChange = { onDraftChange(draft.copy(fragment = it)) },
                )
            }
        }
    }
}
