// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import app.AppState
import app.R
import app.modes.RunModeVpnService
import data.AndroidAppStateStore
import engine.proxy.DiagnosticRedaction
import engine.proxy.ProxyErrorBus
import engine.proxy.ProxyErrorExplanation
import engine.root.mode.RootModeCatalog
import features.proxy.toggle.applyProxyToggle
import features.proxy.toggle.showProxyToggleToast
import ui.feedback.proxyToggleFailureMessage

internal suspend fun Context.applyProxyWidgetToggle(
    stateStore: AndroidAppStateStore,
    state: AppState,
    shouldRun: Boolean,
) {
    val startedAt = System.currentTimeMillis()
    val result = applyProxyToggle(stateStore, state, shouldRun, openVpnPermission = {}) { error, message ->
        recordProxyWidgetFailure(state.runMode, error, message, startedAt)
    }
    if (result != null) ProxyWidgetErrorStore.clear(this)
}

internal fun Context.reportProxyWidgetFailure(runMode: Int, shouldRun: Boolean, error: Throwable) {
    val startedAt = System.currentTimeMillis()
    val message = proxyToggleFailureMessage(error, runMode, shouldRun)
    recordProxyWidgetFailure(runMode, error, message, startedAt)
    showProxyToggleToast(message)
}

/**
 * Stores the last widget failure for the error badge and the details dialog. Root failures are
 * published to [ProxyErrorBus] synchronously by the ROOT engine with the supervisor report
 * attached, so reuse that explanation when it belongs to this attempt; otherwise build one from
 * the failure the toggle reported.
 */
internal fun Context.recordProxyWidgetFailure(
    runMode: Int,
    error: Throwable? = null,
    message: String = getString(R.string.quick_settings_tile_toggle_failed),
    startedAt: Long? = null,
) {
    val mode = if (runMode == RunModeVpnService) "vpn" else {
        RootModeCatalog.find(runMode)?.daemonMode?.wireValue ?: "unknown"
    }
    val published = startedAt?.let { start ->
        ProxyErrorBus.observe().value?.takeIf { it.mode == mode && it.occurredAtEpochMillis >= start }
    }
    val explanation = published ?: ProxyErrorExplanation(
        mode = mode,
        occurredAtEpochMillis = System.currentTimeMillis(),
        rawMessage = DiagnosticRedaction.redact(
            error?.let { "$message\n\n${DiagnosticRedaction.startFailureMessage(it)}" } ?: message,
        ),
        diagnostics = emptyList(),
    )
    ProxyWidgetErrorStore.save(this, explanation)
}
