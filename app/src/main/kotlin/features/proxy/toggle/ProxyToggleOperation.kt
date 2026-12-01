// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.toggle

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.Toast
import app.AppState
import app.AsteriskApplication
import app.R
import app.modes.RunModeVpnService
import data.AndroidAppStateStore
import engine.proxy.AndroidProxyEngine
import engine.proxy.ProxyServiceResult
import engine.proxy.ProxyServiceUseCase
import engine.vpn.VpnSession
import features.logs.AndroidAppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feedback.rootOperationTipMessageOrNull
import kotlin.coroutines.cancellation.CancellationException

private const val LogTag = "ProxyToggleOperation"

/** Why a widget or tile tap did not apply a proxy state. */
internal enum class ProxyToggleFailureKind {
    MissingVpnPermission,
    MissingServer,
    Failed,
}

internal data class ProxyToggleFailure(
    val kind: ProxyToggleFailureKind,
    val message: String,
    val cause: Throwable? = null,
)

/**
 * Applies an explicit start or stop of the configured proxy mode and mirrors the result into the
 * app state. The quick settings tile and the launcher widget share this so both surfaces behave
 * the same.
 *
 * [openVpnPermission] receives the consent intent when the VPN permission is missing. Returning
 * null means that nothing was applied, for example because the user still has to grant it.
 */
internal suspend fun Context.applyProxyToggle(
    stateStore: AndroidAppStateStore,
    state: AppState,
    shouldRun: Boolean,
    openVpnPermission: (Intent) -> Unit,
    onFailure: (ProxyToggleFailure) -> Unit = {},
): Boolean? {
    if (shouldRun && state.runMode == RunModeVpnService) {
        VpnService.prepare(this)?.let { intent ->
            val message = getString(R.string.quick_settings_tile_vpn_permission_required)
            onFailure(ProxyToggleFailure(ProxyToggleFailureKind.MissingVpnPermission, message))
            showProxyToggleToast(message)
            openVpnPermission(intent)
            stateStore.update { currentState -> currentState.copy(proxyRunning = false) }
            return null
        }
    }

    val proxyServiceUseCase = ProxyServiceUseCase(
        proxyEngine = (applicationContext as AsteriskApplication).proxyEngine,
        requestVpnPermission = { intent ->
            openVpnPermission(intent)
            false
        },
    )
    val result = if (shouldRun) {
        val selectedServer = state.proxyServers.firstOrNull { server -> server.id == state.selectedProxyServerId }
        proxyServiceUseCase.start(state, selectedServer)
    } else {
        proxyServiceUseCase.stop(state.runMode)
    }
    return when (result) {
        is ProxyServiceResult.Success -> {
            stateStore.update { currentState ->
                currentState.copy(
                    proxyRunning = result.proxyRunning,
                    localProxyPort = result.appState?.localProxyPort ?: currentState.localProxyPort,
                )
            }
            showProxyToggleToast(
                if (result.proxyRunning) {
                    getString(R.string.proxy_server_list_service_started)
                } else {
                    getString(R.string.proxy_server_list_service_stopped)
                },
            )
            result.proxyRunning.takeIf { stateStore.state.value.runMode == state.runMode }
        }

        ProxyServiceResult.MissingServer -> {
            val message = getString(R.string.proxy_server_list_select_first)
            onFailure(ProxyToggleFailure(ProxyToggleFailureKind.MissingServer, message))
            showProxyToggleToast(message)
            null
        }

        is ProxyServiceResult.Failed -> {
            val message = result.error.proxyToggleErrorMessage(this)
            onFailure(ProxyToggleFailure(ProxyToggleFailureKind.Failed, message, result.error))
            showProxyToggleToast(message)
            null
        }
    }
}

/**
 * Reads the live proxy status without trusting the cached app state. Reading it can fail, which
 * callers must treat as unknown rather than as stopped.
 */
internal suspend fun readLiveProxyRunning(
    context: Context,
    runMode: Int,
    proxyEngine: AndroidProxyEngine,
): Boolean? {
    return try {
        if (runMode == RunModeVpnService) {
            withContext(Dispatchers.IO) { VpnSession.readRunning(context) }
        } else {
            proxyEngine.readRootStatus(runMode).running
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AndroidAppLogger.warn(LogTag, "Failed to read the live proxy status", error)
        null
    }
}

internal fun Context.showProxyToggleToast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

internal fun Throwable.proxyToggleErrorMessage(context: Context): String {
    return rootOperationTipMessageOrNull(context) ?: message
        ?: context.getString(R.string.quick_settings_tile_toggle_failed)
}
