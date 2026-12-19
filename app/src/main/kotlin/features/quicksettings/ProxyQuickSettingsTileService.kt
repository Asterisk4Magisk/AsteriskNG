// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.quicksettings

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.AsteriskApplication
import app.MainActivity
import app.R
import app.activeProxyServerName
import app.modes.RunModeVpnService
import data.AndroidAppStateStore
import engine.vpn.VpnSession
import features.proxy.toggle.applyProxyToggle
import features.proxy.toggle.proxyToggleState
import features.proxy.toggle.readLiveProxyRunning
import features.proxy.toggle.showProxyToggleToast
import features.settings.locale.localizedFromSavedLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ui.feedback.proxyToggleFailureMessage
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException

class ProxyQuickSettingsTileService : TileService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listeningJob: Job? = null
    private var refreshJob: Job? = null
    private val stateStore by lazy { AndroidAppStateStore.get(applicationContext) }
    private val proxyEngine by lazy { (application as AsteriskApplication).proxyEngine }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedFromSavedLanguage())
    }

    override fun onStartListening() {
        super.onStartListening()
        activeService = WeakReference(this)
        // A normal tile is bound whenever the panel opens, including after process death.
        // Keep it unavailable until its first live status has replaced SystemUI's cached state.
        if (operationInProgress.get()) {
            showProcessing()
        } else {
            updateTile(running = null)
        }
        listeningJob?.cancel()
        listeningJob = serviceScope.launch {
            // A surviving VPN may end before the app has ever shown it as running.
            launch {
                VpnSession.ended.collect {
                    if (stateStore.state.value.runMode == RunModeVpnService) refreshTile()
                }
            }
            stateStore.state
                .map { state -> state.proxyToggleState() }
                .distinctUntilChanged()
                .collect { refreshTile() }
        }
    }

    override fun onStopListening() {
        clearActiveService()
        listeningJob?.cancel()
        listeningJob = null
        refreshJob?.cancel()
        refreshJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // Capture what the user saw before any asynchronous status refresh can change it.
        val shouldRun = when (qsTile?.state) {
            Tile.STATE_ACTIVE -> false
            Tile.STATE_INACTIVE -> true
            else -> return
        }
        val runMode = stateStore.state.value.runMode
        if (!operationInProgress.compareAndSet(false, true)) return
        operationSequence.incrementAndGet()
        isTileActive = false
        refreshJob?.cancel()

        if (runMode != RunModeVpnService) {
            try {
                RootQuickSettingsOperationService.start(this, runMode, shouldRun)
            } catch (error: Exception) {
                try {
                    reportToggleFailure(this, error, runMode, shouldRun)
                } finally {
                    finishToggle()
                }
            }
            return
        }

        operationScope.launch {
            runToggle(this@ProxyQuickSettingsTileService, runMode, shouldRun, ::launchActivityAndCollapse)
        }
    }

    override fun onDestroy() {
        clearActiveService()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun clearActiveService() {
        if (activeService?.get() === this) {
            activeService = null
        }
    }

    private fun refreshTile(): Job {
        refreshJob?.cancel()
        return serviceScope.launch { refreshTileState() }.also { refreshJob = it }
    }

    private suspend fun refreshTileState() {
        val sequence = operationSequence.get()
        if (operationInProgress.get()) return
        val running = readLiveProxyRunning(applicationContext, stateStore.state.value.runMode, proxyEngine)
        // A toggle that began while the status was read owns the tile; the status is stale.
        if (operationInProgress.get()) return
        if (operationSequence.get() != sequence) return
        updateTile(running = running)
    }

    private fun showProcessing() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val tile = qsTile ?: return
            tile.subtitle = getString(R.string.quick_settings_tile_processing)
            tile.updateTile()
        }
    }

    private fun updateTile(running: Boolean?) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = when {
            running == null -> Tile.STATE_UNAVAILABLE
            running -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                running == null -> null
                running -> stateStore.state.value.activeProxyServerName()
                    ?: getString(R.string.quick_settings_tile_running)
                else -> getString(R.string.quick_settings_tile_stopped)
            }
        }
        tile.updateTile()
        isTileActive = tile.state == Tile.STATE_ACTIVE
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchActivityAndCollapse(intent: Intent?) {
        val targetIntent = (intent ?: Intent(this, MainActivity::class.java)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(targetIntent)
        }
    }

    companion object {
        private val operationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val operationInProgress = AtomicBoolean(false)
        private val operationSequence = AtomicLong(0)
        private var activeService: WeakReference<ProxyQuickSettingsTileService>? = null

        // SystemUI can stop listening before delivering the long press.
        internal var isTileActive = false
            private set

        internal suspend fun runToggle(
            context: Context,
            runMode: Int,
            shouldRun: Boolean,
            openVpnPermission: (Intent) -> Unit = {},
        ) {
            var finalRunning: Boolean? = null
            try {
                val stateStore = AndroidAppStateStore.get(context.applicationContext)
                val state = stateStore.state.value
                if (state.runMode != runMode) return

                activeService?.get()?.showProcessing()
                finalRunning = context.applyProxyToggle(stateStore, state, shouldRun, openVpnPermission)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                reportToggleFailure(context, error, runMode, shouldRun)
            } finally {
                finishToggle(finalRunning)?.join()
            }
        }

        internal fun finishToggle(running: Boolean? = null): Job? {
            operationInProgress.set(false)
            val service = activeService?.get() ?: return null
            service.refreshJob?.cancel()
            service.updateTile(running)
            return if (running == null) service.refreshTile() else null
        }

        internal fun reportToggleFailure(context: Context, error: Exception, runMode: Int, shouldRun: Boolean) {
            context.showProxyToggleToast(context.proxyToggleFailureMessage(error, runMode, shouldRun))
        }

        /** Runtime broadcasts only refresh a bound tile; the next panel opening reads the rest. */
        internal fun refreshIfListening() {
            activeService?.get()?.refreshTile()
        }
    }
}
