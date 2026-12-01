// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.quicksettings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import features.logs.AndroidAppLogger
import features.widget.ProxyWidgetUpdater

/** A payload-free runtime refresh. ROOT configurations persist this receiver's component name. */
class QuickSettingsTileRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ProxyQuickSettingsTileService.refreshIfListening()
        ProxyWidgetUpdater.refresh(context, goAsync())
    }

    companion object {
        internal fun notifyVpnSessionEnded(context: Context) {
            try {
                if (ProxyWidgetUpdater.hasWidgets(context)) {
                    context.sendBroadcast(Intent(context, QuickSettingsTileRefreshReceiver::class.java))
                }
            } catch (error: RuntimeException) {
                AndroidAppLogger.warn("ProxyRuntimeRefresh", "Failed to request a widget refresh", error)
            }
        }
    }
}
