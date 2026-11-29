// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.routing.model

import kotlinx.serialization.Serializable

@Serializable
data class RouteRule(
    val id: Int = 0,
    val remarks: String = "",
    val outboundTag: String = "proxy",
    val domain: List<String> = emptyList(),
    val ip: List<String> = emptyList(),
    val process: List<String> = emptyList(),
    val port: String = "",
    val protocol: String = "",
    val network: String = "",
    val enabled: Boolean = true,
)

internal enum class RouteRuleNetwork(val value: String) {
    Unrestricted(""),
    Tcp("tcp"),
    Udp("udp"),
    TcpAndUdp("tcp,udp"),
    ;

    companion object {
        fun fromValue(value: String): RouteRuleNetwork? {
            if (value.isBlank()) return Unrestricted
            val normalized = value.split(',')
                .map { it.trim().lowercase() }
                .distinct()
                .sorted()
                .joinToString(",")
            return entries.firstOrNull { it != Unrestricted && it.value == normalized }
        }
    }
}
