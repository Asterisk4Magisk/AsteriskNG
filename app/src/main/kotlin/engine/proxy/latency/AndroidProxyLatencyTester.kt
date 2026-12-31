// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy.latency

import android.content.Context
import android.os.SystemClock
import app.AppState
import app.ProxyServerState
import engine.xray.CertificateEndpoint
import engine.xray.XrayConfigRequest
import engine.xray.XraySpeedTestConfigFactory
import engine.xray.initializeAndroidXrayCoreEnvironment
import features.resources.runtime.prepareXrayResourceFilePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import libv2ray.Libv2ray
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

internal class AndroidProxyLatencyTester(
    context: Context,
) {
    private val appContext = context.applicationContext

    suspend fun test(
        appState: AppState,
        server: ProxyServerState,
        mode: ProxyServerLatencyTestMode,
    ): ProxyServerLatencyTestResult = withContext(Dispatchers.IO) {
        when (mode) {
            ProxyServerLatencyTestMode.Handshake -> handshakeLatency(server)
            ProxyServerLatencyTestMode.RealConnection -> realConnectionLatency(appState, server).toLatencyTestResult()
        }
    }

    private suspend fun handshakeLatency(server: ProxyServerState): ProxyServerLatencyTestResult {
        return when (val target = server.server.handshakeLatencyTarget()) {
            is HandshakeLatencyTarget.TcpEndpoint -> tcpConnectLatency(target)
            is HandshakeLatencyTarget.QuicEndpoint -> quicHandshakeLatency(target)
            is HandshakeLatencyTarget.WireGuardEndpoint -> wireGuardHandshakeLatency(target)
            HandshakeLatencyTarget.UdpMasked,
            HandshakeLatencyTarget.Connectionless,
            HandshakeLatencyTarget.NoSingleEndpoint,
            -> ProxyServerLatencyTestResult.Unsupported
            HandshakeLatencyTarget.InvalidEndpoint -> ProxyServerLatencyTestResult.Failed
        }
    }

    private suspend fun tcpConnectLatency(
        endpoint: HandshakeLatencyTarget.TcpEndpoint,
    ): ProxyServerLatencyTestResult {
        var bestMillis = FailedDelayMillis
        repeat(TcpConnectAttempts) {
            currentCoroutineContext().ensureActive()
            val millis = socketConnectTime(endpoint.host, endpoint.port)
            if (millis >= 0 && (bestMillis !in 0..millis)) {
                bestMillis = millis
            }
        }
        return bestMillis.toLatencyTestResult()
    }

    // Resolves first so that, like the TCP connect, DNS lookup is not part of the measurement.
    private suspend fun quicHandshakeLatency(
        target: HandshakeLatencyTarget.QuicEndpoint,
    ): ProxyServerLatencyTestResult {
        val address = runCatching { InetAddress.getByName(target.host).hostAddress }.getOrNull()
            ?: return ProxyServerLatencyTestResult.Failed
        val endpoint = CertificateEndpoint(address, target.port, target.serverName, quic = true)
        var bestMillis = FailedDelayMillis
        repeat(HandshakeAttempts) {
            currentCoroutineContext().ensureActive()
            val startedAt = System.nanoTime()
            val succeeded = runCatching { endpoint.probe(HandshakeTimeoutMillis).error.isBlank() }
                .getOrDefault(false)
            val millis = (System.nanoTime() - startedAt) / NanosPerMilli
            if (succeeded && bestMillis !in 0..millis) {
                bestMillis = millis
            }
        }
        return bestMillis.toLatencyTestResult()
    }

    private fun wireGuardHandshakeLatency(
        target: HandshakeLatencyTarget.WireGuardEndpoint,
    ): ProxyServerLatencyTestResult {
        val request = wireGuardHandshakeRequestJson(target.host, target.port, target.keys, HandshakeTimeoutMillis)
        return runCatching { wireGuardHandshakeResult(Libv2ray.measureWireGuardHandshake(request)).first }
            .getOrDefault(FailedDelayMillis)
            .toLatencyTestResult()
    }

    private fun realConnectionLatency(appState: AppState, server: ProxyServerState): Long {
        return runCatching {
            val resourceFilePaths = appContext.prepareXrayResourceFilePaths()
            appContext.initializeAndroidXrayCoreEnvironment(resourceFilePaths.dataDir)
            val configJson = XraySpeedTestConfigFactory.buildXraySpeedTestConfig(
                XrayConfigRequest(
                    appState = appState,
                    selectedServer = server,
                    inbounds = emptyList(),
                ),
            )
            Libv2ray.measureOutboundDelay(configJson, appState.connectionTestUrl, appState.connectionTestTimeoutSeconds.toLong())
        }.getOrDefault(FailedDelayMillis)
    }

    private fun socketConnectTime(host: String, port: Int): Long {
        return runCatching {
            Socket().use { socket ->
                val startedAt = SystemClock.elapsedRealtime()
                socket.connect(InetSocketAddress(host, port), TcpConnectTimeoutMillis)
                SystemClock.elapsedRealtime() - startedAt
            }
        }.getOrDefault(FailedDelayMillis)
    }
}

enum class ProxyServerLatencyTestMode {
    /** Times the transport handshake with the server: TCP connect, QUIC or WireGuard handshake. */
    Handshake,

    /** Times an HTTP request relayed through the proxy. */
    RealConnection,
}

sealed interface ProxyServerLatencyTestResult {
    data class Success(val elapsedMillis: Long) : ProxyServerLatencyTestResult

    data object Failed : ProxyServerLatencyTestResult

    /** The selected test mode cannot measure this server, e.g. a handshake test on mKCP. */
    data object Unsupported : ProxyServerLatencyTestResult
}

private fun Long.toLatencyTestResult(): ProxyServerLatencyTestResult {
    return if (this >= 0) ProxyServerLatencyTestResult.Success(this) else ProxyServerLatencyTestResult.Failed
}

private const val FailedDelayMillis = -1L
private const val TcpConnectAttempts = 2
private const val TcpConnectTimeoutMillis = 3_000
private const val HandshakeAttempts = 2
private const val HandshakeTimeoutMillis = 3_000L
private const val NanosPerMilli = 1_000_000L
