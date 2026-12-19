// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.quicksettings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.AsteriskApplication
import features.proxy.server.list.ProxySelectionActivity
import features.proxy.toggle.readLiveProxyRunning
import kotlinx.coroutines.launch
import system.AndroidLauncherIcon

class ProxyQuickSettingsHomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val app = application as AsteriskApplication
            val running = readLiveProxyRunning(app, app.stateStore.state.value.runMode, app.proxyEngine)
            if (isFinishing) return@launch

            val target = if (running == true) {
                ProxySelectionActivity.launchIntent(app)
            } else {
                AndroidLauncherIcon.launchIntent(app)
            }
            startActivity(target)
            finish()
        }
    }
}
