// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.model.HTTP
import features.proxy.server.model.Hysteria2
import features.proxy.server.model.Masque
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyUrlInsecureKeys
import features.proxy.server.model.Shadowsocks
import features.proxy.server.model.Socks
import features.proxy.server.model.Trojan
import features.proxy.server.model.V2RayParameters
import features.proxy.server.model.VLESS
import features.proxy.server.model.VMess
import features.proxy.server.model.Wireguard
import utils.decodeUrlComponentPreservingPlus
import utils.isHttpHeaderName
import utils.isHttpHeaderValue

private val MihomoNodeOverrideKeys = setOf("skip-cert-verify", "name-cert-verify", "up", "down", "udp-over-tcp")

/** The subset of provider overrides represented by NG's structured Xray nodes. */
internal class MihomoProviderOptions private constructor(
    private val filters: List<Regex>,
    private val excludedNames: List<Regex>,
    private val excludedTypes: Set<String>,
    private val overrides: MihomoYamlMap,
    private val replacements: List<Pair<Regex, String>>,
) {
    private val fieldOverrides = overrides.filterKeys { it in MihomoNodeOverrideKeys }

    val enforcesCertificateVerification: Boolean
        get() = overrides.boolean("skip-cert-verify") == false

    fun apply(nodes: List<MihomoYamlMap>): List<MihomoYamlMap> = select(
        nodes,
        name = { it.string("name").orEmpty() },
        type = { it.string("type").orEmpty() },
    ).map { node ->
        node.toMutableMap().apply {
            this["name"] = renamed(node.string("name").orEmpty())
            putAll(fieldOverrides)
        }
    }

    fun applyServers(servers: List<ProxyServer<*>>): List<ProxyServer<*>> = select(
        servers,
        name = { it.getInfo().remarks },
        type = { it.getInfo().protocol },
    ).mapNotNull { server ->
        val info = server.getInfo()
        val name = renamed(info.remarks)
        val certName = overrides.string("name-cert-verify")
        if (overrides.boolean("udp-over-tcp") == true && (server is Socks || server is Shadowsocks)) {
            return@mapNotNull null
        }
        fun V2RayParameters.withCertificateName() =
            if (security == "tls" && certName != null) copy(vcn = certName) else this

        when (server) {
            is HTTP -> server.copy(remarks = name, parms = server.parms.withCertificateName())
            is Socks -> server.copy(remarks = name, parms = server.parms.withCertificateName())
            is Shadowsocks -> server.copy(remarks = name)
            is VMess -> server.copy(remarks = name, parms = server.parms.withCertificateName())
            is VLESS -> server.copy(remarks = name, parms = server.parms.withCertificateName())
            is Trojan -> server.copy(remarks = name, parms = server.parms.withCertificateName())
            is Hysteria2 -> server.copy(
                remarks = name,
                vcn = certName ?: server.vcn,
                up = overrides.string("up") ?: server.up,
                down = overrides.string("down") ?: server.down,
            )
            is Masque -> server.copy(remarks = name)
            is Wireguard -> server.copy(remarks = name)
            else -> null
        }
    }

    private fun <T> select(nodes: List<T>, name: (T) -> String, type: (T) -> String): List<T> {
        val seen = mutableSetOf<String>()
        // Mihomo's backtick-separated include filters also determine output order.
        return filters.flatMap { filter ->
            nodes.filter { node ->
                val originalName = name(node)
                canonicalType(type(node)) !in excludedTypes &&
                    excludedNames.none { it.containsMatchIn(originalName) } &&
                    filter.containsMatchIn(originalName) && seen.add(originalName)
            }
        }
    }

    private fun renamed(original: String): String {
        val replaced = replacements.fold(original) { value, [pattern, target] ->
            pattern.replace(value) { match -> expandMihomoReplacement(target, value, match) }
        }
        return overrides["additional-prefix"].rawScalarString().orEmpty() + replaced +
            overrides["additional-suffix"].rawScalarString().orEmpty()
    }

    companion object {
        fun from(provider: MihomoYamlMap): MihomoProviderOptions {
            val overrides = provider.map("override") ?: if (provider["override"] == null) emptyMap() else {
                providerUnsupported("provider override must be an object")
            }
            val supported = MihomoNodeOverrideKeys + setOf("additional-prefix", "additional-suffix", "proxy-name")
            if (overrides.keys.any { it !in supported && !overrides.canIgnoreProviderOverride(it) }) {
                providerUnsupported("unsupported Xray provider override")
            }
            if ("udp-over-tcp" in overrides && overrides.boolean("udp-over-tcp") == null) {
                providerUnsupported("invalid udp-over-tcp override")
            }
            if (overrides.containsKey("skip-cert-verify") && overrides.boolean("skip-cert-verify") != false) {
                providerUnsupported("skip-cert-verify override must be false for Xray")
            }
            listOf("additional-prefix", "additional-suffix", "name-cert-verify", "up", "down").forEach { key ->
                if (overrides.containsKey(key) && overrides[key].rawScalarString() == null) {
                    providerUnsupported("provider override $key must be a scalar")
                }
            }
            val replacements = overrides.list("proxy-name")?.map { raw ->
                val item = raw.asStringMap() ?: providerUnsupported("proxy-name entry must be an object")
                val pattern = item["pattern"].rawScalarString() ?: providerUnsupported("proxy-name pattern is required")
                val target = item["target"].rawScalarString() ?: providerUnsupported("proxy-name target is required")
                providerRegex(pattern, "proxy-name") to target
            } ?: if (overrides["proxy-name"] == null) emptyList() else {
                providerUnsupported("proxy-name must be a list")
            }
            return MihomoProviderOptions(
                filters = provider.string("filter").orEmpty().split('`').map { providerRegex(it, "filter") },
                excludedNames = provider.string("exclude-filter")?.split('`')
                    ?.map { providerRegex(it, "exclude-filter") }.orEmpty(),
                excludedTypes = provider.string("exclude-type")?.split('|')
                    ?.map(::canonicalType)?.toSet().orEmpty(),
                overrides = overrides,
                replacements = replacements,
            )
        }
    }
}

/** Expand regexp2 replacement tokens without applying JVM replacement escaping. */
private fun expandMihomoReplacement(template: String, input: String, match: MatchResult): String = buildString {
    fun groupValue(reference: String): String? {
        val number = reference.toIntOrNull()
        if (number != null) {
            return if (number in match.groups.indices) match.groups[number]?.value.orEmpty() else null
        }
        return runCatching { match.groups[reference]?.value.orEmpty() }.getOrNull()
    }

    var index = 0
    while (index < template.length) {
        if (template[index] != '$' || index + 1 == template.length) {
            append(template[index++])
            continue
        }
        val next = template[index + 1]
        val special = when (next) {
            '$' -> "$"
            '&' -> match.value
            '`' -> input.substring(0, match.range.first)
            '\'' -> input.substring(match.range.last + 1)
            '+' -> match.groups[match.groups.size - 1]?.value.orEmpty()
            '_' -> input
            else -> null
        }
        if (special != null) {
            append(special)
            index += 2
            continue
        }
        val end = when (next) {
            '{' -> template.indexOf('}', index + 2).takeIf { it >= 0 }?.plus(1)
            in '0'..'9' -> {
                var cursor = index + 2
                while (cursor < template.length && template[cursor] in '0'..'9') cursor++
                cursor
            }
            else -> null
        }
        if (end != null) {
            val reference = if (next == '{') template.substring(index + 2, end - 1) else template.substring(index + 1, end)
            // Unknown groups remain literal in regexp2 instead of aborting the provider.
            append(groupValue(reference) ?: template.substring(index, end))
            index = end
        } else {
            append(template[index++])
        }
    }
}

/** Structured nodes can omit dial preferences and explicit defaults. */
private fun MihomoYamlMap.canIgnoreProviderOverride(name: String): Boolean = when (name) {
    "tfo", "mptcp" -> boolean(name) != null
    "udp" -> boolean(name) == true
    "ip-version" -> string(name)?.lowercase() in setOf("dual", "ipv4-prefer", "ipv6-prefer")
    "interface-name" -> this[name].rawScalarString()?.isBlank() == true
    "routing-mark" -> string(name)?.toIntOrNull() == 0
    else -> false
}

internal fun List<ProxyServer<*>>.applyMihomoProviderServerOptions(options: List<MihomoProviderOptions>): List<ProxyServer<*>> =
    options.fold(this) { nodes, option -> option.applyServers(nodes) }

internal fun String.withMihomoProviderUrlOverrides(options: List<MihomoProviderOptions>): String {
    if (options.none { it.enforcesCertificateVerification }) return this
    val scheme = substringBefore("://").lowercase()
    if (scheme != "hysteria2" && scheme != "hy2") return this
    // Keep HY2's authority intact: its standard URI can contain a port list/range,
    // which a generic URL parser rejects before the HY2 parser can normalize it.
    val fragmentIndex = indexOf('#').let { if (it < 0) length else it }
    val queryIndex = indexOf('?').takeIf { it in 0 until fragmentIndex } ?: return this
    val query = substring(queryIndex + 1, fragmentIndex).split('&').filterNot { entry ->
        val key = entry.substringBefore('=')
        val decoded = key.decodeUrlComponentPreservingPlus()
        ProxyUrlInsecureKeys.any { it.equals(decoded, ignoreCase = true) }
    }.joinToString("&")
    return substring(0, queryIndex) + (if (query.isEmpty()) "" else "?$query") + substring(fragmentIndex)
}

internal fun MihomoYamlMap.mihomoProviderHeaders(): Map<String, List<String>> {
    val header = map("header") ?: if (this["header"] == null) return emptyMap() else {
        providerUnsupported("provider header must be an object")
    }
    return header.mapValues { [name, value] ->
        if (!name.isHttpHeaderName()) providerUnsupported("invalid provider header name")
        val values = if (value is Iterable<*>) value.toList() else listOf(value)
        values.map { item ->
            val text = item.rawScalarString() ?: providerUnsupported("provider header values must be strings")
            if (!text.isHttpHeaderValue()) providerUnsupported("invalid provider header value")
            text
        }
    }
}

private fun canonicalType(value: String): String = when (val type = value.trim().lowercase()) {
    "shadowsocks" -> "ss"
    "socks", "socks4" -> "socks5"
    "hy2" -> "hysteria2"
    "wg" -> "wireguard"
    else -> type
}

private fun providerRegex(value: String, field: String): Regex = try {
    Regex(value)
} catch (_: IllegalArgumentException) {
    providerUnsupported("invalid provider $field regex")
}

internal class UnsupportedMihomoProviderException(message: String) : IllegalArgumentException(message)

private fun providerUnsupported(message: String): Nothing = throw UnsupportedMihomoProviderException(message)
