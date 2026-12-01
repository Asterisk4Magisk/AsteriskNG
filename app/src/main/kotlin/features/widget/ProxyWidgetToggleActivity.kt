// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.app.Activity
import android.content.Context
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
import features.logs.AndroidAppLogger
import features.proxy.toggle.proxyToggleErrorMessage
import features.proxy.toggle.readLiveProxyRunning
import features.proxy.toggle.showProxyToggleToast
import features.quicksettings.RootQuickSettingsOperationService
import features.settings.locale.localizedFromSavedLanguage
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume

/**
 * Invisible trampoline behind the launcher widget. A widget tap can arrive while the app is in
 * the background, and only a foreground activity can reliably show the system VPN consent dialog
 * and start the proxy from there. The widget therefore opens this activity through a
 * [android.app.PendingIntent] and it finishes as soon as the toggle is applied.
 *
 * ROOT toggles are handed to [RootQuickSettingsOperationService], a foreground service, so pressing
 * HOME or BACK cannot cancel a cycle that is already in flight. The VPN path stays here because it
 * may need the consent dialog.
 */
class ProxyWidgetToggleActivity : ComponentActivity() {
    private val stateStore by lazy { AndroidAppStateStore.get(applicationContext) }
    private var permissionContinuation: CancellableContinuation<Boolean>? = null
    private var handedOffToService = false

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            permissionContinuation?.resume(result.resultCode == Activity.RESULT_OK)
            permissionContinuation = null
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedFromSavedLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null || !ProxyWidgetUpdater.tryBeginToggle()) {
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
                val message = error.proxyToggleErrorMessage(this@ProxyWidgetToggleActivity)
                recordProxyWidgetFailure(stateStore.state.value.runMode, error, message)
                showProxyToggleToast(message)
            } finally {
                if (!handedOffToService) ProxyWidgetUpdater.finishToggle(applicationContext)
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
            recordProxyWidgetFailure(state.runMode)
            showProxyToggleToast(getString(R.string.quick_settings_tile_toggle_failed))
            return
        }
        if (state.runMode != RunModeVpnService) {
            ProxyWidgetUpdater.showProcessing(applicationContext, shouldRun = !running)
            RootQuickSettingsOperationService.startFromWidget(
                applicationContext,
                runMode = state.runMode,
                shouldRun = !running,
            )
            handedOffToService = true
            return
        }
        if (!running) {
            val consent = VpnService.prepare(this)
            if (consent != null && !awaitVpnPermission(consent)) {
                // A cancelled consent is a user decision, not a widget failure: the system dialog
                // and the toast already explain what happened.
                showProxyToggleToast(getString(R.string.quick_settings_tile_vpn_permission_required))
                return
            }
        }
        val currentState = stateStore.state.value
        if (currentState.runMode != state.runMode) return
        ProxyWidgetUpdater.showProcessing(applicationContext, shouldRun = !running)
        applyProxyWidgetToggle(stateStore, currentState, shouldRun = !running)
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
    }
}
