// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import utils.proxyUrlHost
import utils.proxyUrlRemarks
import utils.putIfNotBlank
import utils.setProxyUrlHost

internal val VlessFlows = listOf("", "xtls-rprx-vision", "xtls-rprx-vision-udp443")

@Serializable
data class VLESS(
    var remarks: String = "",
    var id: String = "",
    var server: String = "",
    var port: String = "",
    var encryption: String = "",
    var flow: String = "",
    var parms: V2RayParameters = V2RayParameters(),
) : UrlProxyServer<VLESS> {
    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "VLESS")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = ProxyServerConstants.PROTOCOL_VLESS,
            settings = buildJsonObject {
                put("address", server)
                put("port", port.toXrayPort())
                put("id", id)
                put("encryption", encryption.ifBlank { "none" })
                if (!usesXdrive) putIfNotBlank("flow", flow)
            },
            streamSettings = parms.toXrayStreamSettings(),
        )
    }

    override fun parse(url: Url): VLESS {
        // VLESS query values use literal '+', which Ktor otherwise decodes as a space.
        val link = if ('+' in url.encodedQuery) Url(url.toString().replace("+", "%2B")) else url
        this.remarks = url.proxyUrlRemarks()
        this.id = url.user ?: ""
        this.server = url.proxyUrlHost()
        this.port = url.port.toString()
        this.encryption = link.parameters["encryption"] ?: "none"
        this.flow = link.parameters["flow"] ?: ""
        this.parms = this.parms.parse(link, "raw", "none")
        if (parms.type == V2RayTransportRaw && parms.headerType.isNullOrBlank()) {
            parms.headerType = "none"
        }
        return this
    }

    override fun getUrl(): String {
        return URLBuilder().apply {
            protocol = URLProtocol.createOrDefault(ProxyServerConstants.PROTOCOL_VLESS)
            setProxyUrlHost(this@VLESS.server)
            this@VLESS.port.toIntOrNull()?.let { port = it }
            user = this@VLESS.id
            if (this@VLESS.encryption.isNotBlank()) {
                parameters.append("encryption", this@VLESS.encryption)
            }
            if (!this@VLESS.usesXdrive && this@VLESS.flow.isNotBlank()) {
                parameters.append("flow", this@VLESS.flow)
            }
            appendProxyParameters(this@VLESS.parms)
            fragment = this@VLESS.remarks
        }.buildString()
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateCommonServerFields(remarks, server, port)
        validateBasicV2RayParameters(parms)
        validateRequired(id, "user ID")
    }

    override fun validateAdditional(): List<ProxyServerValidationIssue> = buildList {
        validateOptionalXrayUserId(id)
        validateVlessEncryption(encryption)
        if (usesXdrive) {
            val value = encryption.takeUnless { it.equals("none", ignoreCase = true) }
            validateRequired(value, "encryption method")
        } else {
            if (flow.isNotBlank()) {
                val usesVlessEncryption = encryption.isNotBlank() && encryption != "none"
                val transport = parms.type.ifBlank { "raw" }
                val usesRawTransport = transport in setOf("tcp", "raw")
                val usesSecureTransport = parms.security in setOf("tls", "reality")
                if (!usesVlessEncryption && (!usesRawTransport || !usesSecureTransport)) {
                    addIssue(ProxyServerValidationError.VlessVisionFlowUnsupported)
                }
            }
            validateAllowed(flow, "flow", VlessFlows, allowBlank = true)
        }
        validateV2RayParameters(parms, allowXdrive = true)
    }
}
