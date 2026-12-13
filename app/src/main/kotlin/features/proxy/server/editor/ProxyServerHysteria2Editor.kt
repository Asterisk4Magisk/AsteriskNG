// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.R
import features.proxy.server.model.Hysteria2
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

internal fun LazyListScope.hysteria2ProxyServer(hy2Edit: Hysteria2) {
    item(key = "properties") {
        val obfsOptions = remember {
            val types = listOf("none", "salamander", "gecko")
            if (hy2Edit.obfs.isNotEmpty() && hy2Edit.obfs !in types) types + hy2Edit.obfs else types
        }
        val obfs = remember {
            mutableIntStateOf(obfsOptions.indexOf(hy2Edit.obfs).coerceAtLeast(0))
        }
        val selectedObfs = obfsOptions[obfs.intValue]
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), hy2Edit.remarks) { hy2Edit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), hy2Edit.server) { hy2Edit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), hy2Edit.port, digitsOnly = true) { hy2Edit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_auth), hy2Edit.auth) { hy2Edit.auth = it }
        OverlayDropdownPreference(
            title = stringResource(R.string.proxy_editor_obfs_type),
            items = obfsOptions,
            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp),
            selectedIndex = obfs.intValue,
            onSelectedIndexChange = { index ->
                if (obfs.intValue != index) {
                    obfs.intValue = index
                    hy2Edit.configureObfs(obfsOptions[index])
                }
            },
        )
        AnimatedVisibility(
            visible = selectedObfs != "none",
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            ProxyEditorTextField(stringResource(R.string.proxy_editor_obfs_password), hy2Edit.obfsPassword) {
                hy2Edit.obfsPassword = it
            }
        }
        AnimatedVisibility(
            visible = selectedObfs == "gecko",
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                ProxyEditorTextField(
                    stringResource(R.string.proxy_editor_gecko_min_packet_size),
                    hy2Edit.minPacketSize,
                    digitsOnly = true,
                ) { hy2Edit.minPacketSize = it }
                ProxyEditorTextField(
                    stringResource(R.string.proxy_editor_gecko_max_packet_size),
                    hy2Edit.maxPacketSize,
                    digitsOnly = true,
                ) { hy2Edit.maxPacketSize = it }
            }
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_mport), hy2Edit.mport) { hy2Edit.mport = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_mport_hop_interval), hy2Edit.mportHopInt) { hy2Edit.mportHopInt = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_down_bandwidth), hy2Edit.down) { hy2Edit.down = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_up_bandwidth), hy2Edit.up) { hy2Edit.up = it }
    }
    item(key = "tls") {
        val fingerprintOptions = remember {
            val values = listOf("", "chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq", "random", "randomized")
            if (hy2Edit.fp in values) values else values + hy2Edit.fp
        }
        val fingerprint = remember {
            mutableIntStateOf(fingerprintOptions.indexOf(hy2Edit.fp).coerceAtLeast(0))
        }
        SmallTitle(text = stringResource(R.string.proxy_editor_tls_settings))
        ProxyEditorTextField("SNI", hy2Edit.sni) { hy2Edit.sni = it }
        OverlayDropdownPreference(
            title = stringResource(R.string.proxy_editor_tls_fingerprint),
            items = fingerprintOptions,
            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp),
            selectedIndex = fingerprint.intValue,
            onSelectedIndexChange = { index ->
                fingerprint.intValue = index
                hy2Edit.fp = fingerprintOptions[index]
            },
        )
        ProxyEditorTextField("ALPN", hy2Edit.alpn) { hy2Edit.alpn = it }
        ProxyEditorTextField("EchConfigList", hy2Edit.ech) { hy2Edit.ech = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_certificate_fingerprint), hy2Edit.pinSHA256) { hy2Edit.pinSHA256 = it }
        ProxyEditorTextField("VerifyPeerCertByName", hy2Edit.vcn) { hy2Edit.vcn = it }
    }
}
