// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.isValidTlsFingerprint
import utils.toBooleanFlagOrNull
import utils.toCsvValues

internal typealias MihomoYamlMap = Map<String, Any?>

internal fun MihomoYamlMap.requiredString(vararg names: String): String {
    return string(*names) ?: unsupported("${names.first()} is required")
}

internal fun MihomoYamlMap.string(vararg names: String): String? {
    return names.firstNotNullOfOrNull { name -> this[name].scalarString() }
}

internal fun MihomoYamlMap.boolean(name: String): Boolean? = this[name].scalarBoolean()

internal fun Any?.scalarBoolean(): Boolean? = when (this) {
    is Boolean -> this
    is Number -> toInt() != 0
    is String -> toBooleanFlagOrNull()
    else -> null
}

internal fun MihomoYamlMap.map(name: String): MihomoYamlMap? {
    return this[name].asStringMap()
}

internal fun MihomoYamlMap.list(name: String): List<Any?>? {
    return this[name].asList()
}

internal fun MihomoYamlMap.csvString(name: String): String? = this[name].scalarCsv()

internal fun MihomoYamlMap.headerString(name: String): String? =
    entries.firstOrNull { [key, _] -> key.equals(name, ignoreCase = true) }?.value.scalarCsv()

private fun Any?.scalarCsv(): String? = scalarStringList().takeIf { it.isNotEmpty() }?.joinToString(",")

internal fun Any?.headerValueString(fieldName: String): String? {
    return when (this) {
        is Iterable<*> -> joinToString(",") { item ->
            item.rawScalarString() ?: unsupported("$fieldName must be scalar")
        }

        null -> null
        else -> rawScalarString() ?: unsupported("$fieldName must be scalar")
    }
}

internal fun MihomoYamlMap.localCidrAddresses(): String {
    val addresses = listOfNotNull(
        string("ip")?.toCidrAddress(ipv6 = false),
        string("ipv6")?.toCidrAddress(ipv6 = true),
    )
    if (addresses.isEmpty()) {
        unsupported("ip or ipv6 is required")
    }
    return addresses.joinToString(",")
}

private fun String.toCidrAddress(ipv6: Boolean): String {
    val value = trim()
    if ('/' in value) return value
    return if (ipv6) "$value/128" else "$value/32"
}

private fun MihomoYamlMap.hasTlsFields(): Boolean {
    return listOf(
        "sni",
        "servername",
        "fingerprint",
        "client-fingerprint",
        "certificate",
        "private-key",
    ).any { key -> !string(key).isNullOrBlank() } ||
        list("alpn").orEmpty().isNotEmpty()
}

// Xray defaults an empty fingerprint to Chrome. "unsafe" selects standard TLS without uTLS.
internal fun MihomoYamlMap.xrayFingerprint(
    fallback: MihomoYamlMap = emptyMap(),
    reality: Boolean = false,
): String? {
    val value = (string("client-fingerprint") ?: fallback.string("client-fingerprint"))?.lowercase()
    if (reality && value == null) return "chrome"
    if (reality && value == "none") unsupported("REALITY requires a client-fingerprint")
    val fingerprint = if (value == "none") "unsafe" else value
    if (!fingerprint.isValidTlsFingerprint()) unsupported("Unsupported client-fingerprint")
    return fingerprint
}

internal fun MihomoYamlMap.ensureNoUnsupportedSecurityLayers() {
    // Mihomo treats these option blocks as inactive when their activation fields are empty.
    fun MihomoYamlMap.hasValue(vararg keys: String) = keys.any { this[it] != null && this[it] != "" }
    val shadow = map("shadow-tls-opts").orEmpty()
    val layer = when {
        shadow.hasValue("password") || (shadow["version"] ?: 0).toString().toIntOrNull() != 0 -> "shadow-tls-opts"
        map("restls-opts")?.hasValue("password", "version-hint", "restls-script") == true -> "restls-opts"
        map("jls-opts")?.hasValue("username", "password") == true -> "jls-opts"
        map("tlsmirror-opts")?.hasValue("primary-key") == true -> "tlsmirror-opts"
        else -> return
    }
    unsupported("$layer is not supported")
}

internal fun MihomoYamlMap.v2raySecurity(defaultSecurity: String): String {
    val tls = boolean("tls")
    val reality = !map("reality-opts").isNullOrEmpty()
    val ech = map("ech-opts")?.takeIf { it.boolean("enable") == true }
    if (defaultSecurity == "none" && tls == false) {
        if (reality || ech != null) unsupported("REALITY and ECH require TLS")
        return "none"
    }
    if (string("certificate", "private-key") != null) {
        unsupported("TLS certificate/private-key options are not supported")
    }
    // REALITY authenticates the peer with its public key, independently of TLS certificate verification.
    if (reality) return "reality"
    if (defaultSecurity == "none" && tls != true && ech == null && !hasTlsFields()) return "none"
    if (boolean("skip-cert-verify") == true) unsupported("skip-cert-verify is not supported")
    if (ech != null && ech.string("config") == null) {
        unsupported("ECH without explicit config is not supported")
    }
    return "tls"
}

internal fun Any?.rawScalarString(): String? = when (this) {
    is String, is Number, is Boolean -> toString()
    else -> null
}

internal fun Any?.scalarString(): String? = rawScalarString()?.trim()?.takeIf(String::isNotBlank)

internal fun Any?.scalarStringList(): List<String> {
    return when (this) {
        is Iterable<*> -> mapNotNull { item -> item.scalarString() }
        else -> scalarString().toCsvValues()
    }
}

internal fun Any?.asStringMap(): MihomoYamlMap? {
    val map = this as? Map<*, *> ?: return null
    return map.entries.associate { [key, value] -> key.toString() to value }
}

internal fun Any?.asList(): List<Any?>? {
    return (this as? Iterable<*>)?.toList()
}

internal fun unsupported(message: String): Nothing {
    throw UnsupportedMihomoProxyException(message)
}

internal class UnsupportedMihomoProxyException(message: String) : IllegalArgumentException(message)
