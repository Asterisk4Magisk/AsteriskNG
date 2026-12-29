// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.usecase

import android.content.Context
import app.AppState
import app.modes.RunModeBpf2Socks
import app.modes.RunModeTun2Socks
import app.modes.RunModeTproxy
import app.modes.RunModeVpnService
import app.modes.isRootRunMode
import engine.proxy.AndroidProxyEngine
import engine.root.runtime.RootFailureWatcher
import engine.hevtun.deleteHevSocks5TunnelLogFile
import features.logs.AndroidAppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import system.AndroidRootShellGateway

internal class SwitchRunModeUseCase(
    context: Context,
    private val proxyEngine: AndroidProxyEngine,
    private val rootAccess: AndroidRootShellGateway,
    private val rootBootScriptUseCase: RootBootScriptUseCase,
) {
    private val appContext = context.applicationContext

    suspend fun switchRunMode(
        currentState: AppState,
        targetRunMode: Int,
    ): SwitchRunModeResult = withContext(Dispatchers.IO) {
        switchRunModeInBackground(currentState, targetRunMode)
    }

    private suspend fun switchRunModeInBackground(
        currentState: AppState,
        targetRunMode: Int,
    ): SwitchRunModeResult {
        val normalizedTargetMode = when (targetRunMode) {
            RunModeTproxy -> RunModeTproxy
            RunModeTun2Socks -> RunModeTun2Socks
            RunModeBpf2Socks -> RunModeBpf2Socks
            else -> RunModeVpnService
        }
        if (currentState.runMode == normalizedTargetMode) {
            return SwitchRunModeResult.Success(
                runMode = currentState.runMode,
                proxyRunning = currentState.proxyRunning,
            )
        }

        val targetRequiresRoot = normalizedTargetMode.isRootRunMode()
        val currentRootRequiresShutdown = currentState.runMode.isRootRunMode() &&
            (currentState.proxyRunning || currentState.serviceControl.enabled)
        if (targetRequiresRoot && !rootAccess.hasRootAccess()) {
            return SwitchRunModeResult.RootUnavailable(proxyRunning = currentState.proxyRunning)
        }

        val stoppedRunning = if (!targetRequiresRoot) {
            leaveRootForVpn(currentState, currentRootRequiresShutdown)
            false
        } else if (currentState.proxyRunning || currentRootRequiresShutdown) {
            runCatching {
                if (currentState.runMode.isRootRunMode()) {
                    proxyEngine.shutdownCurrentRunMode(currentState.runMode)
                } else {
                    proxyEngine.stopCurrentRunMode(currentState.runMode)
                }
            }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    return SwitchRunModeResult.StopFailed(error)
                }
                .running
        } else {
            false
        }

        runModeSwitchLogCleanupActions(normalizedTargetMode).forEach { action ->
            when (action) {
                RunModeSwitchLogCleanupAction.DeleteHevSocks5TunnelLog -> deleteHevSocks5TunnelLog()
            }
        }

        // A failed ROOT cycle can leave diagnostics active even when no service is running.
        // Finish that work before publishing the new mode, including transitions into VPN.
        if (currentState.runMode.isRootRunMode()) {
            RootFailureWatcher.stop()
        }

        return SwitchRunModeResult.Success(
            runMode = normalizedTargetMode,
            proxyRunning = stoppedRunning,
        )
    }

    private suspend fun leaveRootForVpn(state: AppState, shouldShutdown: Boolean) {
        val needsRoot = shouldShutdown || state.enableRootBootScript
        val hasRoot = !needsRoot || rootAccess.hasRootAccess()
        if (!hasRoot) {
            AndroidAppLogger.warn(LogTag, "Skipping ROOT cleanup before VPN because ROOT access is unavailable")
        }

        tryRootCleanup("shut down the ROOT service") {
            proxyEngine.leaveRootForVpn(state.runMode, shutdown = hasRoot && shouldShutdown)
        }
        if (hasRoot && state.enableRootBootScript) {
            tryRootCleanup("remove the ROOT boot script") { rootBootScriptUseCase.uninstallForVpnSwitch() }
        }
    }

    private inline fun tryRootCleanup(operation: String, action: () -> Unit) {
        try {
            action()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            AndroidAppLogger.warn(LogTag, "Failed to $operation while switching to VPN", error)
        }
    }

    private fun deleteHevSocks5TunnelLog() {
        runCatching { appContext.deleteHevSocks5TunnelLogFile() }
            .onFailure { error -> AndroidAppLogger.warn(LogTag, "Failed to delete Hev TUN log", error) }
    }

}

internal enum class RunModeSwitchLogCleanupAction {
    DeleteHevSocks5TunnelLog,
}

internal fun runModeSwitchLogCleanupActions(targetRunMode: Int): List<RunModeSwitchLogCleanupAction> {
    return if (targetRunMode == RunModeTun2Socks) {
        emptyList()
    } else {
        listOf(RunModeSwitchLogCleanupAction.DeleteHevSocks5TunnelLog)
    }
}

internal sealed interface SwitchRunModeResult {
    data class Success(
        val runMode: Int,
        val proxyRunning: Boolean,
    ) : SwitchRunModeResult

    data class RootUnavailable(
        val proxyRunning: Boolean,
    ) : SwitchRunModeResult

    data class StopFailed(
        val error: Throwable,
    ) : SwitchRunModeResult
}

private const val LogTag = "SwitchRunMode"
