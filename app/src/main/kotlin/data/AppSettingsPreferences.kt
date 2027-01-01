// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.AppState
import app.withNormalizedConnectionTestSettings
import engine.xray.XrayObservatorySettings
import app.CustomResourceFileState
import features.settings.servicecontrol.ServiceControlSchedule
import features.settings.servicecontrol.ServiceControlKeyguard
import features.settings.servicecontrol.ServiceControlSettings
import features.settings.servicecontrol.ServiceControlWifi
import features.settings.servicecontrol.ServiceControlWifiRule
import app.modes.ColorModeThemeDark
import app.modes.ColorModeThemeLight
import app.modes.ColorModeThemeSystem
import app.modes.normalizeColorMode
import features.settings.servicecontrol.normalizeServiceControlSettings
import java.util.UUID

internal class AppSettingsPreferences(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    @SuppressLint("UseKtx") // The raw API exposes commit()'s success result for this installation identifier.
    fun getOrCreateSubscriptionHwid(): String {
        synchronized(SubscriptionHwidLock) {
            preferences.getString(KeySubscriptionHwid, null)
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { return it }

            val generated = UUID.randomUUID().toString()
            check(preferences.edit().putString(KeySubscriptionHwid, generated).commit()) {
                "Failed to persist subscription HWID"
            }
            return generated
        }
    }

    fun load(): AppState {
        val defaults = AppState()
        val customResourceFiles = preferences.getCustomResourceFileList(
            KeyCustomResourceFiles,
            defaults.customResourceFiles,
        )
        val nextCustomResourceFileId = maxOf(
            preferences.getInt(KeyNextCustomResourceFileId, defaults.nextCustomResourceFileId),
            (customResourceFiles.maxOfOrNull { file -> file.id } ?: 0) + 1,
        )
        val observatoryDefaults = defaults.observatorySettings
        return defaults.copy(
            colorMode = preferences.getInt(KeyColorMode, defaults.colorMode).let { storedMode ->
                when (storedMode) {
                    ColorModeThemeSystem,
                    ColorModeThemeLight,
                    ColorModeThemeDark -> storedMode
                    else -> normalizeColorMode(storedMode)
                }
            },
            languageMode = preferences.getInt(KeyLanguageMode, defaults.languageMode),
            seedIndex = preferences.getInt(KeySeedIndex, defaults.seedIndex),
            hideRecentTasks = preferences.getBoolean(KeyHideRecentTasks, defaults.hideRecentTasks),
            allowScreenshots = preferences.getBoolean(KeyAllowScreenshots, defaults.allowScreenshots),
            hideLauncherIcon = preferences.getBoolean(KeyHideLauncherIcon, defaults.hideLauncherIcon),
            nextSubscriptionGroupId = preferences.getInt(
                KeyNextSubscriptionGroupId,
                defaults.nextSubscriptionGroupId,
            ),
            enableAllProxyGroup = preferences.getBoolean(KeyEnableAllProxyGroup, defaults.enableAllProxyGroup),
            enableDeletionConfirmation = preferences.getBoolean(
                KeyEnableDeletionConfirmation,
                defaults.enableDeletionConfirmation,
            ),
            runMode = preferences.getInt(KeyRunMode, defaults.runMode),
            enableResolveProxyServerDomain = preferences.getBoolean(
                KeyEnableResolveProxyServerDomain,
                defaults.enableResolveProxyServerDomain,
            ),
            enableVpnLocalDns = preferences.getBoolean(KeyEnableVpnLocalDns, defaults.enableVpnLocalDns),
            localProxyPort = preferences.getString(KeyLocalProxyPort, defaults.localProxyPort) ?: defaults.localProxyPort,
            enableDynamicLocalProxyPort = preferences.getBoolean(
                KeyEnableDynamicLocalProxyPort,
                defaults.enableDynamicLocalProxyPort,
            ),
            localProxyListenAllInterfaces = preferences.getBoolean(
                KeyLocalProxyListenAllInterfaces,
                defaults.localProxyListenAllInterfaces,
            ),
            localProxyUsername = preferences.getString(
                KeyLocalProxyUsername,
                defaults.localProxyUsername,
            ) ?: defaults.localProxyUsername,
            localProxyPassword = preferences.getString(
                KeyLocalProxyPassword,
                defaults.localProxyPassword,
            ) ?: defaults.localProxyPassword,
            enableVpnPrivateAddressBypass = preferences.getBoolean(
                KeyEnableVpnPrivateAddressBypass,
                defaults.enableVpnPrivateAddressBypass,
            ),
            enableVpnAppBypass = preferences.getBoolean(
                KeyEnableVpnAppBypass,
                defaults.enableVpnAppBypass,
            ),
            enableVpnAppendHttpProxy = preferences.getBoolean(
                KeyEnableVpnAppendHttpProxy,
                defaults.enableVpnAppendHttpProxy,
            ),
            enableVpnHevTun = preferences.getBoolean(
                KeyEnableVpnHevTun,
                defaults.enableVpnHevTun,
            ),
            enableAutoConnect = preferences.getBoolean(
                KeyEnableAutoConnect,
                defaults.enableAutoConnect,
            ),
            tunMtu = preferences.getString(KeyTunMtu, defaults.tunMtu) ?: defaults.tunMtu,
            tunVpnDns = preferences.getString(KeyTunVpnDns, defaults.tunVpnDns) ?: defaults.tunVpnDns,
            tunIpv4Cidr = preferences.getString(KeyTunIpv4Cidr, defaults.tunIpv4Cidr) ?: defaults.tunIpv4Cidr,
            tunIpv6Cidr = preferences.getString(KeyTunIpv6Cidr, defaults.tunIpv6Cidr) ?: defaults.tunIpv6Cidr,
            nextProxyServerId = preferences.getInt(KeyNextProxyServerId, defaults.nextProxyServerId),
            selectedProxyServerId = preferences.getInt(KeySelectedProxyServerId, defaults.selectedProxyServerId),
            proxyServerListLayout = preferences.getInt(
                KeyProxyServerListLayout,
                defaults.proxyServerListLayout,
            ),
            proxyServerListSort = preferences.getInt(KeyProxyServerListSort, defaults.proxyServerListSort),
            routeDomainStrategy = preferences.getInt(KeyRouteDomainStrategy, defaults.routeDomainStrategy),
            defaultRouteOutboundTag = preferences.getString(
                KeyDefaultRouteOutboundTag,
                defaults.defaultRouteOutboundTag,
            ) ?: defaults.defaultRouteOutboundTag,
            nextRouteRuleId = preferences.getInt(KeyNextRouteRuleId, defaults.nextRouteRuleId),
            coreLogLevel = preferences.getInt(KeyCoreLogLevel, defaults.coreLogLevel),
            enableAccessLog = preferences.getBoolean(KeyEnableAccessLog, defaults.enableAccessLog),
            enableResourceAutoUpdate = preferences.getBoolean(KeyEnableResourceAutoUpdate, defaults.enableResourceAutoUpdate),
            resourceAutoUpdateInterval = preferences.getString(KeyResourceAutoUpdateInterval, defaults.resourceAutoUpdateInterval)
                ?: defaults.resourceAutoUpdateInterval,
            resourceFileSource = preferences.getInt(KeyResourceFileSource, defaults.resourceFileSource),
            customResourceFileGeoIpUrl = preferences.getString(
                KeyCustomResourceFileGeoIpUrl,
                defaults.customResourceFileGeoIpUrl,
            ) ?: defaults.customResourceFileGeoIpUrl,
            customResourceFileGeoSiteUrl = preferences.getString(
                KeyCustomResourceFileGeoSiteUrl,
                defaults.customResourceFileGeoSiteUrl,
            ) ?: defaults.customResourceFileGeoSiteUrl,
            customResourceFileGeoIpOnlyCnPrivateUrl = preferences.getString(
                KeyCustomResourceFileGeoIpOnlyCnPrivateUrl,
                defaults.customResourceFileGeoIpOnlyCnPrivateUrl,
            ) ?: defaults.customResourceFileGeoIpOnlyCnPrivateUrl,
            customResourceFileDirectCidrIpv4Url = preferences.getString(
                KeyCustomResourceFileDirectCidrIpv4Url,
                defaults.customResourceFileDirectCidrIpv4Url,
            ) ?: defaults.customResourceFileDirectCidrIpv4Url,
            customResourceFileDirectCidrIpv6Url = preferences.getString(
                KeyCustomResourceFileDirectCidrIpv6Url,
                defaults.customResourceFileDirectCidrIpv6Url,
            ) ?: defaults.customResourceFileDirectCidrIpv6Url,
            customResourceFiles = customResourceFiles,
            nextCustomResourceFileId = nextCustomResourceFileId,
            enableSniffing = preferences.getBoolean(KeyEnableSniffing, defaults.enableSniffing),
            enableSniffingRouteOnly = preferences.getBoolean(
                KeyEnableSniffingRouteOnly,
                defaults.enableSniffingRouteOnly,
            ),
            enableMux = preferences.getBoolean(KeyEnableMux, defaults.enableMux),
            muxConcurrency = preferences.getString(KeyMuxConcurrency, defaults.muxConcurrency) ?: defaults.muxConcurrency,
            muxXudpConcurrency = preferences.getString(
                KeyMuxXudpConcurrency,
                defaults.muxXudpConcurrency,
            ) ?: defaults.muxXudpConcurrency,
            muxXudpProxyUdp443 = preferences.getInt(KeyMuxXudpProxyUdp443, defaults.muxXudpProxyUdp443),
            enableFragment = preferences.getBoolean(KeyEnableFragment, defaults.enableFragment),
            fragmentPackets = preferences.getString(
                KeyFragmentPackets,
                defaults.fragmentPackets,
            ) ?: defaults.fragmentPackets,
            fragmentLength = preferences.getString(
                KeyFragmentLength,
                defaults.fragmentLength,
            ) ?: defaults.fragmentLength,
            fragmentInterval = preferences.getString(
                KeyFragmentInterval,
                defaults.fragmentInterval,
            ) ?: defaults.fragmentInterval,
            connectionTestUrl = preferences.getString(KeyConnectionTestUrl, defaults.connectionTestUrl) ?: defaults.connectionTestUrl,
            connectionTestConcurrent = preferences.getInt(KeyConnectionTestConcurrent, defaults.connectionTestConcurrent),
            connectionTestTimeoutSeconds = preferences.getInt(KeyConnectionTestTimeoutSeconds, defaults.connectionTestTimeoutSeconds),
            observatorySettings = XrayObservatorySettings(
                leastPingInterval = preferences.getString(KeyObservatoryLeastPingInterval, observatoryDefaults.leastPingInterval) ?: observatoryDefaults.leastPingInterval,
                leastLoadInterval = preferences.getString(KeyObservatoryLeastLoadInterval, observatoryDefaults.leastLoadInterval) ?: observatoryDefaults.leastLoadInterval,
                leastLoadMethod = preferences.getString(KeyObservatoryLeastLoadMethod, observatoryDefaults.leastLoadMethod) ?: observatoryDefaults.leastLoadMethod,
                leastLoadSampling = preferences.getInt(KeyObservatoryLeastLoadSampling, observatoryDefaults.leastLoadSampling),
                leastLoadTimeout = preferences.getString(KeyObservatoryLeastLoadTimeout, observatoryDefaults.leastLoadTimeout) ?: observatoryDefaults.leastLoadTimeout,
            ).normalized(),
            enableTrafficStatsNotification = preferences.getBoolean(
                KeyEnableTrafficStatsNotification,
                defaults.enableTrafficStatsNotification,
            ),
            enableBroadcastControl = preferences.getBoolean(
                KeyEnableBroadcastControl,
                defaults.enableBroadcastControl,
            ),
            enableIpv6 = preferences.getBoolean(KeyEnableIpv6, defaults.enableIpv6),
            enableIpv6Prefer = preferences.getBoolean(KeyEnableIpv6Prefer, defaults.enableIpv6Prefer),
            enableFakeDns = preferences.getBoolean(KeyEnableFakeDns, defaults.enableFakeDns),
            fakeDnsIpv4Pool = preferences.getString(KeyFakeDnsIpv4Pool, defaults.fakeDnsIpv4Pool)
                ?: defaults.fakeDnsIpv4Pool,
            proxyDns = preferences.getStringList(KeyProxyDns, defaults.proxyDns),
            directDns = preferences.getStringList(KeyDirectDns, defaults.directDns),
            directDnsDomains = preferences.getStringList(KeyDirectDnsDomains, defaults.directDnsDomains),
            enableDirectDnsForProxyServerDomains = preferences.getBoolean(
                KeyEnableDirectDnsForProxyServerDomains,
                defaults.enableDirectDnsForProxyServerDomains,
            ),
            enableDnsParallelQuery = preferences.getBoolean(KeyEnableDnsParallelQuery, defaults.enableDnsParallelQuery),
            enableDnsServeStale = preferences.getBoolean(KeyEnableDnsServeStale, defaults.enableDnsServeStale),
            enableDnsValidateRegion = preferences.getBoolean(KeyEnableDnsValidateRegion, defaults.enableDnsValidateRegion),
            dnsUseSystemHosts = preferences.getBoolean(KeyDnsUseSystemHosts, defaults.dnsUseSystemHosts),
            dnsHosts = preferences.getStringList(KeyDnsHosts, defaults.dnsHosts),
            transparentProxyPort = preferences.getString(
                KeyTransparentProxyPort,
                defaults.transparentProxyPort,
            ) ?: defaults.transparentProxyPort,
            enableAppListEnhancement = preferences.getBoolean(KeyEnableAppListEnhancement, defaults.enableAppListEnhancement),
            enableRootBootScript = preferences.getBoolean(
                KeyEnableRootBootScript,
                defaults.enableRootBootScript,
            ),
            enableRootEbpfRules = preferences.getBoolean(
                KeyEnableRootEbpfRules,
                defaults.enableRootEbpfRules,
            ),
            enableRootEbpfDirectCidrBypass = preferences.getBoolean(
                KeyEnableRootEbpfDirectCidrBypass,
                defaults.enableRootEbpfDirectCidrBypass,
            ),
            enableRootSleepSupport = preferences.getBoolean(
                KeyEnableRootSleepSupport,
                defaults.enableRootSleepSupport,
            ),
            enableRootFakeIcmp = preferences.getBoolean(
                KeyEnableRootFakeIcmp,
                defaults.enableRootFakeIcmp,
            ),
            enableRootIpv6Disabler = preferences.getBoolean(
                KeyEnableRootIpv6Disabler,
                defaults.enableRootIpv6Disabler,
            ),
            bpf2SocksBridgePort = preferences.getString(
                KeyBpf2SocksBridgePort,
                defaults.bpf2SocksBridgePort,
            ) ?: defaults.bpf2SocksBridgePort,
            socks5ProxyPort = preferences.getString(
                KeySocks5ProxyPort,
                defaults.socks5ProxyPort,
            ) ?: defaults.socks5ProxyPort,
            serviceControl = preferences.getServiceControl(defaults.serviceControl),
            externalInterfaces = preferences.getStringList(KeyExternalInterfaces, defaults.externalInterfaces),
            ignoredInterfaces = preferences.getStringList(KeyIgnoredInterfaces, defaults.ignoredInterfaces),
            privateAddressCidrs = preferences.getStringList(KeyPrivateAddressCidrs, defaults.privateAddressCidrs),
            proxyAppListMode = preferences.getInt(KeyProxyAppListMode, defaults.proxyAppListMode),
        ).withNormalizedConnectionTestSettings()
    }

    fun save(state: AppState) {
        preferences.edit { putAppState(state) }
    }

    private fun SharedPreferences.Editor.putAppState(state: AppState): SharedPreferences.Editor {
        return putInt(KeyColorMode, state.colorMode)
            .putInt(KeyLanguageMode, state.languageMode)
            .putInt(KeySeedIndex, state.seedIndex)
            .putBoolean(KeyHideRecentTasks, state.hideRecentTasks)
            .putBoolean(KeyAllowScreenshots, state.allowScreenshots)
            .putBoolean(KeyHideLauncherIcon, state.hideLauncherIcon)
            .putInt(KeyNextSubscriptionGroupId, state.nextSubscriptionGroupId)
            .putBoolean(KeyEnableAllProxyGroup, state.enableAllProxyGroup)
            .putBoolean(KeyEnableDeletionConfirmation, state.enableDeletionConfirmation)
            .putInt(KeyRunMode, state.runMode)
            .putBoolean(KeyEnableResolveProxyServerDomain, state.enableResolveProxyServerDomain)
            .putBoolean(KeyEnableVpnLocalDns, state.enableVpnLocalDns)
            .putString(KeyLocalProxyPort, state.localProxyPort)
            .putBoolean(KeyEnableDynamicLocalProxyPort, state.enableDynamicLocalProxyPort)
            .putBoolean(KeyLocalProxyListenAllInterfaces, state.localProxyListenAllInterfaces)
            .putString(KeyLocalProxyUsername, state.localProxyUsername)
            .putString(KeyLocalProxyPassword, state.localProxyPassword)
            .putBoolean(KeyEnableVpnPrivateAddressBypass, state.enableVpnPrivateAddressBypass)
            .putBoolean(KeyEnableVpnAppBypass, state.enableVpnAppBypass)
            .putBoolean(KeyEnableVpnAppendHttpProxy, state.enableVpnAppendHttpProxy)
            .putBoolean(KeyEnableVpnHevTun, state.enableVpnHevTun)
            .putBoolean(KeyEnableAutoConnect, state.enableAutoConnect)
            .putString(KeyTunMtu, state.tunMtu)
            .putString(KeyTunVpnDns, state.tunVpnDns)
            .putString(KeyTunIpv4Cidr, state.tunIpv4Cidr)
            .putString(KeyTunIpv6Cidr, state.tunIpv6Cidr)
            .putInt(KeyNextProxyServerId, state.nextProxyServerId)
            .putInt(KeySelectedProxyServerId, state.selectedProxyServerId)
            .putInt(KeyProxyServerListLayout, state.proxyServerListLayout)
            .putInt(KeyProxyServerListSort, state.proxyServerListSort)
            .putInt(KeyRouteDomainStrategy, state.routeDomainStrategy)
            .putString(KeyDefaultRouteOutboundTag, state.defaultRouteOutboundTag)
            .putInt(KeyNextRouteRuleId, state.nextRouteRuleId)
            .putInt(KeyCoreLogLevel, state.coreLogLevel)
            .putBoolean(KeyEnableAccessLog, state.enableAccessLog)
            .putBoolean(KeyEnableResourceAutoUpdate, state.enableResourceAutoUpdate)
            .putString(KeyResourceAutoUpdateInterval, state.resourceAutoUpdateInterval)
            .putInt(KeyResourceFileSource, state.resourceFileSource)
            .putString(KeyCustomResourceFileGeoIpUrl, state.customResourceFileGeoIpUrl)
            .putString(KeyCustomResourceFileGeoSiteUrl, state.customResourceFileGeoSiteUrl)
            .putString(KeyCustomResourceFileGeoIpOnlyCnPrivateUrl, state.customResourceFileGeoIpOnlyCnPrivateUrl)
            .putString(KeyCustomResourceFileDirectCidrIpv4Url, state.customResourceFileDirectCidrIpv4Url)
            .putString(KeyCustomResourceFileDirectCidrIpv6Url, state.customResourceFileDirectCidrIpv6Url)
            .putCustomResourceFileList(KeyCustomResourceFiles, state.customResourceFiles)
            .putInt(KeyNextCustomResourceFileId, state.nextCustomResourceFileId)
            .putBoolean(KeyEnableSniffing, state.enableSniffing)
            .putBoolean(KeyEnableSniffingRouteOnly, state.enableSniffingRouteOnly)
            .putBoolean(KeyEnableMux, state.enableMux)
            .putString(KeyMuxConcurrency, state.muxConcurrency)
            .putString(KeyMuxXudpConcurrency, state.muxXudpConcurrency)
            .putInt(KeyMuxXudpProxyUdp443, state.muxXudpProxyUdp443)
            .putBoolean(KeyEnableFragment, state.enableFragment)
            .putString(KeyFragmentPackets, state.fragmentPackets)
            .putString(KeyFragmentLength, state.fragmentLength)
            .putString(KeyFragmentInterval, state.fragmentInterval)
            .putString(KeyConnectionTestUrl, state.connectionTestUrl)
            .putInt(KeyConnectionTestConcurrent, state.connectionTestConcurrent)
            .putInt(KeyConnectionTestTimeoutSeconds, state.connectionTestTimeoutSeconds)
            .putString(KeyObservatoryLeastPingInterval, state.observatorySettings.leastPingInterval)
            .putString(KeyObservatoryLeastLoadInterval, state.observatorySettings.leastLoadInterval)
            .putString(KeyObservatoryLeastLoadMethod, state.observatorySettings.leastLoadMethod)
            .putInt(KeyObservatoryLeastLoadSampling, state.observatorySettings.leastLoadSampling)
            .putString(KeyObservatoryLeastLoadTimeout, state.observatorySettings.leastLoadTimeout)
            .putBoolean(KeyEnableTrafficStatsNotification, state.enableTrafficStatsNotification)
            .putBoolean(KeyEnableBroadcastControl, state.enableBroadcastControl)
            .putBoolean(KeyEnableIpv6, state.enableIpv6)
            .putBoolean(KeyEnableIpv6Prefer, state.enableIpv6Prefer)
            .putBoolean(KeyEnableFakeDns, state.enableFakeDns)
            .putString(KeyFakeDnsIpv4Pool, state.fakeDnsIpv4Pool)
            .putStringList(KeyProxyDns, state.proxyDns)
            .putStringList(KeyDirectDns, state.directDns)
            .putStringList(KeyDirectDnsDomains, state.directDnsDomains)
            .putBoolean(KeyEnableDirectDnsForProxyServerDomains, state.enableDirectDnsForProxyServerDomains)
            .putBoolean(KeyEnableDnsParallelQuery, state.enableDnsParallelQuery)
            .putBoolean(KeyEnableDnsServeStale, state.enableDnsServeStale)
            .putBoolean(KeyEnableDnsValidateRegion, state.enableDnsValidateRegion)
            .putBoolean(KeyDnsUseSystemHosts, state.dnsUseSystemHosts)
            .putStringList(KeyDnsHosts, state.dnsHosts)
            .putString(KeyTransparentProxyPort, state.transparentProxyPort)
            .putBoolean(KeyEnableRootBootScript, state.enableRootBootScript)
            .putBoolean(KeyEnableAppListEnhancement, state.enableAppListEnhancement)
            .putBoolean(KeyEnableRootEbpfRules, state.enableRootEbpfRules)
            .putBoolean(KeyEnableRootEbpfDirectCidrBypass, state.enableRootEbpfDirectCidrBypass)
            .putBoolean(KeyEnableRootSleepSupport, state.enableRootSleepSupport)
            .putBoolean(KeyEnableRootFakeIcmp, state.enableRootFakeIcmp)
            .putBoolean(KeyEnableRootIpv6Disabler, state.enableRootIpv6Disabler)
            .putString(KeyBpf2SocksBridgePort, state.bpf2SocksBridgePort)
            .putString(KeySocks5ProxyPort, state.socks5ProxyPort)
            .putServiceControl(state.serviceControl)
            .putStringList(KeyExternalInterfaces, state.externalInterfaces)
            .putStringList(KeyIgnoredInterfaces, state.ignoredInterfaces)
            .putStringList(KeyPrivateAddressCidrs, state.privateAddressCidrs)
            .putInt(KeyProxyAppListMode, state.proxyAppListMode)
    }

    private fun SharedPreferences.getServiceControl(
        defaults: ServiceControlSettings,
    ): ServiceControlSettings = normalizeServiceControlSettings(
        ServiceControlSettings(
            enabled = getBoolean(KeyServiceControlEnabled, defaults.enabled),
            keyguard = ServiceControlKeyguard(
                enabled = getBoolean(KeyServiceControlKeyguardEnabled, defaults.keyguard.enabled),
                lockStart = getBoolean(KeyServiceControlKeyguardLockStart, defaults.keyguard.lockStart),
                lockStop = getBoolean(KeyServiceControlKeyguardLockStop, defaults.keyguard.lockStop),
                unlockStart = getBoolean(KeyServiceControlKeyguardUnlockStart, defaults.keyguard.unlockStart),
                unlockStop = getBoolean(KeyServiceControlKeyguardUnlockStop, defaults.keyguard.unlockStop),
            ),
            schedule = ServiceControlSchedule(
                enabled = getBoolean(KeyServiceControlScheduleEnabled, defaults.schedule.enabled),
                startCron = getString(KeyServiceControlScheduleStartCron, defaults.schedule.startCron)
                    ?: defaults.schedule.startCron,
                stopCron = getString(KeyServiceControlScheduleStopCron, defaults.schedule.stopCron)
                    ?: defaults.schedule.stopCron,
            ),
            wifi = ServiceControlWifi(
                enabled = getBoolean(KeyServiceControlWifiEnabled, defaults.wifi.enabled),
                connectStart = getServiceControlWifiRule(
                    defaults.wifi.connectStart,
                    KeyServiceControlWifiConnectStartEnabled,
                    KeyServiceControlWifiConnectStartSsids,
                    KeyServiceControlWifiConnectStartBssids,
                ),
                connectStop = getServiceControlWifiRule(
                    defaults.wifi.connectStop,
                    KeyServiceControlWifiConnectStopEnabled,
                    KeyServiceControlWifiConnectStopSsids,
                    KeyServiceControlWifiConnectStopBssids,
                ),
                disconnectStart = getServiceControlWifiRule(
                    defaults.wifi.disconnectStart,
                    KeyServiceControlWifiDisconnectStartEnabled,
                    KeyServiceControlWifiDisconnectStartSsids,
                    KeyServiceControlWifiDisconnectStartBssids,
                ),
                disconnectStop = getServiceControlWifiRule(
                    defaults.wifi.disconnectStop,
                    KeyServiceControlWifiDisconnectStopEnabled,
                    KeyServiceControlWifiDisconnectStopSsids,
                    KeyServiceControlWifiDisconnectStopBssids,
                ),
            ),
        ),
    )

    private fun SharedPreferences.getServiceControlWifiRule(
        defaults: ServiceControlWifiRule,
        enabledKey: String,
        ssidsKey: String,
        bssidsKey: String,
    ): ServiceControlWifiRule = ServiceControlWifiRule(
        enabled = getBoolean(enabledKey, defaults.enabled),
        ssids = getStringList(ssidsKey, defaults.ssids),
        bssids = getStringList(bssidsKey, defaults.bssids),
    )

    private fun SharedPreferences.Editor.putServiceControl(
        value: ServiceControlSettings,
    ): SharedPreferences.Editor =
        putBoolean(KeyServiceControlEnabled, value.enabled)
            .putBoolean(KeyServiceControlKeyguardEnabled, value.keyguard.enabled)
            .putBoolean(KeyServiceControlKeyguardLockStart, value.keyguard.lockStart)
            .putBoolean(KeyServiceControlKeyguardLockStop, value.keyguard.lockStop)
            .putBoolean(KeyServiceControlKeyguardUnlockStart, value.keyguard.unlockStart)
            .putBoolean(KeyServiceControlKeyguardUnlockStop, value.keyguard.unlockStop)
            .putBoolean(KeyServiceControlScheduleEnabled, value.schedule.enabled)
            .putString(KeyServiceControlScheduleStartCron, value.schedule.startCron)
            .putString(KeyServiceControlScheduleStopCron, value.schedule.stopCron)
            .putBoolean(KeyServiceControlWifiEnabled, value.wifi.enabled)
            .putServiceControlWifiRule(
                value.wifi.connectStart,
                KeyServiceControlWifiConnectStartEnabled,
                KeyServiceControlWifiConnectStartSsids,
                KeyServiceControlWifiConnectStartBssids,
            )
            .putServiceControlWifiRule(
                value.wifi.connectStop,
                KeyServiceControlWifiConnectStopEnabled,
                KeyServiceControlWifiConnectStopSsids,
                KeyServiceControlWifiConnectStopBssids,
            )
            .putServiceControlWifiRule(
                value.wifi.disconnectStart,
                KeyServiceControlWifiDisconnectStartEnabled,
                KeyServiceControlWifiDisconnectStartSsids,
                KeyServiceControlWifiDisconnectStartBssids,
            )
            .putServiceControlWifiRule(
                value.wifi.disconnectStop,
                KeyServiceControlWifiDisconnectStopEnabled,
                KeyServiceControlWifiDisconnectStopSsids,
                KeyServiceControlWifiDisconnectStopBssids,
            )

    private fun SharedPreferences.Editor.putServiceControlWifiRule(
        value: ServiceControlWifiRule,
        enabledKey: String,
        ssidsKey: String,
        bssidsKey: String,
    ): SharedPreferences.Editor =
        putBoolean(enabledKey, value.enabled)
            .putStringList(ssidsKey, value.ssids)
            .putStringList(bssidsKey, value.bssids)

    private fun SharedPreferences.getStringList(key: String, defaultValue: List<String>): List<String> {
        return getString(key, null)?.let(StringListJson::decode) ?: defaultValue
    }

    private fun SharedPreferences.Editor.putStringList(
        key: String,
        values: List<String>,
    ): SharedPreferences.Editor {
        return putString(key, StringListJson.encode(values))
    }

    private fun SharedPreferences.getCustomResourceFileList(
        key: String,
        defaultValue: List<CustomResourceFileState>,
    ): List<CustomResourceFileState> {
        return getString(key, null)?.let(CustomResourceFileListJson::decode) ?: defaultValue
    }

    private fun SharedPreferences.Editor.putCustomResourceFileList(
        key: String,
        values: List<CustomResourceFileState>,
    ): SharedPreferences.Editor {
        return putString(key, CustomResourceFileListJson.encode(values))
    }
}

private const val PreferencesName = "asteriskng_settings"
private const val KeyColorMode = "color_mode"
private const val KeyLanguageMode = "language_mode"
private const val KeySeedIndex = "seed_index"
private const val KeyHideRecentTasks = "hide_recent_tasks"
private const val KeyAllowScreenshots = "allow_screenshots"
private const val KeyHideLauncherIcon = "hide_launcher_icon"
private const val KeySubscriptionHwid = "subscription_hwid"
private const val KeyNextSubscriptionGroupId = "next_subscription_group_id"
private const val KeyEnableAllProxyGroup = "enable_all_proxy_group"
private const val KeyEnableDeletionConfirmation = "enable_deletion_confirmation"
private const val KeyRunMode = "run_mode"
private const val KeyEnableResolveProxyServerDomain = "enable_resolve_proxy_server_domain"
private const val KeyEnableVpnLocalDns = "enable_vpn_local_dns"
private const val KeyLocalProxyPort = "local_proxy_port"
private const val KeyEnableDynamicLocalProxyPort = "enable_dynamic_local_proxy_port"
private const val KeyLocalProxyListenAllInterfaces = "local_proxy_listen_all_interfaces"
private const val KeyLocalProxyUsername = "local_proxy_username"
private const val KeyLocalProxyPassword = "local_proxy_password"
private const val KeyEnableVpnPrivateAddressBypass = "enable_vpn_private_address_bypass"
private const val KeyEnableVpnAppBypass = "enable_vpn_app_bypass"
private const val KeyEnableVpnAppendHttpProxy = "enable_vpn_append_http_proxy"
private const val KeyEnableVpnHevTun = "enable_vpn_hev_tun"
private const val KeyEnableAutoConnect = "enable_auto_connect"
private const val KeyTunMtu = "tun_mtu"
private const val KeyTunVpnDns = "tun_vpn_dns"
private const val KeyTunIpv4Cidr = "tun_ipv4_cidr"
private const val KeyTunIpv6Cidr = "tun_ipv6_cidr"
private const val KeyNextProxyServerId = "next_proxy_server_id"
private const val KeySelectedProxyServerId = "selected_proxy_server_id"
private const val KeyProxyServerListLayout = "proxy_server_list_layout"
private const val KeyProxyServerListSort = "proxy_server_list_sort"
private const val KeyRouteDomainStrategy = "route_domain_strategy"
private const val KeyDefaultRouteOutboundTag = "default_route_outbound_tag"
private const val KeyNextRouteRuleId = "next_route_rule_id"
private const val KeyCoreLogLevel = "core_log_level"
private const val KeyEnableAccessLog = "enable_access_log"
private const val KeyEnableResourceAutoUpdate = "enable_resource_auto_update"
private const val KeyResourceAutoUpdateInterval = "resource_auto_update_interval"
private const val KeyResourceFileSource = "resource_file_source"
private const val KeyCustomResourceFileGeoIpUrl = "custom_resource_file_geoip_url"
private const val KeyCustomResourceFileGeoSiteUrl = "custom_resource_file_geosite_url"
private const val KeyCustomResourceFileGeoIpOnlyCnPrivateUrl = "custom_resource_file_geoip_only_cn_private_url"
private const val KeyCustomResourceFileDirectCidrIpv4Url = "custom_resource_file_direct_cidr_ipv4_url"
private const val KeyCustomResourceFileDirectCidrIpv6Url = "custom_resource_file_direct_cidr_ipv6_url"
private const val KeyCustomResourceFiles = "custom_resource_files"
private const val KeyNextCustomResourceFileId = "next_custom_resource_file_id"
private const val KeyEnableSniffing = "enable_sniffing"
private const val KeyEnableSniffingRouteOnly = "enable_sniffing_route_only"
private const val KeyEnableMux = "enable_mux"
private const val KeyMuxConcurrency = "mux_concurrency"
private const val KeyMuxXudpConcurrency = "mux_xudp_concurrency"
private const val KeyMuxXudpProxyUdp443 = "mux_xudp_proxy_udp_443"
private const val KeyEnableFragment = "enable_fragment"
private const val KeyFragmentPackets = "fragment_packets"
private const val KeyFragmentLength = "fragment_length"
private const val KeyFragmentInterval = "fragment_interval"
private const val KeyEnableTrafficStatsNotification = "enable_traffic_stats_notification"
private const val KeyEnableBroadcastControl = "enable_broadcast_control"
private const val KeyEnableIpv6 = "enable_ipv6"
private const val KeyEnableIpv6Prefer = "enable_ipv6_prefer"
private const val KeyEnableFakeDns = "enable_fake_dns"
private const val KeyFakeDnsIpv4Pool = "fake_dns_ipv4_pool"
private const val KeyProxyDns = "proxy_dns"
private const val KeyDirectDns = "direct_dns"
private const val KeyDirectDnsDomains = "direct_dns_domains"
private const val KeyConnectionTestUrl = "connection_test_url"
private const val KeyConnectionTestConcurrent = "connection_test_concurrent"
private const val KeyConnectionTestTimeoutSeconds = "connection_test_timeout_seconds"
private const val KeyObservatoryLeastPingInterval = "observatory_least_ping_interval"
private const val KeyObservatoryLeastLoadInterval = "observatory_least_load_interval"
private const val KeyObservatoryLeastLoadMethod = "observatory_least_load_method"
private const val KeyObservatoryLeastLoadSampling = "observatory_least_load_sampling"
private const val KeyObservatoryLeastLoadTimeout = "observatory_least_load_timeout"
private const val KeyEnableDnsParallelQuery = "enable_dns_parallel_query"
private const val KeyEnableDnsServeStale = "enable_dns_serve_stale"
private const val KeyEnableDnsValidateRegion = "enable_dns_validate_region"
private const val KeyEnableDirectDnsForProxyServerDomains = "enable_direct_dns_for_proxy_server_domains"
private const val KeyDnsUseSystemHosts = "dns_use_system_hosts"
private const val KeyDnsHosts = "dns_hosts"
private const val KeyTransparentProxyPort = "transparent_proxy_port"
private const val KeyEnableRootBootScript = "enable_root_boot_script"
private const val KeyEnableAppListEnhancement = "enable_app_list_enhancement"
private const val KeyEnableRootEbpfRules = "enable_root_ebpf_rules"
private const val KeyEnableRootEbpfDirectCidrBypass = "enable_root_ebpf_direct_cidr_bypass"
private const val KeyEnableRootSleepSupport = "enable_root_sleep_support"
private const val KeyEnableRootFakeIcmp = "enable_root_fake_icmp"
private const val KeyEnableRootIpv6Disabler = "enable_root_ipv6_disabler"
private const val KeyBpf2SocksBridgePort = "bpf2socks_bridge_port"
private const val KeySocks5ProxyPort = "socks5_proxy_port"
private const val KeyServiceControlEnabled = "service_control_enabled"
private const val KeyServiceControlScheduleEnabled = "service_control_schedule_enabled"
private const val KeyServiceControlScheduleStartCron = "service_control_schedule_start_cron"
private const val KeyServiceControlScheduleStopCron = "service_control_schedule_stop_cron"
private const val KeyServiceControlWifiEnabled = "service_control_wifi_enabled"
private const val KeyServiceControlWifiConnectStartEnabled = "service_control_wifi_connect_start_enabled"
private const val KeyServiceControlWifiConnectStartSsids = "service_control_wifi_connect_start_ssids"
private const val KeyServiceControlWifiConnectStartBssids = "service_control_wifi_connect_start_bssids"
private const val KeyServiceControlWifiConnectStopEnabled = "service_control_wifi_connect_stop_enabled"
private const val KeyServiceControlWifiConnectStopSsids = "service_control_wifi_connect_stop_ssids"
private const val KeyServiceControlWifiConnectStopBssids = "service_control_wifi_connect_stop_bssids"
private const val KeyServiceControlWifiDisconnectStartEnabled = "service_control_wifi_disconnect_start_enabled"
private const val KeyServiceControlWifiDisconnectStartSsids = "service_control_wifi_disconnect_start_ssids"
private const val KeyServiceControlWifiDisconnectStartBssids = "service_control_wifi_disconnect_start_bssids"
private const val KeyServiceControlWifiDisconnectStopEnabled = "service_control_wifi_disconnect_stop_enabled"
private const val KeyServiceControlWifiDisconnectStopSsids = "service_control_wifi_disconnect_stop_ssids"
private const val KeyServiceControlWifiDisconnectStopBssids = "service_control_wifi_disconnect_stop_bssids"
private const val KeyExternalInterfaces = "external_interfaces"
private const val KeyIgnoredInterfaces = "ignored_interfaces"
private const val KeyPrivateAddressCidrs = "private_address_cidrs"
private const val KeyProxyAppListMode = "proxy_app_list_mode"

private val SubscriptionHwidLock = Any()

internal const val KeyServiceControlKeyguardEnabled = "service_control_keyguard_enabled"

internal const val KeyServiceControlKeyguardLockStart = "service_control_keyguard_lock_start"

internal const val KeyServiceControlKeyguardLockStop = "service_control_keyguard_lock_stop"

internal const val KeyServiceControlKeyguardUnlockStart = "service_control_keyguard_unlock_start"

internal const val KeyServiceControlKeyguardUnlockStop = "service_control_keyguard_unlock_stop"
