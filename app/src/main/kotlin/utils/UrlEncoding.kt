// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package utils

import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.decodeURLQueryComponent
import java.net.URI

internal fun String.decodeUrlComponentPreservingPlus(): String {
    return runCatching {
        decodeURLQueryComponent(plusIsSpace = false)
    }.getOrElse { this }
}

/** Split a legacy host:port or [IPv6]:port. The caller validates the port. */
internal fun parseHostPort(value: String): Pair<String, String>? {
    val endpoint = value.trimEnd('/')
    return if (endpoint.startsWith('[')) {
        val end = endpoint.indexOf("]:")
        if (end <= 0) return null
        endpoint.substring(1, end) to endpoint.substring(end + 2)
    } else {
        val separator = endpoint.lastIndexOf(':')
        if (separator <= 0 || separator == endpoint.lastIndex) return null
        endpoint.substring(0, separator) to endpoint.substring(separator + 1)
    }
}

internal fun Url.userInfoOrNull(): String? {
    val username = user ?: return null
    return if (password == null) username else "$username:${password.orEmpty()}"
}

internal fun String.toHostPortAddress(): String =
    if (':' in this && !startsWith('[')) "[$this]" else this

internal fun URLBuilder.setProxyUrlHost(value: String) {
    host = value.toProxyUrlHost().toHostPortAddress()
}

internal fun Url.proxyUrlHost(): String {
    return host.toProxyUrlHost()
}

internal fun String.toProxyUrlHost(): String {
    return trim().removeSurrounding("[", "]")
}

internal fun Url.proxyUrlRemarks(): String {
    return fragment.toProxyUrlRemarks()
}

internal fun String.toProxyUrlRemarks(): String {
    return decodeUrlComponentPreservingPlus().ifBlank { "none" }
}

internal fun String.toLogHost(): String {
    return runCatching { URI(this).host }
        .getOrNull()
        ?.takeIf(String::isNotBlank)
        ?: "<unknown>"
}
