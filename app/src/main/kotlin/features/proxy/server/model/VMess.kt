// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import utils.encodeUrlSafeBase64NoPadding
import utils.isEnabledFlag
import utils.proxyUrlHost
import utils.proxyUrlRemarks
import utils.setProxyUrlHost

internal val VmessUrlCiphers = listOf("auto", "aes-128-gcm", "chacha20-poly1305")

internal fun decodeLegacyVMess(payload: String): LegacyVMess {
    val json = ProxyServer.json
    val fields = json.parseToJsonElement(payload).jsonObject
    require(ProxyUrlInsecureKeys.none { fields[it]?.jsonPrimitive?.content?.isEnabledFlag() == true })
    return json.decodeFromJsonElement(buildJsonObject {
        fields.forEach { (key, value) ->
            when (key) {
                "v", "port", "aid" -> put(key, value.jsonPrimitive.content)
                "headers" -> if (value !is JsonNull) put(key, if (value is JsonPrimitive) value.content else value.toString())
                else -> put(key, value)
            }
        }
    })
}

@Serializable
data class LegacyVMess(
    @SerialName("ps") var remarks: String = "",
    @SerialName("add") var server: String = "",
    @SerialName("port") @Serializable(with = IntAsStringSerializer::class) var port: Int = 0,
    @SerialName("id") var id: String = "",
    @SerialName("aid") var alterId: String = "",
    @SerialName("scy") var encryption: String = "",
    @SerialName("net") var network: String = "",
    @SerialName("type") var type: String = "",
    @SerialName("host") var host: String = "",
    @SerialName("path") var path: String = "",
    @SerialName("tls") var security: String = "",
    @SerialName("sni") var sni: String = "",
    @SerialName("fp") var fingerprint: String = "",
    @SerialName("alpn") var alpn: String = "",
    var pcs: String? = null,
    var vcn: String? = null,
    var ech: String? = null,
    var headers: String? = null,
    var pbk: String? = null,
    var sid: String? = null,
    var pqv: String? = null,
    var spx: String? = null,
    @SerialName("v") @Serializable(with = IntAsStringSerializer::class) var version: Int = 2,
) : UrlProxyServer<LegacyVMess> {
    private class IntAsStringSerializer : KSerializer<Int> {
        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor("IntAsString", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: Int) {
            encoder.encodeString(value.toString())
        }

        override fun deserialize(decoder: Decoder): Int {
            return decoder.decodeString().toIntOrNull() ?: 0
        }
    }

    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "VMess")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return convertToAEAD().toXrayOutbound(tag)
    }

    override fun parse(url: Url): LegacyVMess {
        val originJson = url.host.decodeProxyUrlBase64()
        decodeLegacyVMess(originJson).let { this.update(it) }
        return this
    }

    override fun getUrl(): String {
        return "${ProxyServerConstants.PROTOCOL_VMESS}://${
            ProxyServer.json.encodeToString(this).encodeUrlSafeBase64NoPadding()
        }"
    }

    override fun update(other: ProxyServer<*>) {
        if (other !is LegacyVMess) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            server = other.server
            port = other.port
            id = other.id
            alterId = other.alterId
            encryption = other.encryption
            network = other.network
            type = other.type
            host = other.host
            path = other.path
            security = other.security
            sni = other.sni
            fingerprint = other.fingerprint
            alpn = other.alpn
            pcs = other.pcs
            vcn = other.vcn
            ech = other.ech
            headers = other.headers
            pbk = other.pbk
            sid = other.sid
            pqv = other.pqv
            spx = other.spx
            version = other.version
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> {
        return runCatching { convertToAEAD().validateBasic() }.getOrElse {
            listOf(proxyValidationIssue(ProxyServerValidationError.UnsupportedValue, "legacy VMess"))
        }
    }

    override fun validateFull(): List<ProxyServerValidationIssue> {
        return runCatching { convertToAEAD().validateFull() }.getOrElse {
            listOf(proxyValidationIssue(ProxyServerValidationError.UnsupportedValue, "legacy VMess"))
        }
    }

    fun convertToAEAD(): VMess {
        val alterId = this.alterId.trim().ifBlank { "0" }.toIntOrNull()
        if (alterId != 0) {
            throw IllegalArgumentException("VMess legacy alterId is not supported")
        }
        val transport = network.toCanonicalV2RayTransportType()
        val isKcp = transport == V2RayTransportMkcp
        val tls = security.lowercase().ifBlank { if (pbk.isNullOrBlank()) "none" else "reality" }
        require(tls in setOf("none", "tls", "reality"))
        require(tls == "reality" || listOf(pbk, sid, pqv, spx).all { it.isNullOrBlank() })
        require(tls == "tls" || listOf(pcs, vcn, ech).all { it.isNullOrBlank() })
        return VMess(
            remarks = this.remarks.ifBlank { "none" },
            id = this.id,
            server = this.server,
            port = this.port.toString(),
            encryption = this.encryption.ifBlank { "auto" },
            parms = V2RayParameters(
                type = transport,
                security = tls,
                pbk = pbk,
                sid = sid,
                pqv = pqv,
                spx = spx,
                path = this.path.takeUnless { isKcp },
                host = this.host,
                seed = this.path.takeIf { isKcp },
                serviceName = this.path,
                mode = when (transport) {
                    V2RayTransportGrpc -> this.type.takeUnless { it.isBlank() || it == "none" } ?: "gun"
                    V2RayTransportXhttp -> this.type.takeUnless { it.isBlank() || it == "none" } ?: "auto"
                    else -> null
                },
                authority = this.host,
                fp = this.fingerprint.ifBlank { if (tls == "reality") "chrome" else "" },
                sni = this.sni,
                alpn = this.alpn,
                pcs = pcs,
                vcn = vcn,
                ech = ech,
                headers = headers,
                headerType = this.type.ifBlank { "none" },
            )
        )
    }
}

@Serializable
data class VMess(
    var remarks: String = "",
    var id: String = "",
    var server: String = "",
    var port: String = "443",
    var encryption: String = "auto",
    var parms: V2RayParameters = V2RayParameters(),
) : UrlProxyServer<VMess> {
    override fun getInfo(): ProxyServerInfo {
        return ProxyServerInfo(this.remarks, "${this.server}:${this.port}", "VMess")
    }

    override fun toXrayOutbound(tag: String): OutboundObject {
        return OutboundObject(
            tag = tag,
            protocol = ProxyServerConstants.PROTOCOL_VMESS,
            settings = buildJsonObject {
                put("address", server)
                put("port", port.toXrayPort())
                put("id", id)
                put("security", encryption.ifBlank { "auto" })
            },
            streamSettings = parms.toXrayStreamSettings(),
        )
    }

    override fun parse(url: Url): VMess {
        this.remarks = url.proxyUrlRemarks()
        this.id = url.user ?: ""
        this.server = url.proxyUrlHost()
        this.port = url.port.toString()
        require(listOf("aid", "alterId", "alter-id").all { key ->
            url.parameters[key].isNullOrBlank() || url.parameters[key]?.toIntOrNull() == 0
        }) { "VMess legacy alterId is not supported" }
        this.encryption = url.parameters["encryption"] ?: url.parameters["scy"]
            ?: url.parameters["security"]?.lowercase()?.takeIf { it in VmessUrlCiphers } ?: "auto"
        this.parms = this.parms.parse(url, "raw", "none")
        return this
    }

    override fun getUrl(): String {
        return URLBuilder().apply {
            protocol = URLProtocol.createOrDefault(ProxyServerConstants.PROTOCOL_VMESS)
            setProxyUrlHost(this@VMess.server)
            this@VMess.port.toIntOrNull()?.let { port = it }
            user = this@VMess.id
            parameters.append("encryption", this@VMess.encryption.ifBlank { "auto" })
            appendProxyParameters(this@VMess.parms)
            fragment = this@VMess.remarks
        }.buildString()
    }

    override fun update(other: ProxyServer<*>) {
        if (other !is VMess) {
            proxyServerTypeMismatch()
        }
        this.apply {
            remarks = other.remarks
            id = other.id
            server = other.server
            port = other.port
            encryption = other.encryption
            parms = other.parms.copy()
        }
    }

    override fun validateBasic(): List<ProxyServerValidationIssue> = buildList {
        validateCommonServerFields(remarks, server, port)
        validateBasicV2RayParameters(parms)
        validateRequired(id, "user ID")
    }

    override fun validateFull(): List<ProxyServerValidationIssue> = buildList {
        addAll(validateBasic())
        validateOptionalXrayUserId(id)
        validateAllowed(
            encryption.ifBlank { "auto" },
            "encryption method",
            VmessUrlCiphers,
        )
        validateV2RayParameters(parms)
    }
}
