// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.R
import engine.network.isValidFakeIpIpv4Pool
import engine.network.isIpAddress
import features.settings.DnsSettingsDraft
import top.yukonga.miuix.kmp.basic.TextButton
import ui.components.AdaptiveBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import ui.components.StringListEditor
import utils.toTrimmedNonEmptyDistinctList


private const val DnsHostSeparator = ':'
private val XrayDnsUrlSchemes = setOf(
    "https",
    "h2c",
    "https+local",
    "h2c+local",
    "quic+local",
    "tcp",
    "tcp+local",
)


@Composable
internal fun DnsSettingsBottomSheet(
    show: Boolean,
    draft: DnsSettingsDraft,
    onDraftChange: (DnsSettingsDraft) -> Unit,
    onDismissRequest: () -> Unit,
    onSave: (DnsSettingsDraft) -> Unit,
) {
    val proxyDnsEntries = draft.proxyDns.toTrimmedNonEmptyDistinctList()
    val directDnsEntries = draft.directDns.toTrimmedNonEmptyDistinctList()
    val directDnsDomainEntries = draft.directDnsDomains.toTrimmedNonEmptyDistinctList()
    val dnsHostsInvalidMessage = stringResource(R.string.settings_dns_hosts_invalid)
    val dnsHostEntries = draft.dnsHosts.toTrimmedNonEmptyDistinctList()
    val dnsServerInvalidMessage = stringResource(R.string.settings_dns_server_invalid)
    val dnsDomainInvalidMessage = stringResource(R.string.settings_dns_domain_invalid)
    val effectiveFakeDnsEnabled = draft.enableVpnLocalDns && draft.enableFakeDns
    val fakeDnsPoolError = stringResource(R.string.settings_fake_ip_pool_invalid)
        .takeIf { effectiveFakeDnsEnabled && !isValidFakeIpIpv4Pool(draft.fakeDnsIpv4Pool) }
    AdaptiveBottomSheet(
        show = show,
        title = stringResource(R.string.settings_dns),
        startAction = {
            TextButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismissRequest,
            )
        },
        endAction = {
            TextButton(
                text = stringResource(R.string.common_save),
                enabled = fakeDnsPoolError == null,
                onClick = {
                    onSave(
                        draft.copy(
                            enableFakeDns = effectiveFakeDnsEnabled,
                            fakeDnsIpv4Pool = draft.fakeDnsIpv4Pool.trim(),
                            proxyDns = proxyDnsEntries,
                            directDns = directDnsEntries,
                            directDnsDomains = directDnsDomainEntries,
                            dnsHosts = dnsHostEntries,
                        ),
                    )
                },
            )
        },
        onDismissRequest = onDismissRequest,
    ) {
        SettingsSheetContent {
            SwitchPreference(
                title = stringResource(R.string.settings_vpn_local_dns),
                summary = stringResource(R.string.settings_vpn_local_dns_summary),
                checked = draft.enableVpnLocalDns,
                onCheckedChange = { enabled ->
                    onDraftChange(draft.copy(enableVpnLocalDns = enabled, enableFakeDns = enabled && draft.enableFakeDns))
                },
            )
            AnimatedVisibility(
                visible = draft.enableVpnLocalDns,
                enter = fadeIn() + expandVertically(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                SwitchPreference(
                    title = "FakeDNS",
                    summary = stringResource(R.string.settings_fake_dns_summary),
                    checked = effectiveFakeDnsEnabled,
                    onCheckedChange = { onDraftChange(draft.copy(enableFakeDns = it)) },
                )
            }
            AnimatedVisibility(
                visible = effectiveFakeDnsEnabled,
                enter = fadeIn() + expandVertically(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(Modifier.padding(top = SettingsSheetFieldSpacing)) {
                    SettingsTextField(
                        value = draft.fakeDnsIpv4Pool,
                        onValueChange = { onDraftChange(draft.copy(fakeDnsIpv4Pool = it)) },
                        label = stringResource(R.string.settings_fake_dns_pool),
                        errorText = fakeDnsPoolError,
                    )
                }
            }
            SwitchPreference(
                title = stringResource(R.string.settings_resolve_proxy_server_domain),
                summary = stringResource(R.string.settings_resolve_proxy_server_domain_summary),
                checked = draft.enableResolveProxyServerDomain,
                onCheckedChange = { onDraftChange(draft.copy(enableResolveProxyServerDomain = it)) },
            )
            SwitchPreference(
                title = stringResource(R.string.settings_direct_dns_resolve_proxy_server_domains),
                summary = stringResource(R.string.settings_direct_dns_resolve_proxy_server_domains_summary),
                checked = draft.enableDirectDnsForProxyServerDomains,
                onCheckedChange = { onDraftChange(draft.copy(enableDirectDnsForProxyServerDomains = it)) },
            )
            SwitchPreference(
                title = stringResource(R.string.settings_dns_parallel_query),
                summary = stringResource(R.string.settings_dns_parallel_query_summary),
                checked = draft.enableDnsParallelQuery,
                onCheckedChange = { onDraftChange(draft.copy(enableDnsParallelQuery = it)) },
            )
            SwitchPreference(
                title = stringResource(R.string.settings_dns_serve_stale),
                summary = stringResource(R.string.settings_dns_serve_stale_summary),
                checked = draft.enableDnsServeStale,
                onCheckedChange = { onDraftChange(draft.copy(enableDnsServeStale = it)) },
            )
            SwitchPreference(
                title = stringResource(R.string.settings_dns_validate_region),
                summary = stringResource(R.string.settings_dns_validate_region_summary),
                checked = draft.enableDnsValidateRegion,
                onCheckedChange = { onDraftChange(draft.copy(enableDnsValidateRegion = it)) },
            )
            Spacer(Modifier.height(12.dp))
            StringListEditor(
                editorKey = "direct-dns:$show",
                title = stringResource(R.string.settings_direct_dns),
                values = directDnsEntries,
                onValuesChange = { onDraftChange(draft.copy(directDns = it.toTrimmedNonEmptyDistinctList())) },
                emptyText = stringResource(R.string.settings_direct_dns_empty),
                validateInput = { dnsServerInputError(it, dnsServerInvalidMessage) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StringListEditor(
                editorKey = "direct-dns-domains:$show",
                title = stringResource(R.string.settings_direct_dns_domains),
                values = directDnsDomainEntries,
                onValuesChange = { onDraftChange(draft.copy(directDnsDomains = it.toTrimmedNonEmptyDistinctList())) },
                emptyText = stringResource(R.string.settings_direct_dns_domains_empty),
                validateInput = { dnsDomainInputError(it, dnsDomainInvalidMessage) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StringListEditor(
                editorKey = "proxy-dns:$show",
                title = stringResource(R.string.settings_proxy_dns),
                values = proxyDnsEntries,
                onValuesChange = { onDraftChange(draft.copy(proxyDns = it.toTrimmedNonEmptyDistinctList())) },
                emptyText = stringResource(R.string.settings_proxy_dns_empty),
                validateInput = { dnsServerInputError(it, dnsServerInvalidMessage) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            StringListEditor(
                editorKey = "dns-hosts:$show",
                title = stringResource(R.string.settings_dns_hosts),
                description = stringResource(R.string.settings_dns_hosts_format),
                values = dnsHostEntries,
                onValuesChange = { onDraftChange(draft.copy(dnsHosts = it.toTrimmedNonEmptyDistinctList())) },
                emptyText = stringResource(R.string.settings_dns_hosts_empty),
                validateInput = { dnsHostInputError(it, dnsHostsInvalidMessage) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun dnsServerInputError(input: String, invalidMessage: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return invalidMessage
    return if (isXrayDnsServer(trimmed)) null else invalidMessage
}

private fun isXrayDnsServer(value: String): Boolean {
    if (value.equals("localhost", ignoreCase = true) || value.equals("fakedns", ignoreCase = true)) {
        return true
    }

    val schemeEnd = value.indexOf("://")
    if (schemeEnd >= 0) {
        val scheme = value.substring(0, schemeEnd).lowercase()
        if (scheme !in XrayDnsUrlSchemes) return false
        val authority = value.substring(schemeEnd + 3)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
        return isXrayDnsAuthority(authority)
    }

    return isIpAddress(value) || (!value.contains(":") && isDnsHostDomain(value))
}

private fun isXrayDnsAuthority(authority: String): Boolean {
    val trimmed = authority.trim()
    if (trimmed.isBlank()) return false

    if (trimmed.startsWith("[")) {
        val closeBracketIndex = trimmed.indexOf(']')
        if (closeBracketIndex <= 1) return false
        val host = trimmed.substring(1, closeBracketIndex)
        val rest = trimmed.substring(closeBracketIndex + 1)
        return isIpAddress(host) && (rest.isEmpty() || rest.startsWith(":") && isPort(rest.drop(1)))
    }

    val colonCount = trimmed.count { it == ':' }
    if (colonCount == 0) {
        return isIpAddress(trimmed) || isDnsHostDomain(trimmed)
    }
    if (colonCount == 1) {
        val host = trimmed.substringBefore(':')
        val port = trimmed.substringAfter(':')
        return (isIpAddress(host) || isDnsHostDomain(host)) && isPort(port)
    }

    return isIpAddress(trimmed)
}

private fun dnsDomainInputError(input: String, invalidMessage: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return invalidMessage
    if (trimmed.startsWith("regexp:", ignoreCase = true)) {
        return if (trimmed.substringAfter(":").isBlank()) invalidMessage else null
    }

    val supportedPrefix = trimmed.substringBefore(":", missingDelimiterValue = "")
        .lowercase()
        .takeIf { it in setOf("domain", "full", "keyword", "geosite", "ext") }
    if (supportedPrefix != null) {
        return if (trimmed.substringAfter(":").isBlank()) invalidMessage else null
    }

    return if (trimmed.contains("://") || trimmed.contains("/")) invalidMessage else null
}

private fun dnsHostInputError(input: String, invalidMessage: String): String? {
    val separatorIndex = input.indexOf(DnsHostSeparator)
    if (separatorIndex <= 0 || separatorIndex == input.lastIndex) return invalidMessage

    val domain = input.substring(0, separatorIndex).trim()
    val addresses = input.substring(separatorIndex + 1)
        .split(",")
        .map { it.trim().trim('[', ']') }

    if (!isDnsHostDomain(domain)) return invalidMessage
    if (addresses.isEmpty() || addresses.any { it.isEmpty() || !isIpAddress(it) }) return invalidMessage
    return null
}

private fun isDnsHostDomain(domain: String): Boolean {
    val normalized = domain.removeSuffix(".")
    if (normalized.isEmpty() || normalized.length > 253) return false
    if (normalized.any { it.isWhitespace() || it == '/' || it == DnsHostSeparator }) return false

    return normalized.split(".").all { label ->
        label.isNotEmpty() &&
            label.length <= 63 &&
            label.first() != '-' &&
            label.last() != '-' &&
            label.all { it.isLetterOrDigit() || it == '-' }
    }
}
