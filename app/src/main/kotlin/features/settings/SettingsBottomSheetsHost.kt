// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.AppState
import app.LocalAppServices
import app.R
import androidx.compose.ui.res.stringResource
import features.logs.AndroidAppLogger
import features.settings.servicecontrol.ServiceControlOperationState
import features.settings.sheets.DnsSettingsBottomSheet
import features.settings.sheets.ExternalInterfacesBottomSheet
import features.settings.sheets.IgnoredInterfacesBottomSheet
import features.settings.sheets.LocalProxySettingsBottomSheet
import features.settings.sheets.PrivateAddressBottomSheet
import features.settings.sheets.ProbeSettingsBottomSheet
import features.settings.sheets.ServiceControlBottomSheet
import features.settings.sheets.TransportSettingsBottomSheet
import features.settings.sheets.TunSettingsBottomSheet
import features.settings.sheets.sanitizeExternalInterfaces
import features.settings.sheets.sanitizeIgnoredInterfaceSelectors
import features.settings.sheets.sanitizePrivateAddressCidrs
import app.modes.RunModeVpnService
import kotlinx.coroutines.CancellationException

@Composable
internal fun SettingsBottomSheetsHost(
    appState: AppState,
    sheetState: SettingsSheetState,
    updateAppState: ((AppState) -> AppState) -> Unit,
) {
    val services = LocalAppServices.current
    val applyServiceControl = services.applyServiceControlUseCase
    val serviceControlFailedMessage = stringResource(R.string.settings_service_control_save_failed)
    val serviceControlSaving by ServiceControlOperationState.saving.collectAsState()
    val serviceControlError by ServiceControlOperationState.error.collectAsState()
    LocalProxySettingsBottomSheet(
        show = sheetState.showLocalProxySettings,
        runMode = appState.runMode,
        lockInboundProxyPort = appState.proxyRunning,
        draft = sheetState.localProxySettingsDraft,
        onDraftChange = { sheetState.localProxySettingsDraft = it },
        onDismissRequest = { sheetState.showLocalProxySettings = false },
        onSave = {
            val draft = sheetState.localProxySettingsDraft
            updateAppState { state -> state.withLocalProxySettings(draft, appState.runMode) }
            sheetState.showLocalProxySettings = false
        },
    )
    TunSettingsBottomSheet(
        show = sheetState.showTunSettings,
        mtu = sheetState.tunSettingsDraft.mtu,
        vpnDns = sheetState.tunSettingsDraft.vpnDns,
        ipv4Cidr = sheetState.tunSettingsDraft.ipv4Cidr,
        ipv6Cidr = sheetState.tunSettingsDraft.ipv6Cidr,
        showVpnDns = appState.runMode == RunModeVpnService,
        onMtuChange = {
            sheetState.tunSettingsDraft = sheetState.tunSettingsDraft.copy(mtu = it)
        },
        onVpnDnsChange = { sheetState.tunSettingsDraft = sheetState.tunSettingsDraft.copy(vpnDns = it) },
        onIpv4CidrChange = { sheetState.tunSettingsDraft = sheetState.tunSettingsDraft.copy(ipv4Cidr = it) },
        onIpv6CidrChange = { sheetState.tunSettingsDraft = sheetState.tunSettingsDraft.copy(ipv6Cidr = it) },
        onDismissRequest = { sheetState.showTunSettings = false },
        onSave = { mtu, vpnDns, ipv4Cidr, ipv6Cidr ->
            updateAppState { state ->
                state.copy(
                    tunMtu = mtu,
                    tunVpnDns = if (state.runMode == RunModeVpnService) vpnDns else state.tunVpnDns,
                    tunIpv4Cidr = ipv4Cidr,
                    tunIpv6Cidr = ipv6Cidr,
                )
            }
            sheetState.showTunSettings = false
        },
    )
    DnsSettingsBottomSheet(
        show = sheetState.showDnsSettings,
        draft = sheetState.dnsSettingsDraft,
        onDraftChange = { sheetState.dnsSettingsDraft = it },
        onDismissRequest = { sheetState.showDnsSettings = false },
        onSave = { draft ->
            updateAppState { state ->
                state.copy(
                    enableVpnLocalDns = draft.enableVpnLocalDns,
                    enableFakeDns = draft.enableFakeDns,
                    fakeDnsIpv4Pool = draft.fakeDnsIpv4Pool,
                    enableResolveProxyServerDomain = draft.enableResolveProxyServerDomain,
                    proxyDns = draft.proxyDns,
                    directDns = draft.directDns,
                    directDnsDomains = draft.directDnsDomains,
                    enableDirectDnsForProxyServerDomains = draft.enableDirectDnsForProxyServerDomains,
                    enableDnsParallelQuery = draft.enableDnsParallelQuery,
                    enableDnsServeStale = draft.enableDnsServeStale,
                    enableDnsValidateRegion = draft.enableDnsValidateRegion,
                    dnsUseSystemHosts = draft.dnsUseSystemHosts,
                    dnsHosts = draft.dnsHosts,
                )
            }
            sheetState.showDnsSettings = false
        },
    )
    TransportSettingsBottomSheet(
        show = sheetState.showTransportSettings,
        draft = sheetState.transportSettingsDraft,
        onDraftChange = { sheetState.transportSettingsDraft = it },
        onDismissRequest = { sheetState.showTransportSettings = false },
        onSave = { draft ->
            updateAppState { state ->
                state.copy(
                    enableMux = draft.mux.enabled,
                    muxConcurrency = draft.mux.concurrency,
                    muxXudpConcurrency = draft.mux.xudpConcurrency,
                    muxXudpProxyUdp443 = draft.mux.xudpProxyUdp443,
                    enableFragment = draft.fragment.enabled,
                    fragmentPackets = draft.fragment.packets,
                    fragmentLength = draft.fragment.length,
                    fragmentInterval = draft.fragment.interval,
                )
            }
            sheetState.showTransportSettings = false
        },
    )
    ProbeSettingsBottomSheet(
        show = sheetState.showProbeSettings,
        draft = sheetState.probeSettingsDraft,
        onDraftChange = { sheetState.probeSettingsDraft = it },
        onDismissRequest = { sheetState.showProbeSettings = false },
        onSave = { url, concurrent, timeoutSeconds, observatory ->
            updateAppState { state ->
                state.copy(
                    connectionTestUrl = url,
                    connectionTestConcurrent = concurrent,
                    connectionTestTimeoutSeconds = timeoutSeconds,
                    observatorySettings = observatory,
                )
            }
            sheetState.showProbeSettings = false
        },
    )
    ExternalInterfacesBottomSheet(
        show = sheetState.showExternalInterfaces,
        selectedInterfaces = sheetState.externalInterfacesDraft,
        onSelectedInterfacesChange = { sheetState.externalInterfacesDraft = it.sanitizeExternalInterfaces() },
        onDismissRequest = { sheetState.showExternalInterfaces = false },
        onSave = { interfaces ->
            updateAppState { state -> state.copy(externalInterfaces = interfaces.sanitizeExternalInterfaces()) }
            sheetState.showExternalInterfaces = false
        },
    )
    if (sheetState.showServiceControl) {
        DisposableEffect(Unit) {
            val observation = ServiceControlOperationState.observeSheet()
            onDispose { observation.close() }
        }
    }
    ServiceControlBottomSheet(
        show = sheetState.showServiceControl,
        saving = serviceControlSaving,
        draft = sheetState.serviceControlDraft,
        runtimeError = serviceControlError,
        onDraftChange = {
            ServiceControlOperationState.clearError()
            sheetState.serviceControlDraft = it
        },
        onDismissRequest = {
            if (!serviceControlSaving) sheetState.showServiceControl = false
        },
        onSave = { draft ->
            if (!serviceControlSaving) {
                ServiceControlOperationState.launch(services.appScope) {
                    try {
                        val applied = applyServiceControl.apply(appState, draft)
                        updateAppState { current ->
                            current.copy(
                                serviceControl = applied.serviceControl,
                                proxyRunning = applied.proxyRunning,
                                localProxyPort = applied.localProxyPort,
                            )
                        }
                        sheetState.showServiceControl = false
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        AndroidAppLogger.error("ServiceControl", "Failed to restart asteriskd", error)
                        val message = error.message?.takeIf(String::isNotBlank)
                            ?: serviceControlFailedMessage
                        if (!ServiceControlOperationState.reportError(message)) {
                            services.tipNotifier.show(message)
                        }
                    }
                }
            }
        },
    )
    IgnoredInterfacesBottomSheet(
        show = sheetState.showIgnoredInterfaces,
        selectedInterfaces = sheetState.ignoredInterfacesDraft,
        onSelectedInterfacesChange = {
            sheetState.ignoredInterfacesDraft = it.sanitizeIgnoredInterfaceSelectors()
        },
        onDismissRequest = { sheetState.closeIgnoredInterfaces() },
        onSave = { interfaces ->
            updateAppState { state ->
                state.copy(ignoredInterfaces = interfaces)
            }
            sheetState.closeIgnoredInterfaces()
        },
    )
    PrivateAddressBottomSheet(
        show = sheetState.showPrivateAddresses,
        selectedCidrs = sheetState.privateAddressCidrsDraft,
        onSelectedCidrsChange = { sheetState.privateAddressCidrsDraft = it.sanitizePrivateAddressCidrs() },
        onDismissRequest = { sheetState.showPrivateAddresses = false },
        onSave = { cidrs ->
            updateAppState { state -> state.copy(privateAddressCidrs = cidrs.sanitizePrivateAddressCidrs()) }
            sheetState.showPrivateAddresses = false
        },
    )
}
