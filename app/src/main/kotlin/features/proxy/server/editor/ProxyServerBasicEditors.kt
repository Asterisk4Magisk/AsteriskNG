// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import app.R
import features.proxy.server.model.HTTP
import features.proxy.server.model.Shadowsocks
import features.proxy.server.model.ShadowsocksMethods
import features.proxy.server.model.Socks
import top.yukonga.miuix.kmp.basic.SmallTitle

internal fun LazyListScope.httpProxyServer(httpEdit: HTTP) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), httpEdit.remarks) { httpEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), httpEdit.server) { httpEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), httpEdit.port, digitsOnly = true) { httpEdit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_username_optional), httpEdit.user ?: "") { httpEdit.user = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_password_optional), httpEdit.password ?: "") { httpEdit.password = it }
        ProxyEditorHeadersField(httpEdit.headers) { httpEdit.headers = it }
    }
    proxySecurity(httpEdit.parms, allowReality = false)
}

internal fun LazyListScope.socksProxyServer(socksEdit: Socks) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), socksEdit.remarks) { socksEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), socksEdit.server) { socksEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), socksEdit.port, digitsOnly = true) { socksEdit.port = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_username_optional), socksEdit.user ?: "") { socksEdit.user = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_password_optional), socksEdit.password ?: "") { socksEdit.password = it }
    }
    proxySecurity(socksEdit.parms, allowReality = false)
}

internal fun LazyListScope.shadowsocksProxyServer(ssEdit: Shadowsocks) {
    item(key = "properties") {
        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), ssEdit.remarks) { ssEdit.remarks = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_server), ssEdit.server) { ssEdit.server = it }
        ProxyEditorTextField(stringResource(R.string.proxy_editor_port), ssEdit.port, digitsOnly = true) { ssEdit.port = it }

        ProxyEditorTextField(stringResource(R.string.proxy_editor_password), ssEdit.password) { ssEdit.password = it }
        proxyEditorSelectField(
            title = stringResource(R.string.proxy_editor_method),
            options = ShadowsocksMethods,
            value = ssEdit.method,
        ) { ssEdit.method = it }
    }
}
