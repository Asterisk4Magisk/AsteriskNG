// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import androidx.core.content.edit
import engine.root.runtime.ProxyErrorExplanation
import features.logs.AndroidAppLogger
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists the last error a launcher-widget toggle produced.
 *
 * [engine.root.runtime.ProxyErrorBus] is an in-memory slot and is empty after the app process is
 * reclaimed, but the widget must keep showing the failed state and the badge must still open the
 * technical details afterwards. The explanation is therefore stored in preferences and reused by
 * the existing [features.proxy.ProxyErrorDialog].
 */
internal object ProxyWidgetErrorStore {
    private const val LogTag = "ProxyWidgetErrorStore"
    private const val PreferencesName = "proxy_widget_state"
    private const val KeyExplanation = "last_error"
    private const val MaxServiceLogLength = 32_000

    fun save(context: Context, explanation: ProxyErrorExplanation) {
        runCatching {
            val payload = JSONObject()
                .put("mode", explanation.mode)
                .put("occurredAtEpochMillis", explanation.occurredAtEpochMillis)
                .put("rawMessage", explanation.rawMessage)
                .put("diagnostics", JSONArray(explanation.diagnostics))
                .put("deviceInfo", explanation.deviceInfo)
                .put("serviceLog", explanation.serviceLog.takeLast(MaxServiceLogLength))
            preferences(context).edit { putString(KeyExplanation, payload.toString()) }
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to persist the widget error", error)
        }
    }

    fun load(context: Context): ProxyErrorExplanation? {
        val raw = preferences(context).getString(KeyExplanation, null) ?: return null
        return runCatching { parse(raw) }
            .onFailure { error ->
                AndroidAppLogger.warn(LogTag, "Failed to read the widget error", error)
            }
            .getOrNull()
    }

    fun clear(context: Context) {
        preferences(context).edit { remove(KeyExplanation) }
    }

    private fun parse(raw: String): ProxyErrorExplanation {
        val payload = JSONObject(raw)
        val diagnostics = payload.optJSONArray("diagnostics")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    add(array.optInt(index))
                }
            }
        }.orEmpty()
        return ProxyErrorExplanation(
            mode = payload.optString("mode", "unknown"),
            occurredAtEpochMillis = payload.optLong("occurredAtEpochMillis", 0L),
            rawMessage = payload.optString("rawMessage"),
            diagnostics = diagnostics,
            deviceInfo = payload.optString("deviceInfo"),
            serviceLog = payload.optString("serviceLog"),
        )
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
}
