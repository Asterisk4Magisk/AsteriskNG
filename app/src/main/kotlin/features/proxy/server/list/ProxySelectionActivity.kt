// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.AppState
import app.AsteriskApplication
import app.LocalAppChromeState
import app.LocalAppStateStore
import app.LocalIsWideScreen
import app.LocalUpdateAppState
import app.R
import app.collectAppChromeState
import app.effects.ProxyStatusSynchronizer
import app.observeScreenshotProtection
import data.AppSettingsPreferences
import engine.proxy.latency.AndroidProxyLatencyTester
import features.quicksettings.ProxyQuickSettingsTileService
import features.settings.locale.ProvideAppLanguage
import features.settings.locale.localizedAppContext
import system.AndroidLauncherIcon
import system.currentSystemUiSnapshot
import system.setRecentTasksHidden
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import ui.AppTheme
import ui.components.sheetHorizontalInsets
import ui.feedback.AndroidToastTipNotifier
import ui.keyColorFor
import ui.layout.LocalAdaptiveWindow
import ui.layout.LocalSheetHandlesHorizontalInsets
import ui.layout.avoidFold
import ui.layout.rememberAdaptiveWindow

class ProxySelectionActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val settings = AppSettingsPreferences(newBase).load()
        super.attachBaseContext(newBase.localizedAppContext(settings.languageMode, settings.colorMode))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (shouldOpenMain(intent)) {
            openMain()
            return
        }
        setRecentTasksHidden(true)
        enableEdgeToEdge()
        observeScreenshotProtection()
        setContent {
            ProxySelectionSheet(
                application = application as AsteriskApplication,
                onDismiss = ::finishAndRemoveTask,
                onOpenMain = ::openMain,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (shouldOpenMain(intent)) openMain()
    }

    private fun shouldOpenMain(intent: Intent): Boolean =
        intent.action == TileService.ACTION_QS_TILE_PREFERENCES && !ProxyQuickSettingsTileService.isTileActive

    private fun openMain() {
        startActivity(AndroidLauncherIcon.launchIntent(this))
        finishAndRemoveTask()
    }

    companion object {
        fun launchIntent(context: Context): Intent =
            Intent(context, ProxySelectionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

@Composable
private fun ProxySelectionSheet(
    application: AsteriskApplication,
    onDismiss: () -> Unit,
    onOpenMain: () -> Unit,
) {
    val stateStore = application.stateStore
    val chromeState by stateStore.collectAppChromeState()
    val systemUi = application.currentSystemUiSnapshot()
    val window = rememberAdaptiveWindow()
    val updateAppState: ((AppState) -> AppState) -> Unit = remember(stateStore) {
        { transform -> stateStore.update(transform) }
    }
    val latencyTester = remember(application) { AndroidProxyLatencyTester(application) }
    val notifier = remember(application) { AndroidToastTipNotifier(application) }

    // The sheet can be the first UI opened after the app process was reclaimed.
    ProxyStatusSynchronizer(stateStore, application.proxyEngine, updateAppState)

    ProvideAppLanguage(chromeState.languageMode, systemUi.locale) {
        AppTheme(
            colorMode = chromeState.colorMode,
            keyColor = keyColorFor(chromeState.seedIndex),
            systemDark = systemUi.isDark,
        ) {
            CompositionLocalProvider(
                LocalAppStateStore provides stateStore,
                LocalUpdateAppState provides updateAppState,
                LocalAppChromeState provides chromeState,
                LocalAdaptiveWindow provides window,
                LocalSheetHandlesHorizontalInsets provides true,
                LocalIsWideScreen provides false,
            ) {
                WindowBottomSheet(
                    show = true,
                    onDismissRequest = onDismiss,
                    modifier = Modifier.avoidFold(window),
                    insideMargin = DpSize.Zero,
                    backgroundColor = MiuixTheme.colorScheme.surface,
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(window.height * 0.85f)
                            .sheetHorizontalInsets(insideMargin = 0.dp)
                            .consumeWindowInsets(WindowInsets.statusBars),
                    ) {
                        ProxyServerListContent(
                            padding = WindowInsets.navigationBars.asPaddingValues(),
                            appScope = application.appScope,
                            proxyEngine = application.proxyEngine,
                            proxyLatencyTester = latencyTester,
                            tipNotifier = notifier,
                            navigationIcon = {
                                IconButton(onClick = onDismiss) {
                                    Icon(
                                        imageVector = MiuixIcons.Close,
                                        modifier = Modifier.size(20.dp),
                                        contentDescription = stringResource(R.string.common_close),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                            },
                            extraActions = {
                                IconButton(onClick = onOpenMain) {
                                    Icon(
                                        imageVector = MiuixIcons.Layers,
                                        modifier = Modifier.size(22.dp),
                                        contentDescription = stringResource(R.string.proxy_server_list_open_main),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
