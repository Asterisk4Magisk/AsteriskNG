// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import kotlinx.serialization.Serializable
import utils.proxyUrlHost
import utils.proxyUrlRemarks

private val HttpProxyOptions = setOf(
    "type", "network", "headertype", "header_type", "security", "tls", "sni", "peer",
    "fp", "alpn", "ech", "pcs", "vcn",
) + ProxyUrlInsecureKeys.map { it.lowercase() }

@Serializable
data class HTTP(
    var remarks: String = "",
    var server: String = "",
    var port: String = "443",
    var user: String? = null,
    var password: String? = null,
    var parms: V2RayParameters = V2RayParameters(),
    var headers: String = "",
) : UrlProxyServer<HTTP> {
    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", if (parms.security == "tls") "HTTPS" else "HTTP")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = ProxyServerConstants.PROTOCOL_HTTP,
            settings = userPasswordOutboundSettings(server, port, user, password, headers.toXrayHttpHeaders("HTTP headers")),
            streamSettings = parms.takeIf { it.security == "tls" }?.toXrayStreamSettings(),
        )
    }

    override fun parse(url: Url): HTTP {
        val https = url.protocol == URLProtocol.HTTPS
        require(url.encodedPath in setOf("", "/")) { "HTTP proxy paths are not supported" }
        if (url.user.isNullOrBlank()) {
            require(url.parameters.names().all { it.lowercase() in HttpProxyOptions }) { "Unknown HTTP proxy option" }
        }
        parms.parse(url, "raw", if (https) "tls" else "none")
        require(!https || parms.security == "tls")
        require(parms.type == "raw" && parms.security in setOf("none", "tls") &&
            parms.headerType == "none" && parms.fm.isNullOrBlank() && parms.path.isNullOrBlank())
        this.remarks = url.proxyUrlRemarks()
        this.server = url.proxyUrlHost()
        this.port = url.port.toString()
        url.userPasswordOrNull()?.let { (user, password) ->
            this.user = user
            this.password = password
        }
        return this
    }

    override fun getUrl(): String =
        userPasswordProxyUrl(
            if (parms.security == "tls") URLProtocol.HTTPS else URLProtocol.HTTP,
            server, port, user, password, remarks, parms.takeIf { it.security == "tls" },
        )

    override fun update(other: ProxyServer<*>) {
        if (other !is HTTP) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            server = other.server
            port = other.port
            user = other.user
            password = other.password
            parms = other.parms.copy()
            headers = other.headers
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateCommonServerFields(remarks, server, port)
        validateBasicV2RayParameters(parms)
        if (runCatching { headers.toXrayHttpHeaders("HTTP headers") }.isFailure) {
            addIssue(ProxyServerValidationError.InvalidTransportHeaders)
        }
    }

    override fun validateFull(): List<ProxyServerValidationIssue> = buildList {
        addAll(validateBasic())
        validateOptionalUserPassword(user, password)
        validateV2RayParameters(parms)
    }
}
