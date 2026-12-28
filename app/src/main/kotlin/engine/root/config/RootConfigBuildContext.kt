// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.root.config

import android.content.ComponentName
import android.content.Context
import app.AppState
import app.modes.supportsAppListEnhancement
import app.modes.isRootSleepSupportAvailable
import app.ProxyServerState
import app.effectiveFakeDnsEnabled
import app.effectiveLocalDnsEnabled
import engine.network.normalizedFakeIpIpv4Pool
import engine.network.toPortOrNull
import engine.proxy.FlowMetadataInboundTag
import engine.proxy.ProxyEngineStartRequest
import engine.proxy.flowMetadataOptions
import engine.proxy.flowMetadataPort
import engine.proxy.buildLocalSocksInbound
import engine.root.mode.buildTproxyTunnelInbound
import engine.xray.CustomXrayConfig
import engine.xray.configuredLocalProxy
import engine.xray.XrayTags
import engine.proxy.xrayStatsApiConfig
import engine.vpn.xrayDnsHosts
import engine.xray.XrayConfigFactory
import engine.xray.XrayConfigRequest
import engine.xray.XrayCoreLogPaths
import engine.xray.XrayOutboundPlan
import engine.xray.XrayStatsApiConfig
import engine.xray.buildXrayOutboundPlan
import engine.xray.prepareXrayCoreLogPaths
import engine.xray.validateXrayExternalRoutingResources
import features.proxy.server.model.Custom
import features.quicksettings.QuickSettingsTileRefreshReceiver
import features.resources.runtime.XrayResourceFilePaths
import features.resources.runtime.xrayRootResourceFilePaths
import java.io.File

internal class RootConfigBuildContext(
    private val androidContext: Context,
    val appState: AppState,
    private val selectedServer: ProxyServerState,
    private val customConfig: CustomXrayConfig?,
    val resourceFilePaths: XrayResourceFilePaths,
    private val coreLogPaths: XrayCoreLogPaths,
    private val outboundPlan: XrayOutboundPlan,
    private val statsApiConfig: XrayStatsApiConfig?,
) {
    val customInbounds = customConfig?.inbounds
    val localProxyOptions = appState.configuredLocalProxy(customConfig)
    val bridgeOptions by lazy {
        androidContext.flowMetadataOptions(checkNotNull(appState.flowMetadataPort()))
    }

    fun buildRootStartConfig(tproxyPort: Int? = null): RootStartConfig {
        val bridge = if (tproxyPort == null) bridgeOptions else null
        val xrayConfigJson = XrayConfigFactory.buildXrayConfig(
            bridge,
            XrayConfigRequest(
                appState = appState,
                selectedServer = selectedServer,
                customConfig = customConfig,
                inbounds = if (customInbounds != null) emptyList() else listOfNotNull(
                    tproxyPort?.let { buildTproxyTunnelInbound(appState, it) },
                    localProxyOptions?.let { buildLocalSocksInbound(appState, XrayTags.LOCAL_SOCKS_INBOUND, it) },
                ),
                dnsHosts = appState.xrayDnsHosts(outboundPlan.dnsHostServers),
                dnsHijackInboundTags = listOf(if (bridge != null) FlowMetadataInboundTag else XrayTags.TPROXY_INBOUND),
                statsApiConfig = statsApiConfig,
            ),
            coreLogPaths = coreLogPaths,
            outboundPlan = outboundPlan,
        )
        return appState.toRootStartConfig(
            runtimeEventReceiver = ComponentName(androidContext, QuickSettingsTileRefreshReceiver::class.java)
                .flattenToString(),
            xrayConfigJson = xrayConfigJson,
            resourceFilePaths = resourceFilePaths,
            statsApiPort = statsApiConfig?.port,
        )
    }

    fun buildRootIptablesConfig(): RootIptablesConfig {
        return RootIptablesConfig().withAppSettings(
            context = androidContext,
            appState = appState,
        )
    }

}

internal fun Context.prepareRootConfigBuildContext(request: ProxyEngineStartRequest): RootConfigBuildContext {
    val appState = if (request.customConfig?.inbounds != null) {
        request.appState.copy(enableVpnLocalDns = false)
    } else {
        request.appState
    }
    val resourceFilePaths = xrayRootResourceFilePaths()
    if (request.selectedServer.server !is Custom) {
        appState.validateXrayExternalRoutingResources(resourceFilePaths.assetsDir)
    }
    val coreLogPaths = applicationContext.prepareXrayCoreLogPaths()
    return RootConfigBuildContext(
        androidContext = applicationContext,
        appState = appState,
        selectedServer = request.selectedServer,
        customConfig = request.customConfig,
        resourceFilePaths = resourceFilePaths,
        coreLogPaths = coreLogPaths,
        outboundPlan = appState.buildXrayOutboundPlan(request.selectedServer, request.customConfig),
        statsApiConfig = request.xrayStatsApiConfig(),
    )
}

private fun AppState.toRootStartConfig(
    runtimeEventReceiver: String,
    xrayConfigJson: String,
    resourceFilePaths: XrayResourceFilePaths,
    statsApiPort: Int?,
): RootStartConfig {
    val dataDirectory = File(resourceFilePaths.dataDir)
    return RootStartConfig(
        xrayConfigJson = xrayConfigJson,
        runtimePaths = RootConfigRuntimePaths(
            coreExecutablePath = resourceFilePaths.xrayCorePath,
            coreConfigPath = File(dataDirectory, "config.json").absolutePath,
            matcherExecutablePath = resourceFilePaths.bpfMatcherPath,
            bpf2SocksExecutablePath = resourceFilePaths.bpf2socksPath,
            hevSocks5TunnelExecutablePath = resourceFilePaths.hevSocks5TunnelPath,
            workingDirectory = resourceFilePaths.assetsDir,
            statePath = File(dataDirectory, "asteriskd.state").absolutePath,
            logPath = File(File(dataDirectory, "logs"), "asteriskd.log").absolutePath,
        ),
        directCidrIpv4Path = resourceFilePaths.directCidrIpv4Path,
        directCidrIpv6Path = resourceFilePaths.directCidrIpv6Path,
        enableIpv6 = enableIpv6,
        enableRootIpv6Disabler = enableRootIpv6Disabler,
        enableAppListEnhancement = enableAppListEnhancement && runMode.supportsAppListEnhancement(),
        enableLocalDns = effectiveLocalDnsEnabled,
        enableFakeDns = effectiveFakeDnsEnabled,
        fakeDnsIpv4Pool = fakeDnsIpv4Pool.normalizedFakeIpIpv4Pool(),
        enableBoot = enableRootBootScript,
        serviceControl = serviceControl,
        sleepSupport = enableRootSleepSupport && runMode.isRootSleepSupportAvailable(),
        runtimeEventReceiver = runtimeEventReceiver,
        statsApiPort = statsApiPort,
    )
}

internal fun AppState.bpf2SocksBridgePortValue(): Int {
    return bpf2SocksBridgePort.toPortOrNull() ?: RootBpf2SocksDefaultBridgePort
}
