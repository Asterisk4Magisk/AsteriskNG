// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.effects.EnhancementModuleUpgradeChecker
import app.effects.ProxyStatusSynchronizer
import app.effects.ResourceFileSynchronizer
import data.backup.AppBackupUseCase
import engine.proxy.ProxyServiceUseCase
import engine.proxy.VpnPermissionRequester
import engine.proxy.latency.AndroidProxyLatencyTester
import features.enhancement.AndroidEnhancementModuleBackend
import features.enhancement.EnhancementModuleCoordinator
import features.logs.AndroidAccessLogRepository
import features.logs.AndroidCoreLogRepository
import features.logs.AndroidLogcatRepository
import features.proxy.server.usecase.ProxyServerImportFileUseCase
import features.resources.ResourceFileUseCase
import features.settings.locale.ProvideAppLanguage
import features.settings.usecase.ApplyServiceControlUseCase
import features.settings.usecase.SwitchRunModeUseCase
import system.AndroidPackageProvider
import system.AndroidRootShellGateway
import system.AndroidUserSpaceProvider
import system.currentSystemUiSnapshot
import ui.AppTheme
import ui.feedback.AndroidToastTipNotifier
import ui.keyColorFor
import ui.layout.PageNotice

@Composable
fun App(
    padding: PaddingValues = PaddingValues(0.dp),
    qrCodeScanner: suspend () -> String?,
    resourceFilePicker: suspend () -> Uri?,
    logFileCreator: suspend (String) -> Uri?,
    requestVpnPermission: VpnPermissionRequester,
) {
    val appContext = LocalContext.current.applicationContext
    val systemUiSnapshot = appContext.currentSystemUiSnapshot()
    val application = appContext as AsteriskApplication
    val appScope = application.appScope
    val stateStore = application.stateStore
    val rootAccess = remember { AndroidRootShellGateway() }
    val userSpaces = remember(appContext, rootAccess) {
        AndroidUserSpaceProvider(
            context = appContext,
            rootAccess = rootAccess,
        )
    }
    val packageCatalog = remember(appContext, rootAccess) {
        AndroidPackageProvider(
            context = appContext,
            rootAccess = rootAccess,
        )
    }
    val resourceFileUseCase = remember(appContext, resourceFilePicker, rootAccess, stateStore) {
        ResourceFileUseCase(
            context = appContext,
            resourceFilePicker = resourceFilePicker,
            currentRunMode = { stateStore.state.value.runMode },
            rootShell = rootAccess,
        )
    }
    val resourceFileUpdateCoordinator = application.resourceFileUpdateCoordinator
    val appBackupUseCase = remember(appContext, resourceFilePicker, logFileCreator) {
        AppBackupUseCase(
            context = appContext,
            filePicker = resourceFilePicker,
            fileCreator = logFileCreator,
        )
    }
    val subscriptionFetcher = application.subscriptionFetcher
    val qrScanner = remember(qrCodeScanner) { qrCodeScanner }
    val proxyServerImportFileUseCase = remember(appContext, resourceFilePicker) {
        ProxyServerImportFileUseCase(
            context = appContext,
            filePicker = resourceFilePicker,
        )
    }
    val proxyLatencyTester = remember(appContext) {
        AndroidProxyLatencyTester(appContext)
    }
    val proxyEngine = application.proxyEngine
    val enhancementModuleCoordinator = remember(appContext) {
        EnhancementModuleCoordinator { AndroidEnhancementModuleBackend(appContext) }
    }
    val rootBootScriptUseCase = application.rootBootScriptUseCase
    val switchRunModeUseCase = remember(proxyEngine, rootAccess, rootBootScriptUseCase) {
        SwitchRunModeUseCase(
            context = appContext,
            proxyEngine = proxyEngine,
            rootAccess = rootAccess,
            rootBootScriptUseCase = rootBootScriptUseCase,
        )
    }
    val proxyServiceUseCase = remember(proxyEngine, requestVpnPermission) {
        ProxyServiceUseCase(proxyEngine, requestVpnPermission)
    }
    val applyServiceControlUseCase = remember(proxyEngine) {
        ApplyServiceControlUseCase(proxyEngine)
    }
    val tipNotifier = remember(appContext) { AndroidToastTipNotifier(appContext) }
    val services = remember(
        appScope,
        proxyEngine,
        requestVpnPermission,
        rootAccess,
        userSpaces,
        packageCatalog,
        resourceFileUseCase,
        resourceFileUpdateCoordinator,
        appBackupUseCase,
        subscriptionFetcher,
        qrScanner,
        proxyServerImportFileUseCase,
        proxyLatencyTester,
        proxyServiceUseCase,
        switchRunModeUseCase,
        applyServiceControlUseCase,
        rootBootScriptUseCase,
        enhancementModuleCoordinator,
        tipNotifier,
        logFileCreator,
    ) {
        AppServices(
            appScope = appScope,
            proxyEngine = proxyEngine,
            requestVpnPermission = requestVpnPermission,
            userSpaces = userSpaces,
            packageCatalog = packageCatalog,
            resourceFileUseCase = resourceFileUseCase,
            resourceFileUpdateCoordinator = resourceFileUpdateCoordinator,
            appBackupUseCase = appBackupUseCase,
            subscriptionFetcher = subscriptionFetcher,
            qrScanner = qrScanner,
            proxyServerImportFileUseCase = proxyServerImportFileUseCase,
            proxyLatencyTester = proxyLatencyTester,
            proxyServiceUseCase = proxyServiceUseCase,
            switchRunModeUseCase = switchRunModeUseCase,
            applyServiceControlUseCase = applyServiceControlUseCase,
            rootBootScriptUseCase = rootBootScriptUseCase,
            hasRootAccess = rootAccess::hasRootAccess,
            enhancementModuleCoordinator = enhancementModuleCoordinator,
            tipNotifier = tipNotifier,
            logFileCreator = logFileCreator,
            coreLogRepository = AndroidCoreLogRepository,
            accessLogRepository = AndroidAccessLogRepository,
            logcatRepository = AndroidLogcatRepository,
        )
    }
    val chromeState by stateStore.collectAppChromeState()
    val updateAppState: ((AppState) -> AppState) -> Unit = remember(stateStore) {
        { transform -> stateStore.update(transform) }
    }
    val keyColor = keyColorFor(chromeState.seedIndex)
    if (stateStore.loadFailed) {
        AppTheme(colorMode = chromeState.colorMode, keyColor = keyColor, systemDark = systemUiSnapshot.isDark) {
            PageNotice(stringResource(R.string.state_read_error), padding)
        }
        return
    }
    LaunchedEffect(stateStore) {
        stateStore.saveFailures.collect { tipNotifier.show(appContext.getString(R.string.state_save_error)) }
    }
    ProxyStatusSynchronizer(
        stateStore = stateStore,
        proxyEngine = proxyEngine,
        updateAppState = updateAppState,
    )
    ResourceFileSynchronizer(
        resourceFileUseCase = resourceFileUseCase,
        stateStore = stateStore,
    )

    EnhancementModuleUpgradeChecker(stateStore, enhancementModuleCoordinator)

    ProvideAppLanguage(
        languageMode = chromeState.languageMode,
        systemLocale = systemUiSnapshot.locale,
    ) {
        AppTheme(
            colorMode = chromeState.colorMode,
            keyColor = keyColor,
            systemDark = systemUiSnapshot.isDark,
        ) {
            CompositionLocalProvider(
                LocalAppStateStore provides stateStore,
                LocalAppChromeState provides chromeState,
                LocalUpdateAppState provides updateAppState,
                LocalAppServices provides services,
            ) {
                AppContent(padding = padding)
            }
        }
    }
}
