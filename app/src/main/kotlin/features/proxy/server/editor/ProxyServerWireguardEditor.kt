// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.server.model.Wireguard
import top.yukonga.miuix.kmp.basic.SmallTitle
import ui.text.formatTemplate

internal fun LazyListScope.wireguardProxyServer(wgEdit: Wireguard) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), wgEdit.remarks) { wgEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), wgEdit.server) { wgEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), wgEdit.port, digitsOnly = true) { wgEdit.port = it }
        ProxyEditorTextField("SecretKey", wgEdit.secretKey) { wgEdit.secretKey = it }
        ProxyEditorTextField("PublicKey", wgEdit.publicKey) { wgEdit.publicKey = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_preshared_key_optional), wgEdit.preSharedKey) { wgEdit.preSharedKey = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_reserved_optional), wgEdit.reserved) { wgEdit.reserved = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_local_address_optional), wgEdit.address) { wgEdit.address = it }
        ProxyEditorTextField("AllowedIPs", wgEdit.allowedIPs) { wgEdit.allowedIPs = it }
        ProxyEditorTextField("PersistentKeepalive", wgEdit.keepAlive, digitsOnly = true) { wgEdit.keepAlive = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_mtu_optional), wgEdit.mtu, digitsOnly = true) { wgEdit.mtu = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remote_dns_optional), wgEdit.remoteDNS) { wgEdit.remoteDNS = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_final_mask), wgEdit.finalMask, multiLine = true) { wgEdit.finalMask = it }
    }
    wgEdit.additionalPeers.forEachIndexed { index, peer ->
        item(key = "peer-$index") {
            SmallTitle(text = stringResource(R.string.proxy_editor_wireguard_peer).formatTemplate("index" to index + 2))
            ProxyEditorTextField(stringResource(R.string.proxy_editor_server), peer.server) { peer.server = it }
            ProxyEditorTextField(stringResource(R.string.proxy_editor_port), peer.port, digitsOnly = true) { peer.port = it }
            ProxyEditorTextField("PublicKey", peer.publicKey) { peer.publicKey = it }
            ProxyEditorTextField(stringResource(R.string.proxy_editor_preshared_key_optional), peer.preSharedKey) {
                peer.preSharedKey = it
            }
            ProxyEditorTextField("AllowedIPs", peer.allowedIPs) { peer.allowedIPs = it }
            ProxyEditorTextField("PersistentKeepalive", peer.keepAlive, digitsOnly = true) { peer.keepAlive = it }
        }
    }
}
