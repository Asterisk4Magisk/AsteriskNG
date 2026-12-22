// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TrafficStatsRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val restoration = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> context.restoreTrafficStats(boot = true)
            Intent.ACTION_MY_PACKAGE_REPLACED -> context.restoreTrafficStats(packageUpdated = true)
            else -> return
        } ?: return
        val pendingResult = goAsync()
        restoration.invokeOnCompletion { pendingResult.finish() }
    }
}
