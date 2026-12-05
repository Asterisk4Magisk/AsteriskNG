// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.quicksettings

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.R
import app.modes.RunModeVpnService
import data.AndroidAppStateStore
import features.logs.AndroidAppLogger
import features.settings.locale.localizedFromSavedLanguage
import features.widget.ProxyWidgetUpdater
import features.widget.applyProxyWidgetToggle
import features.widget.recordProxyWidgetFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

internal class RootQuickSettingsOperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val toggleMutex = Mutex()
    private var foregroundStarted = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedFromSavedLanguage())
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = toggleRequest(intent)
        if (!promoteToForeground(request, startId)) return START_NOT_STICKY
        launchToggle(request, startId)
        return START_NOT_STICKY
    }

    private fun toggleRequest(intent: Intent?): ToggleRequest {
        return ToggleRequest(
            runMode = intent?.getIntExtra(RunModeExtra, RunModeVpnService) ?: RunModeVpnService,
            shouldRun = intent?.getBooleanExtra(ShouldRunExtra, false) ?: false,
            fromWidget = intent?.getBooleanExtra(FromWidgetExtra, false) == true,
            hasShouldRunExtra = intent?.hasExtra(ShouldRunExtra) == true,
        )
    }

    private fun promoteToForeground(request: ToggleRequest, startId: Int): Boolean {
        if (foregroundStarted) return true
        return try {
            promoteToForeground()
            foregroundStarted = true
            true
        } catch (error: Exception) {
            reportForegroundFailure(request, error, startId)
            false
        }
    }

    private fun launchToggle(request: ToggleRequest, startId: Int) {
        scope.launch {
            try {
                toggleMutex.withLock { dispatchToggle(request) }
            } finally {
                if (request.fromWidget) {
                    ProxyWidgetUpdater.finishToggle(this@RootQuickSettingsOperationService)
                }
                stopSelf(startId)
            }
        }
    }

    private suspend fun dispatchToggle(request: ToggleRequest) {
        when {
            request.fromWidget -> runWidgetToggle(request.runMode, request.shouldRun)
            request.hasShouldRunExtra && request.runMode != RunModeVpnService -> {
                runTileToggle(request.runMode, request.shouldRun)
            }
            else -> ProxyQuickSettingsTileService.finishToggle()
        }
    }

    private suspend fun runTileToggle(runMode: Int, shouldRun: Boolean) {
        val _ = runCatching {
            AndroidAppLogger.info(LogTag, "root_tile_foreground runMode=$runMode shouldRun=$shouldRun")
        }
        ProxyQuickSettingsTileService.runToggle(this, runMode, shouldRun)
    }

    private fun reportForegroundFailure(request: ToggleRequest, error: Exception, startId: Int) {
        try {
            if (request.fromWidget) {
                recordProxyWidgetFailure(request.runMode, error)
            } else {
                ProxyQuickSettingsTileService.reportToggleFailure(this, error)
            }
        } finally {
            stopSelf(startId)
            if (request.fromWidget) {
                ProxyWidgetUpdater.finishToggle(this)
            } else {
                ProxyQuickSettingsTileService.finishToggle()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runWidgetToggle(runMode: Int, shouldRun: Boolean) {
        val stateStore = AndroidAppStateStore.get(this)
        val state = stateStore.state.value
        if (state.runMode != runMode) return
        try {
            applyProxyWidgetToggle(stateStore, state, shouldRun)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AndroidAppLogger.warn(LogTag, "root_widget_toggle failed", error)
            recordProxyWidgetFailure(runMode, error)
        }
    }

    private fun promoteToForeground() {
        val title = getString(R.string.app_name)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ChannelId, title, NotificationManager.IMPORTANCE_LOW),
        )
        val notification = NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .setContentTitle(title)
            .setContentText(getString(R.string.quick_settings_tile_processing))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NotificationId, notification)
        }
    }

    private data class ToggleRequest(
        val runMode: Int,
        val shouldRun: Boolean,
        val fromWidget: Boolean,
        val hasShouldRunExtra: Boolean,
    )

    companion object {
        private const val LogTag = "RootQuickSettingsOperation"
        private const val ChannelId = "root_quick_settings_operation"
        private const val NotificationId = 20819
        private const val RunModeExtra = "run_mode"
        private const val ShouldRunExtra = "should_run"
        private const val FromWidgetExtra = "from_widget"

        fun start(context: Context, runMode: Int, shouldRun: Boolean) {
            val request = Intent(context, RootQuickSettingsOperationService::class.java)
                .putExtra(RunModeExtra, runMode)
                .putExtra(ShouldRunExtra, shouldRun)
            ContextCompat.startForegroundService(context, request)
        }

        fun startFromWidget(context: Context, runMode: Int, shouldRun: Boolean) {
            val request = Intent(context, RootQuickSettingsOperationService::class.java)
                .putExtra(RunModeExtra, runMode)
                .putExtra(ShouldRunExtra, shouldRun)
                .putExtra(FromWidgetExtra, true)
            ContextCompat.startForegroundService(context, request)
        }
    }
}
