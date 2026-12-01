// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.AsteriskApplication
import app.R
import app.modes.RunModeVpnService
import data.AndroidAppStateStore
import engine.root.mode.RootModeCatalog
import engine.root.runtime.DiagnosticRedaction
import engine.root.runtime.ProxyErrorBus
import engine.root.runtime.ProxyErrorExplanation
import features.logs.AndroidAppLogger
import features.proxy.toggle.ProxyToggleFailure
import features.proxy.toggle.ProxyToggleFailureKind
import features.proxy.toggle.applyProxyToggle
import features.proxy.toggle.proxyToggleErrorMessage
import features.proxy.toggle.readLiveProxyRunning
import features.proxy.toggle.showProxyToggleToast
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

/**
 * Invisible trampoline behind the launcher widget. A widget tap can arrive while the app is in
 * the background, and only a foreground activity can reliably show the system VPN consent dialog
 * and start the proxy from there. The widget therefore opens this activity through a
 * [android.app.PendingIntent] and it finishes as soon as the toggle is applied.
 */
class ProxyWidgetToggleActivity : ComponentActivity() {
    private val stateStore by lazy { AndroidAppStateStore.get(applicationContext) }
    private var permissionContinuation: CancellableContinuation<Boolean>? = null

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            permissionContinuation?.resume(result.resultCode == Activity.RESULT_OK)
            permissionContinuation = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null || !toggleInProgress.compareAndSet(false, true)) {
            finishAndRemoveTask()
            return
        }
        lifecycleScope.launch {
            try {
                toggle()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to toggle the proxy from the launcher widget", error)
                val message = error.proxyToggleErrorMessage(applicationContext)
                persistError(
                    runMode = stateStore.state.value.runMode,
                    failure = ProxyToggleFailure(ProxyToggleFailureKind.Failed, message, error),
                    startedAt = System.currentTimeMillis(),
                )
                showProxyToggleToast(message)
            } finally {
                toggleInProgress.set(false)
                ProxyWidgetUpdater.finishProcessing(applicationContext)
                // The trampoline runs in its own task. Remove that task instead of leaving an
                // empty entry behind, otherwise a recents quick-switch can relaunch this activity
                // and toggle the proxy again while the user is only trying to leave the app.
                finishAndRemoveTask()
            }
        }
    }

    private suspend fun toggle() {
        val app = application as AsteriskApplication
        val state = stateStore.state.value
        val running = readLiveProxyRunning(applicationContext, state.runMode, app.proxyEngine)
        if (running == null) {
            val message = getString(R.string.quick_settings_tile_toggle_failed)
            persistError(state.runMode, failure = null, startedAt = System.currentTimeMillis())
            showProxyToggleToast(message)
            return
        }
        if (!running && state.runMode == RunModeVpnService) {
            val consent = VpnService.prepare(this)
            if (consent != null && !awaitVpnPermission(consent)) {
                // A cancelled consent is a user decision, not a widget failure: the system dialog
                // and the toast already explain what happened.
                showProxyToggleToast(getString(R.string.quick_settings_tile_vpn_permission_required))
                return
            }
        }
        ProxyWidgetUpdater.renderProcessing(
            applicationContext,
            if (running) ProxyWidgetProcessing.Disconnecting else ProxyWidgetProcessing.Connecting,
        )
        val startedAt = System.currentTimeMillis()
        var failure: ProxyToggleFailure? = null
        val result = applyProxyToggle(
            stateStore = stateStore,
            state = state,
            shouldRun = !running,
            openVpnPermission = {},
        ) { failed ->
            failure = failed
        }
        if (result != null) {
            ProxyWidgetErrorStore.clear(applicationContext)
            return
        }
        val currentFailure = failure
        if (currentFailure?.kind == ProxyToggleFailureKind.MissingVpnPermission) return
        persistError(state.runMode, currentFailure, startedAt)
    }

    /**
     * Root start failures are published to [ProxyErrorBus] synchronously by the ROOT engine, with
     * the supervisor report attached. Reuse that explanation; otherwise build one from the
     * failure the toggle reported.
     */
    private fun persistError(runMode: Int, failure: ProxyToggleFailure?, startedAt: Long) {
        val published = ProxyErrorBus.observe().value?.takeIf { explanation ->
            explanation.occurredAtEpochMillis >= startedAt
        }
        val explanation = published ?: buildExplanation(runMode, failure)
        ProxyWidgetErrorStore.save(applicationContext, explanation)
    }

    private fun buildExplanation(runMode: Int, failure: ProxyToggleFailure?): ProxyErrorExplanation {
        val message = failure?.message ?: getString(R.string.quick_settings_tile_toggle_failed)
        val stackTrace = failure?.cause?.stackTraceToString()
        val details = if (stackTrace.isNullOrBlank()) message else "$message\n\n$stackTrace"
        return ProxyErrorExplanation(
            mode = runModeName(runMode),
            occurredAtEpochMillis = System.currentTimeMillis(),
            rawMessage = DiagnosticRedaction.redact(details),
            diagnostics = emptyList(),
        )
    }

    private fun runModeName(runMode: Int): String {
        return if (runMode == RunModeVpnService) {
            "vpn"
        } else {
            RootModeCatalog.find(runMode)?.daemonMode?.wireValue ?: "unknown"
        }
    }

    private suspend fun awaitVpnPermission(intent: Intent): Boolean {
        return suspendCancellableCoroutine { continuation ->
            permissionContinuation = continuation
            continuation.invokeOnCancellation {
                if (permissionContinuation === continuation) permissionContinuation = null
            }
            runCatching { vpnPermissionLauncher.launch(intent) }
                .onFailure {
                    permissionContinuation = null
                    continuation.resume(false)
                }
        }
    }

    private companion object {
        private const val LogTag = "ProxyWidgetToggle"

        /** Guards against two instances applying the same tap twice. */
        private val toggleInProgress = AtomicBoolean(false)
    }
}
