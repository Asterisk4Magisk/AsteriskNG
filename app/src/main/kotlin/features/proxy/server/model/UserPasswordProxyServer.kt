// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import utils.decodeFlexibleBase64ToStringOrRaw
import utils.encodeUrlSafeBase64NoPadding
import utils.putIfNotBlank
import utils.setProxyUrlHost

// Shared by the HTTP and SOCKS servers, which carry the same address and optional credentials.

/** Xray `settings` of a server with an optional user; the password is sent only with a user. */
internal fun userPasswordOutboundSettings(
    server: String,
    port: String,
    user: String?,
    password: String?,
    headers: JsonObject? = null,
): JsonObject = buildJsonObject {
    put("address", server)
    put("port", port.toXrayPort())
    headers?.let { put("headers", it) }
    putIfNotBlank("user", user)
    if (!user.isNullOrBlank()) {
        put("pass", password.orEmpty())
    }
}

/** Split before percent decoding so encoded colons in the username remain data. */
internal fun Url.userPasswordOrNull(): Pair<String, String>? {
    val username = user ?: return null
    require(username.isNotBlank()) { "Proxy username is required" }
    password?.let { return username to it }
    val decoded = username.decodeFlexibleBase64ToStringOrRaw()
    if (decoded == username || ':' !in decoded) return username to ""
    return decoded.substringBefore(':').also { require(it.isNotBlank()) } to decoded.substringAfter(':')
}

/** Base64 cannot distinguish a colon in the username from the credential separator. */
internal fun userPasswordProxyUrl(
    protocol: URLProtocol,
    server: String,
    port: String,
    user: String?,
    password: String?,
    remarks: String,
    tls: V2RayParameters? = null,
): String = URLBuilder().apply {
    this.protocol = protocol
    setProxyUrlHost(server)
    port.toIntOrNull()?.let { this.port = it }
    if (!user.isNullOrBlank()) {
        if (':' in user) {
            encodedUser = user.encodeURLParameter()
            encodedPassword = password.orEmpty().encodeURLParameter()
        } else {
            this.user = "$user:${password.orEmpty()}".encodeUrlSafeBase64NoPadding()
        }
    }
    tls?.let { appendProxyParameters(it) }
    fragment = remarks
}.buildString()
