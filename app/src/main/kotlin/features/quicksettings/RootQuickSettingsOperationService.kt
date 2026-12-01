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
import features.proxy.toggle.ProxyToggleFailure
import features.proxy.toggle.ProxyToggleFailureKind
import features.proxy.toggle.applyProxyToggle
import features.proxy.toggle.proxyToggleErrorMessage
import features.settings.locale.localizedFromSavedLanguage
import features.widget.ProxyWidgetErrorStore
import features.widget.ProxyWidgetUpdater
import features.widget.persistWidgetError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

internal class RootQuickSettingsOperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedFromSavedLanguage())
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            promoteToForeground()
        } catch (error: Exception) {
            val fromWidget = intent?.getBooleanExtra(FromWidgetExtra, false) == true
            try {
                if (fromWidget) {
                    persistWidgetError(
                        this,
                        intent.getIntExtra(RunModeExtra, RunModeVpnService),
                        ProxyToggleFailure(
                            ProxyToggleFailureKind.Failed,
                            error.proxyToggleErrorMessage(this),
                            error,
                        ),
                        System.currentTimeMillis(),
                    )
                    ProxyWidgetUpdater.finishProcessing(this)
                } else {
                    ProxyQuickSettingsTileService.reportToggleFailure(this, error)
                }
            } finally {
                stopSelf(startId)
                if (!fromWidget) ProxyQuickSettingsTileService.finishToggle()
            }
            return START_NOT_STICKY
        }

        val runMode = intent?.getIntExtra(RunModeExtra, RunModeVpnService) ?: RunModeVpnService
        val shouldRun = intent?.getBooleanExtra(ShouldRunExtra, false) ?: false
        val fromWidget = intent?.getBooleanExtra(FromWidgetExtra, false) == true
        scope.launch {
            try {
                when {
                    fromWidget -> runWidgetToggle(runMode, shouldRun)
                    intent != null && intent.hasExtra(ShouldRunExtra) && runMode != RunModeVpnService -> {
                        runCatching {
                            AndroidAppLogger.info(LogTag, "root_tile_foreground runMode=$runMode shouldRun=$shouldRun")
                        }
                        ProxyQuickSettingsTileService.runToggle(
                            this@RootQuickSettingsOperationService,
                            runMode,
                            shouldRun,
                        )
                    }
                    else -> ProxyQuickSettingsTileService.finishToggle()
                }
            } finally {
                if (fromWidget) ProxyWidgetUpdater.finishProcessing(this@RootQuickSettingsOperationService)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runWidgetToggle(runMode: Int, shouldRun: Boolean) {
        val stateStore = AndroidAppStateStore.get(this)
        val state = stateStore.state.value
        if (state.runMode != runMode) return
        val startedAt = System.currentTimeMillis()
        var failure: ProxyToggleFailure? = null
        try {
            val result = applyProxyToggle(
                stateStore = stateStore,
                state = state,
                shouldRun = shouldRun,
                openVpnPermission = {},
            ) { failed -> failure = failed }
            if (result != null) {
                ProxyWidgetErrorStore.clear(this)
                return
            }
            val currentFailure = failure
            if (currentFailure?.kind == ProxyToggleFailureKind.MissingVpnPermission ||
                currentFailure?.kind == ProxyToggleFailureKind.MissingServer
            ) {
                return
            }
            persistWidgetError(this, runMode, currentFailure, startedAt)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AndroidAppLogger.warn(LogTag, "root_widget_toggle failed", error)
            persistWidgetError(
                this,
                runMode,
                ProxyToggleFailure(ProxyToggleFailureKind.Failed, error.proxyToggleErrorMessage(this), error),
                startedAt,
            )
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
