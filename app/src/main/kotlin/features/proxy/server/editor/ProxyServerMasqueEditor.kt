// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.server.model.Masque
import features.proxy.server.model.MasqueAlpnOptions
import top.yukonga.miuix.kmp.basic.SmallTitle

internal fun LazyListScope.masqueProxyServer(masqueEdit: Masque) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), masqueEdit.remarks) {
            masqueEdit.remarks = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), masqueEdit.server) {
            masqueEdit.server = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), masqueEdit.port, digitsOnly = true) {
            masqueEdit.port = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_username_optional), masqueEdit.user) {
            masqueEdit.user = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_password_optional), masqueEdit.pass) {
            masqueEdit.pass = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_masque_host_optional), masqueEdit.host) {
            masqueEdit.host = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_masque_path_optional), masqueEdit.path) {
            masqueEdit.path = it
        }
        ProxyEditorTextField("Headers", masqueEdit.headers, multiLine = true) {
            masqueEdit.headers = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_masque_remote_dns_optional), masqueEdit.remoteDNS) {
            masqueEdit.remoteDNS = it
        }
    }
    item(key = "tls") {
        SmallTitle(text = stringResource(R.string.proxy_editor_tls_settings))
        ProxyEditorTextField("SNI", masqueEdit.sni) {
            masqueEdit.sni = it
        }
        proxyEditorSelectField("ALPN", MasqueAlpnOptions, masqueEdit.alpn) { masqueEdit.alpn = it }
        ProxyEditorFingerprintField(masqueEdit.fingerprint) { masqueEdit.fingerprint = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_certificate_fingerprint), masqueEdit.pinSHA256) {
            masqueEdit.pinSHA256 = it
        }
        ProxyEditorTextField("VerifyPeerCertByName", masqueEdit.verifyPeerCertByName) {
            masqueEdit.verifyPeerCertByName = it
        }
    }
    item(key = "warp") {
        SmallTitle(text = stringResource(R.string.proxy_editor_masque_warp_settings))
        ProxyEditorTextField("PrivateKey", masqueEdit.warpPrivateKey) {
            masqueEdit.warpPrivateKey = it
        }
        ProxyEditorTextField("PublicKey", masqueEdit.warpPublicKey) {
            masqueEdit.warpPublicKey = it
        }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_masque_warp_address), masqueEdit.warpAddress) {
            masqueEdit.warpAddress = it
        }
    }
    item(key = "finalmask") {
        ProxyEditorTextField(stringResource(R.string.proxy_editor_final_mask), masqueEdit.finalMask, multiLine = true) {
            masqueEdit.finalMask = it
        }
    }
}
