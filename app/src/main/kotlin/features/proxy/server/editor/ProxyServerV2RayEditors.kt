// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.server.model.Trojan
import features.proxy.server.model.VLESS
import features.proxy.server.model.VMess
import features.proxy.server.model.VlessFlows
import features.proxy.server.model.VmessUrlCiphers
import top.yukonga.miuix.kmp.basic.SmallTitle

internal fun LazyListScope.vmessProxyServer(vmessEdit: VMess) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), vmessEdit.remarks) { vmessEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), vmessEdit.server) { vmessEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), vmessEdit.port, digitsOnly = true) { vmessEdit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_user_id), vmessEdit.id) { vmessEdit.id = it }
        proxyEditorSelectField(
            title = stringResource(R.string.proxy_editor_encryption),
            options = VmessUrlCiphers,
            value = vmessEdit.encryption.ifBlank { "auto" },
        ) { vmessEdit.encryption = it }
    }
}

internal fun LazyListScope.trojanProxyServer(trojanEdit: Trojan) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), trojanEdit.remarks) { trojanEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), trojanEdit.server) { trojanEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), trojanEdit.port, digitsOnly = true) { trojanEdit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_password), trojanEdit.password) { trojanEdit.password = it }
    }
}

internal fun LazyListScope.vlessProxyServer(vlessEdit: VLESS, showFlow: Boolean) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), vlessEdit.remarks) { vlessEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), vlessEdit.server) { vlessEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), vlessEdit.port, digitsOnly = true) { vlessEdit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_user_id), vlessEdit.id) { vlessEdit.id = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_encryption), vlessEdit.encryption.ifBlank { "none" }) { vlessEdit.encryption = it }
        if (showFlow) {
            proxyEditorSelectField(
                title = stringResource(R.string.proxy_editor_flow),
                options = VlessFlows,
                value = vlessEdit.flow,
            ) { vlessEdit.flow = it }
        }
    }
}
