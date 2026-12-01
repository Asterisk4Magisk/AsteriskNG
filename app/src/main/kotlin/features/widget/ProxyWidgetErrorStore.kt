// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import androidx.core.content.edit
import engine.root.runtime.ProxyErrorExplanation
import features.logs.AndroidAppLogger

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

    fun save(context: Context, explanation: ProxyErrorExplanation) {
        runCatching {
            preferences(context).edit {
                putString(KeyExplanation, ProxyWidgetErrorCodec.encode(explanation))
            }
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to persist the widget error", error)
        }
    }

    fun load(context: Context): ProxyErrorExplanation? {
        val raw = preferences(context).getString(KeyExplanation, null) ?: return null
        return runCatching { ProxyWidgetErrorCodec.decode(raw) }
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
}
