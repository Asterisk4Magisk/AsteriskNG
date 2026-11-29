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
import app.modes.RunModeBpf2Socks
import app.modes.RunModeTun2Socks
import app.modes.RunModeVpnService
import app.modes.RunModeTproxy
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
        showInboundProxyPort = appState.runMode == RunModeTproxy ||
            appState.runMode == RunModeTun2Socks ||
            appState.runMode == RunModeBpf2Socks,
        useTun2SocksProxyPort = appState.runMode == RunModeTun2Socks,
        useBpf2SocksProxyPort = appState.runMode == RunModeBpf2Socks,
        lockInboundProxyPort = (appState.runMode == RunModeTproxy ||
            appState.runMode == RunModeTun2Socks ||
            appState.runMode == RunModeBpf2Socks) &&
            appState.proxyRunning,
        inboundProxyPort = when (appState.runMode) {
            RunModeTun2Socks -> {
                sheetState.localProxySettingsDraft.socks5ProxyPort
            }
            RunModeBpf2Socks -> {
                sheetState.localProxySettingsDraft.socks5ProxyPort
            }
            else -> {
                sheetState.localProxySettingsDraft.transparentProxyPort
            }
        },
        bpf2SocksBridgePort = sheetState.localProxySettingsDraft.bpf2SocksBridgePort,
        port = sheetState.localProxySettingsDraft.port,
        enableDynamicPort = sheetState.localProxySettingsDraft.enableDynamicPort,
        listenAllInterfaces = sheetState.localProxySettingsDraft.listenAllInterfaces,
        username = sheetState.localProxySettingsDraft.username,
        password = sheetState.localProxySettingsDraft.password,
        onInboundProxyPortChange = {
            sheetState.localProxySettingsDraft = when (appState.runMode) {
                RunModeTun2Socks -> {
                    sheetState.localProxySettingsDraft.copy(socks5ProxyPort = it)
                }
                RunModeBpf2Socks -> {
                    sheetState.localProxySettingsDraft.copy(socks5ProxyPort = it)
                }
                else -> {
                    sheetState.localProxySettingsDraft.copy(transparentProxyPort = it)
                }
            }
        },
        onBpf2SocksBridgePortChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(bpf2SocksBridgePort = it)
        },
        onPortChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(
                port = it,
            )
        },
        onEnableDynamicPortChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(enableDynamicPort = it)
        },
        onListenAllInterfacesChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(listenAllInterfaces = it)
        },
        onUsernameChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(username = it)
        },
        onPasswordChange = {
            sheetState.localProxySettingsDraft = sheetState.localProxySettingsDraft.copy(password = it)
        },
        onDismissRequest = { sheetState.showLocalProxySettings = false },
        onSave = { inboundProxyPort, bpf2SocksBridgePort, port, enableDynamicPort, listenAllInterfaces, username, password ->
            updateAppState { state ->
                val lockInboundProxyPort = (state.runMode == RunModeTproxy ||
                    state.runMode == RunModeTun2Socks ||
                    state.runMode == RunModeBpf2Socks) &&
                    state.proxyRunning
                state.copy(
                    transparentProxyPort = when {
                        lockInboundProxyPort -> state.transparentProxyPort
                        state.runMode == RunModeTproxy -> inboundProxyPort
                        else -> state.transparentProxyPort
                    },
                    socks5ProxyPort = when {
                        lockInboundProxyPort -> state.socks5ProxyPort
                        state.runMode == RunModeTun2Socks || state.runMode == RunModeBpf2Socks -> inboundProxyPort
                        else -> state.socks5ProxyPort
                    },
                    bpf2SocksBridgePort = when {
                        lockInboundProxyPort -> state.bpf2SocksBridgePort
                        state.runMode == RunModeBpf2Socks -> bpf2SocksBridgePort
                        else -> state.bpf2SocksBridgePort
                    },
                    localProxyPort = port,
                    enableDynamicLocalProxyPort = enableDynamicPort,
                    localProxyListenAllInterfaces = listenAllInterfaces,
                    localProxyUsername = username,
                    localProxyPassword = password,
                )
            }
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
        onSave = { url, concurrent, observatory ->
            updateAppState { state ->
                state.copy(
                    connectionTestUrl = url,
                    connectionTestConcurrent = concurrent,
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
                state.copy(ignoredInterfaces = interfaces.sanitizeIgnoredInterfaceSelectors())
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
