// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import androidx.core.content.edit
import engine.proxy.ProxyErrorBus
import engine.proxy.ProxyErrorExplanation
import features.logs.AndroidAppLogger
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists the last error a launcher-widget toggle produced.
 *
 * [ProxyErrorBus] is an in-memory slot and is empty after the app process is
 * reclaimed, but the widget must keep showing the failed state and the badge must still open the
 * technical details afterwards. The explanation is therefore stored in preferences and reused by
 * the existing [features.proxy.ProxyErrorDialog].
 */
internal object ProxyWidgetErrorStore {
    private const val LogTag = "ProxyWidgetErrorStore"
    private const val PreferencesName = "proxy_widget_state"
    private const val KeyExplanation = "last_error"

    private val json = Json { ignoreUnknownKeys = true }

    fun save(context: Context, explanation: ProxyErrorExplanation) {
        runCatching {
            val record = ErrorRecord(
                mode = explanation.mode,
                occurredAtEpochMillis = explanation.occurredAtEpochMillis,
                rawMessage = explanation.rawMessage,
                deviceInfo = explanation.deviceInfo,
                serviceLog = explanation.serviceLog,
            )
            preferences(context).edit {
                putString(KeyExplanation, json.encodeToString(record))
            }
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to persist the widget error", error)
        }
    }

    fun load(context: Context): ProxyErrorExplanation? {
        val raw = preferences(context).getString(KeyExplanation, null) ?: return null
        return runCatching {
            val record = json.decodeFromString<ErrorRecord>(raw)
            ProxyErrorExplanation(
                mode = record.mode,
                occurredAtEpochMillis = record.occurredAtEpochMillis,
                rawMessage = record.rawMessage,
                diagnostics = emptyList(),
                deviceInfo = record.deviceInfo,
                serviceLog = record.serviceLog,
            )
        }
            .onFailure { error ->
                AndroidAppLogger.warn(LogTag, "Failed to read the widget error", error)
            }
            .getOrNull()
    }

    fun clear(context: Context) {
        preferences(context).edit { remove(KeyExplanation) }
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    // Resource IDs belong to one APK. Persist only the diagnostic text from the failed operation.
    @Serializable
    private data class ErrorRecord(
        val mode: String,
        val occurredAtEpochMillis: Long,
        val rawMessage: String,
        val deviceInfo: String = "",
        val serviceLog: String = "",
    )
}
