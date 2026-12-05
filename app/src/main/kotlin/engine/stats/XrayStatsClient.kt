// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import com.xray.app.stats.command.QueryStatsRequest
import com.xray.app.stats.command.StatsServiceGrpc
import engine.xray.XrayStatsApiConfig
import engine.xray.XrayStatsApiListenAddress
import io.grpc.ManagedChannel
import io.grpc.okhttp.OkHttpChannelBuilder
import java.io.Closeable
import java.util.concurrent.TimeUnit

internal class XrayStatsClient(config: XrayStatsApiConfig) : Closeable {
    private val channel: ManagedChannel = buildChannel(config)
    private val stub = StatsServiceGrpc.newBlockingStub(channel)
    private val excludedInboundTags = xrayTrafficExcludedInboundTags(config.apiTag)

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

private fun buildChannel(config: XrayStatsApiConfig): ManagedChannel {
    val socketPath = config.socketPath
    val builder = if (socketPath != null) {
        // gRPC uses this address for the channel authority; the factory dials the Unix socket.
        OkHttpChannelBuilder
            .forAddress(XrayStatsApiListenAddress, 1)
            .socketFactory(LocalSocketFactory(socketPath))
    } else {
        OkHttpChannelBuilder.forAddress(XrayStatsApiListenAddress, checkNotNull(config.port))
    }
    return builder.proxyDetector { null }.usePlaintext().build()
}

private const val XrayInboundTrafficStatsPattern = "inbound>>>"
private const val QueryDeadlineSeconds = 2L
