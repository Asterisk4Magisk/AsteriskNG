// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.AppState
import features.settings.sheets.sanitizeExternalInterfaces
import features.settings.sheets.sanitizeIgnoredInterfaceSelectors
import features.settings.sheets.sanitizePrivateAddressCidrs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal class SettingsSheetState(
    private val updateAppState: ((AppState) -> AppState) -> Unit,
) {
    var showLocalProxySettings by mutableStateOf(false)
    var localProxySettingsDraft by mutableStateOf(LocalProxySettingsDraft())

    var showTunSettings by mutableStateOf(false)
    var tunSettingsDraft by mutableStateOf(TunSettingsDraft())

    var showDnsSettings by mutableStateOf(false)
    var dnsSettingsDraft by mutableStateOf(DnsSettingsDraft())

    var showTransportSettings by mutableStateOf(false)
    var transportSettingsDraft by mutableStateOf(TransportSettingsDraft())

    var showProbeSettings by mutableStateOf(false)
    var probeSettingsDraft by mutableStateOf(ProbeSettingsDraft())

    var showExternalInterfaces by mutableStateOf(false)
    var externalInterfacesDraft by mutableStateOf(emptyList<String>())

    var showIgnoredInterfaces by mutableStateOf(false)
    var ignoredInterfacesDraft by mutableStateOf(emptyList<String>())

    var showServiceControl by mutableStateOf(false)
    var serviceControlDraft by mutableStateOf(features.settings.servicecontrol.ServiceControlSettings())

    var showPrivateAddresses by mutableStateOf(false)
    var privateAddressCidrsDraft by mutableStateOf(emptyList<String>())

    fun openLocalProxySettings(appState: AppState) {
        localProxySettingsDraft = appState.toLocalProxySettingsDraft()
        showLocalProxySettings = true
    }

    fun openTunSettings(appState: AppState) {
        tunSettingsDraft = appState.toTunSettingsDraft()
        showTunSettings = true
    }

    fun openDnsSettings(appState: AppState) {
        dnsSettingsDraft = appState.toDnsSettingsDraft()
        showDnsSettings = true
    }

    fun openTransportSettings(appState: AppState) {
        transportSettingsDraft = TransportSettingsDraft(
            mux = appState.toMuxSettingsDraft(),
            fragment = appState.toFragmentSettingsDraft(),
        )
        showTransportSettings = true
    }

    fun openProbeSettings(appState: AppState) {
        probeSettingsDraft = ProbeSettingsDraft(
            url = appState.connectionTestUrl,
            concurrent = appState.connectionTestConcurrent.toString(),
            timeoutSeconds = appState.connectionTestTimeoutSeconds.toString(),
            observatory = appState.observatorySettings,
        )
        showProbeSettings = true
    }

    fun openExternalInterfaces(appState: AppState) {
        val sanitizedInterfaces = appState.externalInterfaces.sanitizeExternalInterfaces()
        externalInterfacesDraft = sanitizedInterfaces
        if (sanitizedInterfaces != appState.externalInterfaces) {
            updateAppState { state -> state.copy(externalInterfaces = sanitizedInterfaces) }
        }
        showExternalInterfaces = true
    }

    fun openIgnoredInterfaces(appState: AppState) {
        ignoredInterfacesDraft = appState.ignoredInterfaces.sanitizeIgnoredInterfaceSelectors()
        showIgnoredInterfaces = true
    }

    fun openServiceControl(appState: AppState) {
        serviceControlDraft = appState.serviceControl
        showServiceControl = true
    }

    fun closeIgnoredInterfaces() {
        showIgnoredInterfaces = false
    }

    fun openPrivateAddresses(appState: AppState) {
        val sanitizedCidrs = appState.privateAddressCidrs.sanitizePrivateAddressCidrs()
        privateAddressCidrsDraft = sanitizedCidrs
        if (sanitizedCidrs != appState.privateAddressCidrs) {
            updateAppState { state -> state.copy(privateAddressCidrs = sanitizedCidrs) }
        }
        showPrivateAddresses = true
    }
}

@Composable
internal fun rememberSettingsSheetState(
    updateAppState: ((AppState) -> AppState) -> Unit,
): SettingsSheetState {
    return remember(updateAppState) { SettingsSheetState(updateAppState) }
}
