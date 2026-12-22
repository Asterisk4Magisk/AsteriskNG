// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.AppPopupHost
import ui.layout.PopupLayer
import ui.AppTheme
import ui.components.NavigationIcon
import ui.components.sheetHorizontalInsets
import ui.feedback.AndroidToastTipNotifier
import ui.keyColorFor
import ui.layout.LocalAdaptiveWindow
import ui.layout.LocalSheetHandlesHorizontalInsets
import ui.layout.avoidFold
import ui.layout.rememberAdaptiveWindow
import ui.layout.LocalPageBackdrop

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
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
    val visible = remember { mutableStateOf(true) }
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
                AppPopupHost {
                    val sheetHeightFraction = if (window.width > window.height) {
                        ProxySelectionLandscapeHeightFraction
                    } else {
                        ProxySelectionPortraitHeightFraction
                    }
                    GlassBottomSheet(
                        show = visible.value,
                        onDismissRequest = { visible.value = false },
                        onDismissFinished = onDismiss,
                        modifier = Modifier.avoidFold(window).height(window.height * sheetHeightFraction),
                        backdrop = LocalPageBackdrop.current,
                        progressiveBlur = true,
                        // The sheet hosts a fixed toolbar. Only the list behind it scrolls and needs blur.
                        scrollOffset = { 0f },
                        insideMargin = DpSize.Zero,
                        containerColor = MiuixTheme.colorScheme.surface,
                    ) { handlePadding ->
                        PopupLayer(
                            Modifier.fillMaxWidth()
                                .sheetHorizontalInsets(insideMargin = 0.dp)
                                .consumeWindowInsets(WindowInsets.statusBars),
                            backgroundColor = MiuixTheme.colorScheme.surface,
                        ) {
                            ProxyServerListContent(
                                padding = WindowInsets.navigationBars.asPaddingValues(),
                                appScope = application.appScope,
                                proxyEngine = application.proxyEngine,
                                proxyLatencyTester = latencyTester,
                                tipNotifier = notifier,
                                topBarPadding = handlePadding,
                                extraActions = {
                                    NavigationIcon(
                                        onClick = onOpenMain,
                                        symbol = MiuixIcons.Symbol.Forward,
                                        modifier = Modifier.semantics { role = Role.Button },
                                        contentDescription = stringResource(R.string.proxy_server_list_open_main),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val ProxySelectionPortraitHeightFraction = 0.75f
private const val ProxySelectionLandscapeHeightFraction = 0.85f
