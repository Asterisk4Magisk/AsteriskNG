// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import app.R
import app.modes.RunModeVpnService
import engine.root.mode.RootModeCatalog
import engine.root.runtime.DiagnosticRedaction
import engine.root.runtime.ProxyErrorBus
import engine.root.runtime.ProxyErrorExplanation
import features.proxy.toggle.ProxyToggleFailure

/**
 * Stores the last widget failure for the error badge and the details dialog. Root failures are
 * published to [ProxyErrorBus] synchronously by the ROOT engine with the supervisor report
 * attached, so reuse that explanation when it belongs to this attempt; otherwise build one from
 * the failure the toggle reported.
 */
internal fun persistWidgetError(
    context: Context,
    runMode: Int,
    failure: ProxyToggleFailure?,
    startedAt: Long,
) {
    val published = ProxyErrorBus.observe().value?.takeIf { explanation ->
        explanation.occurredAtEpochMillis >= startedAt
    }
    val explanation = published ?: buildWidgetExplanation(context, runMode, failure)
    ProxyWidgetErrorStore.save(context, explanation)
}

internal fun buildWidgetExplanation(
    context: Context,
    runMode: Int,
    failure: ProxyToggleFailure?,
): ProxyErrorExplanation {
    val message = failure?.message ?: context.getString(R.string.quick_settings_tile_toggle_failed)
    val stackTrace = failure?.cause?.stackTraceToString()
    val details = if (stackTrace.isNullOrBlank()) message else "$message\n\n$stackTrace"
    return ProxyErrorExplanation(
        mode = widgetRunModeName(runMode),
        occurredAtEpochMillis = System.currentTimeMillis(),
        rawMessage = DiagnosticRedaction.redact(details),
        diagnostics = emptyList(),
    )
}

internal fun widgetRunModeName(runMode: Int): String {
    return if (runMode == RunModeVpnService) {
        "vpn"
    } else {
        RootModeCatalog.find(runMode)?.daemonMode?.wireValue ?: "unknown"
    }
}
