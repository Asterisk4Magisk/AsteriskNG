// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import engine.root.runtime.ProxyErrorExplanation
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Serializes the last widget failure for [ProxyWidgetErrorStore].
 *
 * Kept separate from the preferences wrapper so the payload stays a plain, testable value
 * contract: forward-compatible reads ignore unknown keys, missing optional values fall back to
 * empty, and the service log is capped before it reaches preferences.
 */
internal object ProxyWidgetErrorCodec {
    const val MaxServiceLogLength = 32_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(explanation: ProxyErrorExplanation): String {
        return json.encodeToString(
            Payload(
                mode = explanation.mode,
                occurredAtEpochMillis = explanation.occurredAtEpochMillis,
                rawMessage = explanation.rawMessage,
                diagnostics = explanation.diagnostics,
                deviceInfo = explanation.deviceInfo,
                serviceLog = explanation.serviceLog.takeLast(MaxServiceLogLength),
            ),
        )
    }

    fun decode(raw: String): ProxyErrorExplanation? {
        return runCatching {
            val payload = json.decodeFromString<Payload>(raw)
            ProxyErrorExplanation(
                mode = payload.mode,
                occurredAtEpochMillis = payload.occurredAtEpochMillis,
                rawMessage = payload.rawMessage,
                diagnostics = payload.diagnostics,
                deviceInfo = payload.deviceInfo,
                serviceLog = payload.serviceLog,
            )
        }.getOrNull()
    }

    @Serializable
    private data class Payload(
        val mode: String,
        val occurredAtEpochMillis: Long,
        val rawMessage: String,
        val diagnostics: List<Int> = emptyList(),
        val deviceInfo: String = "",
        val serviceLog: String = "",
    )
}
