// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.root.config

import features.settings.servicecontrol.ServiceControlSettings
import engine.network.NetworkLimits
import engine.proxy.LocalProxyOptions
import engine.root.daemon.config.AsteriskdConfig

const val RootBpf2SocksDefaultBridgePort = NetworkLimits.PORT_MAX - 3
internal const val DefaultRootTun2SocksProxyPort = NetworkLimits.PORT_MAX - 1

internal data class RootConfigRuntimePaths(
    val coreExecutablePath: String,
    val coreConfigPath: String,
    val matcherExecutablePath: String,
    val bpf2SocksExecutablePath: String,
    val hevSocks5TunnelExecutablePath: String,
    val workingDirectory: String,
    val statePath: String,
    val logPath: String,
)

internal data class RootStartConfig(
    val xrayConfigJson: String,
    val runtimePaths: RootConfigRuntimePaths,
    val directCidrIpv4Path: String,
    val directCidrIpv6Path: String,
    val enableIpv6: Boolean,
    val enableRootIpv6Disabler: Boolean,
    val enableRootFakeIcmp: Boolean,
    val enableLocalDns: Boolean,
    val enableAppListEnhancement: Boolean = false,
    val enableFakeDns: Boolean,
    val fakeDnsIpv4Pool: String,
    val enableBoot: Boolean,
    val serviceControl: ServiceControlSettings,
    val runtimeEventReceiver: String,
    val statsApiPort: Int?,
)

internal data class RootModeStartConfig(
    val root: RootStartConfig,
    val localProxyOptions: LocalProxyOptions,
    val asteriskdConfig: AsteriskdConfig,
)
