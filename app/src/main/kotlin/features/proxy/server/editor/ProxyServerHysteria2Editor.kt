// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.server.model.Hysteria2
import top.yukonga.miuix.kmp.basic.SmallTitle

private val ObfsOptions = listOf("none", "salamander", "gecko")

internal fun LazyListScope.hysteria2ProxyServer(hy2Edit: Hysteria2) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), hy2Edit.remarks) { hy2Edit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), hy2Edit.server) { hy2Edit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), hy2Edit.port, digitsOnly = true) { hy2Edit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_auth), hy2Edit.auth) { hy2Edit.auth = it }
        val selectedObfs = proxyEditorSelectField(
            title = stringResource(R.string.proxy_editor_obfs_type),
            options = ObfsOptions,
            value = hy2Edit.obfs.ifEmpty { "none" },
        ) { hy2Edit.configureObfs(it) }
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
        SmallTitle(text = stringResource(R.string.proxy_editor_tls_settings))
        ProxyEditorTextField("SNI", hy2Edit.sni) { hy2Edit.sni = it }
        ProxyEditorFingerprintField(hy2Edit.fp) { hy2Edit.fp = it }
        ProxyEditorTextField("ALPN", hy2Edit.alpn) { hy2Edit.alpn = it }
        ProxyEditorTextField("EchConfigList", hy2Edit.ech) { hy2Edit.ech = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_certificate_fingerprint), hy2Edit.pinSHA256) { hy2Edit.pinSHA256 = it }
        ProxyEditorTextField("VerifyPeerCertByName", hy2Edit.vcn) { hy2Edit.vcn = it }
    }
}
