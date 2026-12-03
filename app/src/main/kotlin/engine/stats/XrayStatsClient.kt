// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import com.xray.app.stats.command.QueryStatsRequest
import com.xray.app.stats.command.StatsServiceGrpc
import io.grpc.ManagedChannel
import io.grpc.okhttp.OkHttpChannelBuilder
import java.io.Closeable
import java.util.concurrent.TimeUnit

internal class XrayStatsClient(
    socketPath: String? = null,
    port: Int? = null,
    apiTag: String,
) : Closeable {
    private val channel: ManagedChannel = buildChannel(socketPath, port)
    private val stub = StatsServiceGrpc.newBlockingStub(channel)
    private val excludedInboundTags = xrayTrafficExcludedInboundTags(apiTag)

    fun queryInboundTraffic(reset: Boolean = true): XrayTrafficBytes {
        val response = stub
            .withDeadlineAfter(QueryDeadlineSeconds, TimeUnit.SECONDS)
            .queryStats(
                buildXrayInboundTrafficStatsRequest(reset),
            )
        val stats = response.statList.mapNotNull { stat ->
            parseXrayInboundTrafficStat(
                name = stat.name,
                bytes = stat.value,
            )
        }
        return aggregateInboundTraffic(
            stats = stats,
            excludedInboundTags = excludedInboundTags,
        )
    }

    override fun close() {
        channel.shutdownNow()
    }
}

internal fun buildXrayInboundTrafficStatsRequest(reset: Boolean): QueryStatsRequest {
    return QueryStatsRequest.newBuilder()
        .setPattern(XrayInboundTrafficStatsPattern)
        .setReset(reset)
        .build()
}

private fun buildChannel(socketPath: String?, port: Int?): ManagedChannel {
    require((socketPath == null) != (port == null))
    val builder = if (socketPath != null) {
        // The channel only builds an authority and a route; the socket factory replaces the
        // transport with the Unix domain socket, so this port is never connected to.
        OkHttpChannelBuilder
            .forTarget(LoopbackTarget)
            .socketFactory(UnixDomainSocketFactory(socketPath))
    } else {
        OkHttpChannelBuilder.forAddress(XrayStatsApiListenAddress, checkNotNull(port))
    }
    return builder.usePlaintext().build()
}

// gRPC only needs a valid authority here; the numeric form avoids a resolver round-trip.
private const val LoopbackTarget = "127.0.0.1:1"
private const val XrayInboundTrafficStatsPattern = "inbound>>>"
private const val QueryDeadlineSeconds = 2L
