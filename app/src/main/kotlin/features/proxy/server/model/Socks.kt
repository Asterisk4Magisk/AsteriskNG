// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.serialization.Serializable
import utils.proxyUrlHost
import utils.proxyUrlRemarks

@Serializable
data class Socks(
    var remarks: String = "",
    var server: String = "",
    var port: String = "443",
    var user: String? = null,
    var password: String? = null,
    var parms: V2RayParameters = V2RayParameters(),
) : UrlProxyServer<Socks> {
    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "Socks")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = ProxyServerConstants.PROTOCOL_SOCKS,
            settings = userPasswordOutboundSettings(server, port, user, password),
            streamSettings = parms.takeIf { it.security == "tls" }?.toXrayStreamSettings(),
        )
    }

    override fun parse(url: Url): Socks {
        require(url.parameters["security"].orEmpty() in setOf("", "none") &&
            url.parameters["tls"].orEmpty().lowercase() in setOf("", "false", "0", "none"))
        this.remarks = url.proxyUrlRemarks()
        this.server = url.proxyUrlHost()
        this.port = url.port.takeIf { it > 0 }?.toString() ?: "1080"
        url.userPasswordOrNull()?.let { [user, password] ->
            this.user = user
            this.password = password
        }
        return this
    }

    override fun getUrl(): String =
        userPasswordProxyUrl(
            URLProtocol(ProxyServerConstants.PROTOCOL_SOCKS, 0),
            server,
            port,
            user,
            password,
            remarks,
        )

    override fun update(other: ProxyServer<*>) {
        if (other !is Socks) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            server = other.server
            port = other.port
            user = other.user
            password = other.password
            parms = other.parms.copy()
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateCommonServerFields(remarks, server, port)
        validateOptionalFingerprint(parms.activeFingerprint)
    }

    override fun validateFull(): List<ProxyServerValidationIssue> = buildList {
        addAll(validateBasic())
        validateOptionalUserPassword(user, password)
        validateV2RayParameters(parms)
    }
}
