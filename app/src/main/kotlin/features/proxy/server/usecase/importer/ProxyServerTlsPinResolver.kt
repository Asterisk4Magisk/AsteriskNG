// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import engine.proxy.latency.HandshakeLatencyTarget
import engine.proxy.latency.handshakeLatencyTarget
import engine.xray.CertificateEndpoint
import features.logs.AndroidAppLogger
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.normalizedSha256PinOrNull
import features.proxy.server.model.tlsParameters
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.TlsCertificatePinResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// One batch per top-level import, shared by every nested provider. Only the parser
// updates the cache and counters. Workers return pins without mutating candidates.
internal class TlsPinBatch(private val resolver: TlsCertificatePinResolver) {
    private val probes = mutableMapOf<CertificateEndpoint, Deferred<String?>>()
    private val slots = Semaphore(4)
    private var invalid = 0
    private var unsupported = 0
    private var overLimit = 0
    private var failed = 0

    fun skipInvalid() {
        invalid++
    }

    fun request(scope: CoroutineScope, server: ProxyServer<*>): Deferred<String?>? {
        val endpoint = when (val target = server.handshakeLatencyTarget()) {
            is HandshakeLatencyTarget.TcpEndpoint -> CertificateEndpoint(
                target.host, target.port, server.tlsParameters?.sni.orEmpty().ifBlank { target.host }, quic = false,
            )
            is HandshakeLatencyTarget.QuicEndpoint ->
                CertificateEndpoint(target.host, target.port, target.serverName, quic = true)
            else -> {
                unsupported++
                return null
            }
        }
        probes[endpoint]?.let { return it }
        if (probes.size >= MaxProbes) {
            overLimit++
            return null
        }
        val probe = scope.async(Dispatchers.IO) {
            slots.withPermit {
                currentCoroutineContext().ensureActive()
                try {
                    resolver.resolve(endpoint, ProbeTimeoutMillis)?.normalizedSha256PinOrNull()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            }
        }
        probes[endpoint] = probe
        return probe
    }

    suspend fun awaitPin(probe: Deferred<String?>): String? {
        val pin = probe.await()
        if (pin == null) failed++
        return pin
    }

    fun skippedCount(source: ProxyServerImportSource): Int {
        val count = invalid + unsupported + overLimit + failed
        if (count > 0) {
            AndroidAppLogger.warn(
                "ProxyServerImport",
                "Skipped TLS links | source=${source.logName} invalid=$invalid unsupported=$unsupported " +
                    "overLimit=$overLimit failed=$failed probes=${probes.size}",
            )
        }
        return count
    }
}

private const val MaxProbes = 32
private const val ProbeTimeoutMillis = 4_000L
