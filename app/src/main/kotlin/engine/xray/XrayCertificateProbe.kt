// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import libv2ray.Libv2ray

internal data class CertificateEndpoint(
    val address: String,
    val port: Int,
    val serverName: String,
    val quic: Boolean,
) {
    // The native deadline covers DNS, dialing and the handshake. Latency tests pass
    // a pre-resolved address to exclude DNS from their measurement.
    fun probe(timeoutMs: Long): CertificateProbeResult {
        val request = ProbeJson.encodeToString(CertificateProbeRequest(address, port, serverName, timeoutMs))
        val response = if (quic) Libv2ray.fetchQuicCertSha256(request) else Libv2ray.fetchTlsCertSha256(request)
        return ProbeJson.decodeFromString(response)
    }
}

@Serializable
private data class CertificateProbeRequest(
    val address: String,
    val port: Int,
    val serverName: String,
    val timeoutMs: Long,
)

@Serializable
internal data class CertificateProbeResult(
    val sha256: String = "",
    val error: String = "",
)

private val ProbeJson = Json { ignoreUnknownKeys = true }
