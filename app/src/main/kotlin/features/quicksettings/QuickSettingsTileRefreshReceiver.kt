// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.quicksettings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import features.boot.restoreTrafficStats
import features.logs.AndroidAppLogger
import features.widget.ProxyWidgetUpdater

/** A payload-free runtime refresh. ROOT configurations persist this receiver's component name. */
class QuickSettingsTileRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ProxyQuickSettingsTileService.refreshIfListening()
        // A broadcast has one pending result. Keep it until both refreshes finish.
        val pendingResult = goAsync()
        val restoration = if (intent.action == ActionVpnSessionEnded) null else context.restoreTrafficStats()
        ProxyWidgetUpdater.refresh(context, pendingResult, restoration)
    }

    companion object {
        private const val ActionVpnSessionEnded = "features.quicksettings.action.VPN_SESSION_ENDED"

        internal fun notifyVpnSessionEnded(context: Context) {
            try {
                if (ProxyWidgetUpdater.hasWidgets(context)) {
                    context.sendBroadcast(
                        Intent(context, QuickSettingsTileRefreshReceiver::class.java).setAction(ActionVpnSessionEnded),
                    )
                }
            } catch (error: RuntimeException) {
                AndroidAppLogger.warn("ProxyRuntimeRefresh", "Failed to request a widget refresh", error)
            }
        }
    }
}
