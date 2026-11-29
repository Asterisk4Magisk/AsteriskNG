// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.Serializable

@Serializable
data class XrayObservatorySettings(
    val leastPingInterval: String = "3m",
    val leastLoadInterval: String = "5m",
    val leastLoadMethod: String = "HEAD",
    val leastLoadSampling: Int = 2,
    val leastLoadTimeout: String = "30s",
) {
    internal fun normalized(): XrayObservatorySettings {
        val defaults = XrayObservatorySettings()
        val sampling = leastLoadSampling.takeIf { it in ObservatorySamplingRange } ?: defaults.leastLoadSampling
        val interval = leastLoadInterval.trim()
        val intervalNanos = interval.toObservatoryDurationNanos()
        return copy(
            leastPingInterval = leastPingInterval.trim().takeIf(::isValidObservatoryDuration) ?: defaults.leastPingInterval,
            leastLoadInterval = when {
                intervalNanos == null -> defaults.leastLoadInterval
                intervalNanos < LeastLoadMinIntervalNanos -> "${LeastLoadMinIntervalSeconds}s"
                intervalNanos.isValidLeastLoadInterval(sampling) -> interval
                else -> defaults.leastLoadInterval
            },
            leastLoadMethod = leastLoadMethod.trim().uppercase().takeIf { it in ObservatoryHttpMethods }
                ?: defaults.leastLoadMethod,
            leastLoadSampling = sampling,
            leastLoadTimeout = leastLoadTimeout.trim().takeIf(::isValidObservatoryDuration) ?: defaults.leastLoadTimeout,
        )
    }
}

internal val ObservatoryHttpMethods = listOf("HEAD", "GET")
internal val ObservatorySamplingRange = 1..64
internal const val LeastLoadMinIntervalSeconds = 10

internal fun isValidObservatoryDuration(value: String): Boolean {
    return value.toObservatoryDurationNanos() != null
}

internal fun isValidLeastLoadInterval(value: String, sampling: Int): Boolean {
    return value.toObservatoryDurationNanos()?.isValidLeastLoadInterval(sampling) == true
}

private fun Long.isValidLeastLoadInterval(sampling: Int): Boolean {
    // Xray uses twice the sampling period to expire results.
    return sampling in ObservatorySamplingRange && this in LeastLoadMinIntervalNanos..(Long.MAX_VALUE / 2 / sampling)
}

private fun String.toObservatoryDurationNanos(): Long? {
    val match = ObservatoryDurationPattern.matchEntire(trim()) ?: return null
    val amount = match.groupValues[1].toLongOrNull() ?: return null
    val unit = ObservatoryDurationUnits.getValue(match.groupValues[2])
    return amount.takeIf { it <= Long.MAX_VALUE / unit }?.times(unit)
}

private const val LeastLoadMinIntervalNanos = LeastLoadMinIntervalSeconds * 1_000_000_000L
private val ObservatoryDurationPattern = Regex("([1-9][0-9]*)(ms|s|m|h)")
private val ObservatoryDurationUnits = mapOf(
    "ms" to 1_000_000L,
    "s" to 1_000_000_000L,
    "m" to 60_000_000_000L,
    "h" to 3_600_000_000_000L,
)
