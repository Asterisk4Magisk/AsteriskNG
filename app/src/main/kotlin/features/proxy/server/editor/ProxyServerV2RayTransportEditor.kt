// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.R
import features.proxy.server.model.GrpcModes
import features.proxy.server.model.RawHeaderTypes
import features.proxy.server.model.V2RayParameters
import features.proxy.server.model.V2RayTransportGrpc
import features.proxy.server.model.V2RayTransportHttpUpgrade
import features.proxy.server.model.V2RayTransportMkcp
import features.proxy.server.model.V2RayTransportRaw
import features.proxy.server.model.V2RayTransportWebSocket
import features.proxy.server.model.V2RayTransportXdrive
import features.proxy.server.model.V2RayTransportXhttp
import features.proxy.server.model.XdriveServices
import features.proxy.server.model.XhttpModes
import features.proxy.server.model.finalMaskText
import features.proxy.server.model.selectTransport
import features.proxy.server.model.toCanonicalV2RayTransportType
import features.proxy.server.model.transportOptions
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TlsSecurityOptions = listOf("none", "tls")
private val SecurityOptions = TlsSecurityOptions + "reality"

internal fun LazyListScope.v2rayServerTransport(
    params: V2RayParameters,
    drafts: MutableMap<String, V2RayParameters>,
    xdriveSelected: MutableState<Boolean>? = null,
) {
    item(key = "transport") {
        SmallTitle(text = stringResource(R.string.proxy_editor_transport))
        val selectedTransportType = proxyEditorSelectField(
            title = stringResource(R.string.proxy_editor_transport_type),
            options = transportOptions(allowXdrive = xdriveSelected != null),
            value = params.type.toCanonicalV2RayTransportType(),
        ) { next ->
            drafts[params.type.toCanonicalV2RayTransportType()] = params.copy()
            params.selectTransport(next, drafts[next])
            xdriveSelected?.value = next == V2RayTransportXdrive
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportRaw,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_raw))
                val headerType = proxyEditorSelectField(
                    title = stringResource(R.string.proxy_editor_header_type),
                    options = RawHeaderTypes,
                    value = params.headerType ?: "none",
                ) { params.headerType = it }
                AnimatedVisibility(
                    visible = headerType == "http",
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column {
                        ProxyEditorTextField("http host", params.host.orEmpty()) { params.host = it }
                        ProxyEditorTextField("http path", params.path.orEmpty()) { params.path = it }
                        ProxyEditorTextField(stringResource(R.string.proxy_editor_http_method), params.httpMethod.orEmpty()) {
                            params.httpMethod = it
                        }
                        ProxyEditorHeadersField(params.headers) { params.headers = it }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportMkcp,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_kcp))
                ProxyEditorTextField(stringResource(R.string.proxy_editor_mkcp_mtu), params.mtu ?: "", digitsOnly = true) { params.mtu = it }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_mkcp_tti), params.tti ?: "", digitsOnly = true) { params.tti = it }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportWebSocket,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_ws))
                ProxyEditorTextField("ws host", params.host ?: "") { params.host = it }
                ProxyEditorTextField("ws path", params.path ?: "") { params.path = it }
                ProxyEditorHeadersField(params.headers) { params.headers = it }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportHttpUpgrade,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_httpupgrade))
                ProxyEditorTextField("httpupgrade host", params.host ?: "") { params.host = it }
                ProxyEditorTextField("httpupgrade path", params.path ?: "") { params.path = it }
                ProxyEditorHeadersField(params.headers) { params.headers = it }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportXhttp,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_xhttp))
                proxyEditorSelectField(
                    title = stringResource(R.string.proxy_editor_xhttp_mode),
                    options = XhttpModes,
                    value = params.mode ?: "auto",
                ) { params.mode = it }
                ProxyEditorTextField("xhttp host", params.host ?: "") { params.host = it }
                ProxyEditorTextField("xhttp path", params.path ?: "") { params.path = it }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_xhttp_extra), params.extra ?: "", multiLine = true) { params.extra = it }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportGrpc,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_grpc))
                proxyEditorSelectField(
                    title = stringResource(R.string.proxy_editor_grpc_mode),
                    options = GrpcModes,
                    value = params.mode ?: "gun",
                ) { params.mode = it }
                ProxyEditorTextField("gRPC authority", params.authority ?: "") { params.authority = it }
                ProxyEditorTextField("gRPC serviceName", params.serviceName ?: "") { params.serviceName = it }
            }
        }
        AnimatedVisibility(
            visible = selectedTransportType == V2RayTransportXdrive,
            enter = fadeIn() + expandVertically(),
            exit = ExitTransition.None,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_transport_xdrive))
                Text(
                    text = stringResource(R.string.proxy_editor_xdrive_summary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
                proxyEditorSelectField(
                    title = stringResource(R.string.proxy_editor_xdrive_service),
                    options = XdriveServices,
                    value = params.xdriveService.orEmpty(),
                    defaultLabel = stringResource(R.string.proxy_editor_xdrive_service_default),
                ) { params.xdriveService = it.ifEmpty { null } }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_xdrive_remote_folder), params.xdriveRemoteFolder.orEmpty()) { params.xdriveRemoteFolder = it }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_xdrive_secrets), params.xdriveSecrets.orEmpty()) { params.xdriveSecrets = it }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_xdrive_extra), params.xdriveExtra ?: "", multiLine = true) { params.xdriveExtra = it }
            }
        }
        key(selectedTransportType) {
            ProxyEditorTextField(
                stringResource(R.string.proxy_editor_final_mask),
                params.finalMaskText().orEmpty(),
                multiLine = true,
            ) {
                params.fm = it
                if (selectedTransportType == V2RayTransportMkcp) {
                    params.headerType = "none"
                    params.seed = null
                    params.host = null
                }
            }
        }
    }
    proxySecurity(params, allowReality = xdriveSelected?.value != true)
}

internal fun LazyListScope.proxySecurity(params: V2RayParameters, allowReality: Boolean) {
    item(key = "security") {
        val security = proxyEditorSelectField(
            title = stringResource(R.string.proxy_editor_security),
            options = if (allowReality) SecurityOptions else TlsSecurityOptions,
            value = params.security.ifBlank { "none" },
        ) { params.security = it }
        // Only collapse when no replacement panel is entering.
        val securityExit = if (security == "none") shrinkVertically() + fadeOut() else ExitTransition.None
        AnimatedVisibility(
            visible = security == "tls",
            enter = fadeIn() + expandVertically(),
            exit = securityExit,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_tls_settings))
                ProxyEditorTextField("SNI", params.sni ?: "") { params.sni = it }
                ProxyEditorFingerprintField(params.fp) { params.fp = it }
                ProxyEditorTextField("ALPN", params.alpn.orEmpty()) { params.alpn = it }
                ProxyEditorTextField("EchConfigList", params.ech ?: "") { params.ech = it }
                ProxyEditorTextField(stringResource(R.string.proxy_editor_certificate_fingerprint), params.pcs ?: "") { params.pcs = it }
                ProxyEditorTextField("VerifyPeerCertByName", params.vcn ?: "") { params.vcn = it }
            }
        }
        AnimatedVisibility(
            visible = security == "reality",
            enter = fadeIn() + expandVertically(),
            exit = securityExit,
        ) {
            Column {
                SmallTitle(text = stringResource(R.string.proxy_editor_reality_settings))
                ProxyEditorTextField("SNI", params.sni ?: "") { params.sni = it }
                ProxyEditorFingerprintField(params.fp) { params.fp = it }
                ProxyEditorTextField("PublicKey", params.pbk ?: "") { params.pbk = it }
                ProxyEditorTextField("ShortId", params.sid ?: "") { params.sid = it }
                ProxyEditorTextField("SpiderX", params.spx ?: "") { params.spx = it }
                ProxyEditorTextField("Mldsa65Verify", params.pqv ?: "") { params.pqv = it }
            }
        }
    }
}
