// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.feedback

import android.content.Context
import androidx.annotation.StringRes
import app.R
import app.modes.RunModeVpnService
import engine.proxy.DiagnosticRedaction
import engine.proxy.ProxyErrorBus
import engine.proxy.ProxyErrorExplanation
import engine.proxy.ProxyStartRequirementException
import engine.proxy.ReportedProxyStartException
import engine.root.mode.RootModeCatalog
import features.logs.AndroidAppLogger
import features.settings.locale.localizedFromSavedLanguage
import kotlin.coroutines.cancellation.CancellationException

/** Returns a localized toast only when the user can resolve the failure directly. */
internal fun Context.reportProxyStartFailure(
    error: Throwable,
    runMode: Int,
    @StringRes titleRes: Int = R.string.proxy_error_dialog_title,
): String? {
    if (error is CancellationException) throw error
    AndroidAppLogger.error("ProxyStart", "start_failed mode=$runMode type=${error.javaClass.simpleName}")
    // The watcher may have published and the user may already have dismissed the report.
    if (error is ReportedProxyStartException) return null

    val localized = applicationContext.localizedFromSavedLanguage()
    if (runMode != RunModeVpnService) {
        error.rootOperationTipMessageOrNull(localized)?.let { return it }
    }
    if (error is ProxyStartRequirementException) {
        return localized.getString(error.messageId, *error.arguments)
    }

    val mode = if (runMode == RunModeVpnService) {
        "vpn"
    } else {
        RootModeCatalog.find(runMode)?.daemonMode?.wireValue ?: "unknown"
    }
    ProxyErrorBus.publish(
        ProxyErrorExplanation(
            titleRes = titleRes,
            mode = mode,
            occurredAtEpochMillis = System.currentTimeMillis(),
            rawMessage = DiagnosticRedaction.startFailureMessage(error),
            diagnostics = emptyList(),
        ),
    )
    return null
}

/** Tiles and widgets can be used without an activity to display the pending report. */
internal fun Context.proxyToggleFailureMessage(error: Throwable, runMode: Int, shouldRun: Boolean): String {
    if (error is CancellationException) throw error
    if (!shouldRun) {
        if (runMode != RunModeVpnService) error.rootOperationTipMessageOrNull(this)?.let { return it }
        return getString(R.string.quick_settings_tile_toggle_failed)
    }
    return reportProxyStartFailure(error, runMode) ?: getString(R.string.proxy_start_failed_open_app)
}
