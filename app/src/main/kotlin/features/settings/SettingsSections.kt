// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings

import android.os.Build
import app.modes.RunModeBpf2Socks
import app.modes.RunModeTun2Socks
import app.modes.RunModeVpnService
import features.enhancement.EnhancementModulePreference
import app.modes.supportsAppListEnhancement
import app.modes.isRootRunMode
import app.modes.isRootSleepSupportAvailable
import app.modes.supportsRootEbpfMatcher
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.R
import androidx.compose.ui.res.stringResource
import system.AndroidLauncherIcon
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.SmallTitle
import ui.components.DeferredDropdownPreference
import ui.components.DropdownPreference
import ui.components.WarningConfirmDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun SettingsAppearanceSection(
    colorModeOptions: List<String>,
    colorMode: Int,
    keyColorOptions: List<String>,
    seedIndex: Int,
    languageOptions: List<String>,
    languageMode: Int,
    isThemeColorMode: Boolean,
    enableAllProxyGroup: Boolean,
    enableDeletionConfirmation: Boolean,
    onColorModeChange: (Int) -> Unit,
    onSeedIndexChange: (Int) -> Unit,
    onLanguageModeChange: (Int) -> Unit,
    onEnableAllProxyGroupChange: (Boolean) -> Unit,
    onEnableDeletionConfirmationChange: (Boolean) -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_app))
    SettingsSectionCard {
        DropdownPreference(
            title = stringResource(R.string.settings_color_mode),
            items = colorModeOptions,
            selectedIndex = colorMode,
            onSelectedIndexChange = onColorModeChange,
        )
        AnimatedVisibility(
            visible = isThemeColorMode,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            DropdownPreference(
                title = stringResource(R.string.settings_theme_color),
                items = keyColorOptions,
                selectedIndex = seedIndex,
                onSelectedIndexChange = onSeedIndexChange,
            )
        }
        DeferredDropdownPreference(
            title = stringResource(R.string.settings_language),
            items = languageOptions.map { DropdownItem(text = it) },
            selectedIndex = languageMode,
            onSelectedIndexChange = onLanguageModeChange,
        )
        SwitchPreference(
            title = stringResource(R.string.settings_enable_all_proxy_group),
            summary = stringResource(R.string.settings_enable_all_proxy_group_summary),
            checked = enableAllProxyGroup,
            onCheckedChange = onEnableAllProxyGroupChange,
        )
        SwitchPreference(
            title = stringResource(R.string.settings_deletion_confirmation),
            summary = stringResource(R.string.settings_deletion_confirmation_summary),
            checked = enableDeletionConfirmation,
            onCheckedChange = onEnableDeletionConfirmationChange,
        )
    }
}

@Composable
internal fun SettingsPrivacySection(
    hideRecentTasks: Boolean,
    onHideRecentTasksChange: (Boolean) -> Unit,
    allowScreenshots: Boolean,
    onAllowScreenshotsChange: (Boolean) -> Unit,
    hideLauncherIcon: Boolean,
    onHideLauncherIconChange: (Boolean) -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_privacy))
    SettingsSectionCard {
        SwitchPreference(
            title = stringResource(R.string.settings_hide_recent_tasks),
            summary = stringResource(R.string.settings_hide_recent_tasks_summary),
            checked = hideRecentTasks,
            onCheckedChange = onHideRecentTasksChange,
        )
        SwitchPreference(
            title = stringResource(R.string.settings_allow_screenshots),
            summary = stringResource(R.string.settings_allow_screenshots_summary),
            checked = allowScreenshots,
            onCheckedChange = onAllowScreenshotsChange,
        )
        if (AndroidLauncherIcon.isSupported) {
            HideLauncherIconPreference(
                hideLauncherIcon = hideLauncherIcon,
                onHideLauncherIconChange = onHideLauncherIconChange,
            )
        }
    }
}

@Composable
private fun HideLauncherIconPreference(
    hideLauncherIcon: Boolean,
    onHideLauncherIconChange: (Boolean) -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }
    val dialCode = AndroidLauncherIcon.DIAL_CODE
    SwitchPreference(
        title = stringResource(R.string.settings_hide_launcher_icon),
        summary = stringResource(R.string.settings_hide_launcher_icon_summary, dialCode),
        checked = hideLauncherIcon,
        onCheckedChange = { hide ->
            if (hide) {
                showConfirm = true
            } else {
                onHideLauncherIconChange(false)
            }
        },
    )
    WarningConfirmDialog(
        show = showConfirm,
        title = stringResource(R.string.settings_hide_launcher_icon),
        summary = stringResource(R.string.settings_hide_launcher_icon_confirm, dialCode),
        dismissText = stringResource(R.string.common_cancel),
        confirmText = stringResource(R.string.common_ok),
        onDismissRequest = { showConfirm = false },
        onConfirm = {
            showConfirm = false
            onHideLauncherIconChange(true)
        },
    )
}

@Composable
internal fun SettingsGeneralSection(
    onOpenGroupManagement: () -> Unit,
    onOpenResourceManagement: () -> Unit,
    enableSniffing: Boolean,
    enableSniffingRouteOnly: Boolean,
    coreLogLevel: Int,
    enableAccessLog: Boolean,
    onOpenDnsSettings: () -> Unit,
    onEnableSniffingChange: (Boolean) -> Unit,
    onEnableSniffingRouteOnlyChange: (Boolean) -> Unit,
    onOpenTransportSettings: () -> Unit,
    onOpenProbeSettings: () -> Unit,
    onCoreLogLevelChange: (Int) -> Unit,
    onEnableAccessLogChange: (Boolean) -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_general))
    SettingsSectionCard {
        ArrowPreference(
            title = stringResource(R.string.settings_group_management),
            summary = stringResource(R.string.settings_group_management_summary),
            onClick = onOpenGroupManagement,
        )
        ArrowPreference(
            title = stringResource(R.string.settings_resource_management),
            summary = stringResource(R.string.settings_resource_management_summary),
            onClick = onOpenResourceManagement,
        )
        ArrowPreference(
            title = stringResource(R.string.settings_dns),
            summary = stringResource(R.string.settings_dns_summary),
            onClick = onOpenDnsSettings,
        )
        SwitchPreference(
            title = "Sniffing",
            summary = stringResource(R.string.settings_sniffing_summary),
            checked = enableSniffing,
            onCheckedChange = onEnableSniffingChange,
        )
        AnimatedVisibility(
            visible = enableSniffing,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SwitchPreference(
                title = stringResource(R.string.settings_sniffing_route_only),
                summary = stringResource(R.string.settings_sniffing_route_only_summary),
                checked = enableSniffingRouteOnly,
                onCheckedChange = onEnableSniffingRouteOnlyChange,
            )
        }
        ArrowPreference(
            title = stringResource(R.string.settings_transport),
            summary = stringResource(R.string.settings_transport_summary),
            onClick = onOpenTransportSettings,
        )
        ArrowPreference(
            title = stringResource(R.string.settings_probe),
            summary = stringResource(R.string.settings_probe_summary),
            onClick = onOpenProbeSettings,
        )
        DropdownPreference(
            title = stringResource(R.string.settings_log_level),
            items = SettingsLogLevelOptions,
            selectedIndex = coreLogLevel,
            onSelectedIndexChange = onCoreLogLevelChange,
        )
        SwitchPreference(
            title = stringResource(R.string.settings_record_access_log),
            checked = enableAccessLog,
            onCheckedChange = onEnableAccessLogChange,
        )
    }
}

@Composable
internal fun SettingsAdvancedSection(
    enableBroadcastControl: Boolean,
    enableIpv6: Boolean,
    enableIpv6Prefer: Boolean,
    runModeOptions: List<String>,
    runMode: Int,
    onEnableBroadcastControlChange: (Boolean) -> Unit,
    onEnableIpv6Change: (Boolean) -> Unit,
    onEnableIpv6PreferChange: (Boolean) -> Unit,
    onRunModeChange: (Int) -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_advanced))
    SettingsSectionCard {
        SwitchPreference(
            title = stringResource(R.string.settings_broadcast_control),
            summary = stringResource(R.string.settings_broadcast_control_summary),
            checked = enableBroadcastControl,
            onCheckedChange = onEnableBroadcastControlChange,
        )
        SwitchPreference(
            title = "IPv6",
            summary = stringResource(R.string.settings_ipv6_summary),
            checked = enableIpv6,
            onCheckedChange = onEnableIpv6Change,
        )
        AnimatedVisibility(
            visible = enableIpv6,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SwitchPreference(
                title = stringResource(R.string.settings_ipv6_prefer),
                summary = stringResource(R.string.settings_ipv6_prefer_summary),
                checked = enableIpv6Prefer,
                onCheckedChange = onEnableIpv6PreferChange,
            )
        }
        DropdownPreference(
            title = stringResource(R.string.settings_run_mode),
            items = runModeOptions,
            selectedIndex = runMode.coerceIn(runModeOptions.indices),
            onSelectedIndexChange = onRunModeChange,
        )
    }
}

@Composable
internal fun SettingsProxyModeSections(
    runMode: Int,
    localProxySettingsSummary: String,
    enableTrafficStatsNotification: Boolean,
    enableVpnPrivateAddressBypass: Boolean,
    enableVpnAppBypass: Boolean,
    enableVpnAppendHttpProxy: Boolean,
    enableVpnHevTun: Boolean,
    enableAutoConnect: Boolean,
    tunSettingsSummary: String,
    enableIpv6: Boolean,
    enableRootBootScript: Boolean,
    enableRootEbpfRules: Boolean,
    enableRootEbpfDirectCidrBypass: Boolean,
    enableRootSleepSupport: Boolean,
    enableRootFakeIcmp: Boolean,
    enableRootIpv6Disabler: Boolean,
    externalInterfacesSummary: String,
    ignoredInterfacesSummary: String,
    privateAddressCidrsSummary: String,
    onOpenLocalProxySettings: () -> Unit,
    onEnableTrafficStatsNotificationChange: (Boolean) -> Unit,
    onEnableVpnPrivateAddressBypassChange: (Boolean) -> Unit,
    onEnableVpnAppBypassChange: (Boolean) -> Unit,
    onEnableVpnAppendHttpProxyChange: (Boolean) -> Unit,
    onEnableVpnHevTunChange: (Boolean) -> Unit,
    onEnableAutoConnectChange: (Boolean) -> Unit,
    onOpenTunSettings: () -> Unit,
    onEnableRootBootScriptChange: (Boolean) -> Unit,
    onEnableRootEbpfRulesChange: (Boolean) -> Unit,
    onEnableRootEbpfDirectCidrBypassChange: (Boolean) -> Unit,
    onEnableRootSleepSupportChange: (Boolean) -> Unit,
    onEnableRootFakeIcmpChange: (Boolean) -> Unit,
    onEnableRootIpv6DisablerChange: (Boolean) -> Unit,
    onOpenExternalInterfaces: () -> Unit,
    onOpenServiceControl: () -> Unit,
    onOpenIgnoredInterfaces: () -> Unit,
    onOpenPrivateAddresses: () -> Unit,
) {
    AnimatedVisibility(
        visible = runMode == RunModeVpnService,
        enter = fadeIn() + expandVertically(),
        exit = ExitTransition.None,
    ) {
        Column {
            SmallTitle(text = stringResource(R.string.settings_proxy_vpn_service))
            SettingsSectionCard {
                SwitchPreference(
                    title = stringResource(R.string.settings_start_on_boot),
                    summary = stringResource(R.string.settings_auto_connect_summary),
                    checked = enableAutoConnect,
                    onCheckedChange = onEnableAutoConnectChange,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_local_proxy),
                    summary = localProxySettingsSummary,
                    onClick = onOpenLocalProxySettings,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_traffic_stats_notification),
                    summary = stringResource(R.string.settings_traffic_stats_notification_summary),
                    checked = enableTrafficStatsNotification,
                    onCheckedChange = onEnableTrafficStatsNotificationChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_vpn_bypass_private_addresses),
                    summary = stringResource(R.string.settings_vpn_bypass_private_addresses_summary),
                    checked = enableVpnPrivateAddressBypass,
                    onCheckedChange = onEnableVpnPrivateAddressBypassChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_vpn_allow_bypass),
                    summary = stringResource(R.string.settings_vpn_allow_bypass_summary),
                    checked = enableVpnAppBypass,
                    onCheckedChange = onEnableVpnAppBypassChange,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_vpn_append_http_proxy),
                        summary = stringResource(R.string.settings_vpn_append_http_proxy_summary),
                        checked = enableVpnAppendHttpProxy,
                        onCheckedChange = onEnableVpnAppendHttpProxyChange,
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.settings_vpn_hev_tun),
                    summary = stringResource(R.string.settings_vpn_hev_tun_summary),
                    checked = enableVpnHevTun,
                    onCheckedChange = onEnableVpnHevTunChange,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_tun),
                    summary = tunSettingsSummary,
                    onClick = onOpenTunSettings,
                )
            }
        }
    }
    AnimatedVisibility(
        visible = runMode.isRootRunMode(),
        enter = fadeIn() + expandVertically(),
        exit = ExitTransition.None,
    ) {
        Column {
            SmallTitle(
                text = stringResource(
                    when (runMode) {
                        RunModeTun2Socks -> R.string.settings_proxy_tun2socks
                        RunModeBpf2Socks -> R.string.settings_proxy_bpf2socks
                        else -> R.string.settings_proxy_tproxy
                    },
                ),
            )
            SettingsSectionCard {
                AnimatedVisibility(
                    visible = runMode.isRootRunMode(),
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_start_on_boot),
                        summary = stringResource(R.string.settings_root_boot_script_summary),
                        checked = enableRootBootScript,
                        onCheckedChange = onEnableRootBootScriptChange,
                    )
                }
                ArrowPreference(
                    title = stringResource(R.string.settings_service_control),
                    summary = stringResource(R.string.settings_service_control_summary),
                    onClick = onOpenServiceControl,
                )
                if (runMode.isRootSleepSupportAvailable()) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_root_sleep_support),
                        summary = stringResource(R.string.settings_root_sleep_support_summary),
                        checked = enableRootSleepSupport,
                        onCheckedChange = onEnableRootSleepSupportChange,
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.settings_root_fake_icmp),
                    summary = stringResource(R.string.settings_root_fake_icmp_summary),
                    checked = enableRootFakeIcmp,
                    onCheckedChange = onEnableRootFakeIcmpChange,
                )
                AnimatedVisibility(
                    visible = runMode.supportsRootEbpfMatcher(),
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_root_ebpf_matcher),
                        summary = stringResource(R.string.settings_root_ebpf_matcher_summary),
                        checked = enableRootEbpfRules,
                        onCheckedChange = onEnableRootEbpfRulesChange,
                    )
                }
                AnimatedVisibility(
                    visible = enableRootEbpfRules || runMode == RunModeBpf2Socks,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_root_ebpf_bypass_direct_cidrs),
                        summary = stringResource(R.string.settings_root_ebpf_bypass_direct_cidrs_summary),
                        checked = enableRootEbpfDirectCidrBypass,
                        onCheckedChange = onEnableRootEbpfDirectCidrBypassChange,
                    )
                }
                if (runMode.supportsAppListEnhancement()) {
                    EnhancementModulePreference()
                }
                AnimatedVisibility(
                    visible = !enableIpv6,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_root_ipv6_disabler),
                        summary = stringResource(R.string.settings_root_ipv6_disabler_summary),
                        checked = enableRootIpv6Disabler,
                        onCheckedChange = onEnableRootIpv6DisablerChange,
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.settings_traffic_stats_notification),
                    summary = stringResource(R.string.settings_traffic_stats_notification_summary),
                    checked = enableTrafficStatsNotification,
                    onCheckedChange = onEnableTrafficStatsNotificationChange,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_local_proxy),
                    summary = localProxySettingsSummary,
                    onClick = onOpenLocalProxySettings,
                )
                AnimatedVisibility(
                    visible = runMode == RunModeTun2Socks,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.settings_tun),
                        summary = tunSettingsSummary,
                        onClick = onOpenTunSettings,
                    )
                }
                Column {
                    ArrowPreference(
                        title = stringResource(R.string.settings_external_interfaces),
                        summary = externalInterfacesSummary,
                        onClick = onOpenExternalInterfaces,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.settings_ignored_interfaces),
                        summary = ignoredInterfacesSummary,
                        onClick = onOpenIgnoredInterfaces,
                    )
                    ArrowPreference(
                        title = stringResource(R.string.settings_private_addresses),
                        summary = privateAddressCidrsSummary,
                        onClick = onOpenPrivateAddresses,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsLogsSection(
    enableAccessLog: Boolean,
    onOpenCoreLogs: () -> Unit,
    onOpenAccessLogs: () -> Unit,
    onOpenLogcatLogs: () -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_logs))
    SettingsSectionCard {
        ArrowPreference(
            title = stringResource(R.string.core_logs_title),
            onClick = onOpenCoreLogs,
        )
        AnimatedVisibility(
            visible = enableAccessLog,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            ArrowPreference(
                title = stringResource(R.string.settings_access_logs),
                onClick = onOpenAccessLogs,
            )
        }
        ArrowPreference(
            title = stringResource(R.string.settings_logcat),
            onClick = onOpenLogcatLogs,
        )
    }
}

@Composable
internal fun SettingsBackupRestoreSection(
    onBackupUserData: () -> Unit,
    onRestoreUserData: () -> Unit,
) {
    SmallTitle(text = stringResource(R.string.settings_backup_restore))
    SettingsSectionCard {
        ArrowPreference(
            title = stringResource(R.string.settings_backup_user_data),
            summary = stringResource(R.string.settings_backup_user_data_summary),
            onClick = onBackupUserData,
        )
        ArrowPreference(
            title = stringResource(R.string.settings_restore_user_data),
            summary = stringResource(R.string.settings_restore_user_data_summary),
            onClick = onRestoreUserData,
        )
    }
}

@Composable
internal fun SettingsAboutSection(
    onOpenAbout: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    SmallTitle(text = stringResource(R.string.about_title))
    SettingsSectionCard(bottomPadding = 0.dp) {
        ArrowPreference(
            title = stringResource(R.string.settings_about_project),
            onClick = onOpenAbout,
        )
        ArrowPreference(
            title = stringResource(R.string.settings_open_source_licenses),
            onClick = onOpenLicenses,
        )
    }
}
