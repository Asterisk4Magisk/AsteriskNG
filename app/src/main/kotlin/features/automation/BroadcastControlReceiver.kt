// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.AsteriskApplication
import data.AndroidAppStateStore
import engine.proxy.DiagnosticRedaction
import features.logs.AndroidAppLogger
import engine.proxy.ProxyServiceResult
import engine.proxy.ProxyServiceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

class BroadcastControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = parseBroadcastControlCommand(intent.action, context.packageName) ?: return
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        operationScope.launch {
            try {
                operationMutex.withLock {
                    BroadcastControlHandler(appContext).handle(command)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) {
                    throw error
                }
                AndroidAppLogger.error(
                    LogTag,
                    "Broadcast control ${command.actionName} failed unexpectedly: ${DiagnosticRedaction.startFailureMessage(error)}",
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val operationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val operationMutex = Mutex()
    }
}

private class BroadcastControlHandler(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val stateStore by lazy { AndroidAppStateStore.get(appContext) }
    private val proxyEngine by lazy { (appContext as AsteriskApplication).proxyEngine }
    private val proxyServiceUseCase by lazy {
        ProxyServiceUseCase(
            proxyEngine = proxyEngine,
            requestVpnPermission = {
                AndroidAppLogger.warn(LogTag, "Broadcast control cannot request VPN permission in the background")
                false
            },
        )
    }

    suspend fun handle(command: BroadcastControlCommand) {
        val configuredState = stateStore.state.value
        if (!configuredState.enableBroadcastControl) {
            AndroidAppLogger.warn(LogTag, "Ignored ${command.actionName} because broadcast control is disabled")
            return
        }

        if (dispatchBroadcastUpdate(
                command = command,
                enabled = configuredState.enableBroadcastControl,
                gateway = AndroidBroadcastUpdateGateway(appContext as AsteriskApplication),
            )
        ) {
            AndroidAppLogger.info(LogTag, "Broadcast control ${command.actionName} dispatched")
            return
        }

        val running = syncProxyRunningState(configuredState.runMode)
        val state = stateStore.state.value.copy(proxyRunning = running)
        val selectedServer = state.proxyServers.firstOrNull { server -> server.id == state.selectedProxyServerId }

        val result = when (command) {
            BroadcastControlCommand.Start -> {
                if (running) {
                    ProxyServiceResult.Success(proxyRunning = true)
                } else {
                    proxyServiceUseCase.toggle(state.copy(proxyRunning = false), selectedServer)
                }
            }

            BroadcastControlCommand.Stop -> {
                if (!running) {
                    ProxyServiceResult.Success(proxyRunning = false)
                } else {
                    proxyServiceUseCase.stop(state.runMode)
                }
            }

            BroadcastControlCommand.Toggle -> proxyServiceUseCase.toggle(state, selectedServer)
            else -> return
        }

        applyResult(command, result)
    }

    private suspend fun syncProxyRunningState(runMode: Int): Boolean {
        val currentState = stateStore.state.value
        val running = runCatching { proxyEngine.status(runMode, currentState).running }
            .onFailure { error ->
                AndroidAppLogger.warn(LogTag, "Failed to read proxy status for external control", error)
            }
            .getOrElse { currentState.proxyRunning }
        if (currentState.proxyRunning != running) {
            stateStore.update { state -> state.copy(proxyRunning = running) }
        }
        return running
    }

    private fun applyResult(
        command: BroadcastControlCommand,
        result: ProxyServiceResult,
    ) {
        when (result) {
            is ProxyServiceResult.Success -> {
                stateStore.update { state ->
                    state.copy(
                        proxyRunning = result.proxyRunning,
                        localProxyPort = result.appState?.localProxyPort ?: state.localProxyPort,
                    )
                }
                AndroidAppLogger.info(LogTag, "Broadcast control ${command.actionName} completed: running=${result.proxyRunning}")
            }

            ProxyServiceResult.MissingServer -> {
                AndroidAppLogger.warn(LogTag, "Broadcast control ${command.actionName} ignored because no proxy server is selected")
            }

            is ProxyServiceResult.Failed -> {
                if (result.error is CancellationException) {
                    throw result.error
                }
                stateStore.update { state -> state.copy(proxyRunning = false) }
                AndroidAppLogger.error(
                    LogTag,
                    "Broadcast control ${command.actionName} failed: ${DiagnosticRedaction.startFailureMessage(result.error)}",
                )
            }
        }
    }
}

private const val LogTag = "BroadcastControl"
