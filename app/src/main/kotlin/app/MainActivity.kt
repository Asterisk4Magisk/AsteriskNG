// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.modes.RunModeVpnService
import com.journeyapps.barcodescanner.ScanContract
import data.AndroidAppStateStore
import data.AppSettingsPreferences
import engine.proxy.ProxyErrorBus
import engine.vpn.AndroidVpnPermissionRequester
import features.boot.BootAutoConnect
import features.qr.AndroidQrCodeScanRequester
import features.settings.locale.localizedAppContext
import features.subscription.isSubscriptionInstallConfigUri
import features.subscription.runtime.AndroidSubscriptionFetcher
import features.subscription.toSubscriptionInstallConfigOrNull
import features.subscription.usecase.SubscriptionInstallConfigUseCase
import features.subscription.usecase.subscriptionInstallMessage
import features.widget.ProxyWidgetContract
import features.widget.ProxyWidgetErrorStore
import kotlinx.coroutines.launch
import system.AndroidDocumentLauncher
import system.AndroidLauncherIcon
import system.setRecentTasksHidden
import ui.feedback.AndroidToastTipNotifier
import system.currentSystemUiSnapshot

class MainActivity : ComponentActivity() {
    private var pendingAutoConnect = false

    private val vpnPermissionRequester = AndroidVpnPermissionRequester {
        appString(R.string.error_vpn_permission_launcher_missing)
    }

    private val qrCodeScanRequester = AndroidQrCodeScanRequester(
        hasCameraPermission = {
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        },
        permissionDeniedMessage = {
            appString(R.string.error_qr_camera_permission_denied)
        },
        missingLauncherMessage = {
            appString(R.string.error_qr_scan_launcher_missing)
        },
    )

    private val resourceFilePicker = AndroidDocumentLauncher<Array<String>>(
        missingLauncherMessage = {
            appString(R.string.error_resource_file_picker_missing)
        },
    )

    private val logFileCreator = AndroidDocumentLauncher<String>(
        missingLauncherMessage = {
            appString(R.string.error_log_export_launcher_missing)
        },
    )
    private val tipNotifier by lazy { AndroidToastTipNotifier(this) }

    private val subscriptionInstallConfigUseCase by lazy {
        SubscriptionInstallConfigUseCase(
            stateStore = AndroidAppStateStore.get(this),
            subscriptionFetcher = AndroidSubscriptionFetcher(this),
            duplicateNameTemplate = appString(R.string.subscription_group_name_duplicate),
        )
    }

    private val startupPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {}

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        vpnPermissionRequester.complete(result.resultCode == RESULT_OK)
    }

    private val qrCodePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        qrCodeScanRequester.completeCameraPermission(granted)
    }

    private val qrCodeScanLauncher = registerForActivityResult(ScanContract()) { result ->
        qrCodeScanRequester.completeScan(result.contents)
    }

    private val resourceFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        resourceFilePicker.complete(uri)
    }

    private val logFileCreatorLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        logFileCreator.complete(uri)
    }

    private fun appString(@StringRes id: Int, vararg args: Any): String {
        val languageMode = (application as AsteriskApplication).stateStore.state.value.languageMode
        return applicationContext.localizedAppContext(languageMode).getString(id, *args)
    }

    override fun attachBaseContext(newBase: Context) {
        val settings = AppSettingsPreferences(newBase).load()
        super.attachBaseContext(
            newBase.localizedAppContext(settings.languageMode, settings.colorMode),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeRecentTasksVisibility()
        observeScreenshotProtection()
        observeLauncherIconVisibility()
        vpnPermissionRequester.registerLauncher { intent ->
            vpnPermissionLauncher.launch(intent)
        }
        qrCodeScanRequester.registerPermissionLauncher { permission ->
            qrCodePermissionLauncher.launch(permission)
        }
        qrCodeScanRequester.registerScanLauncher { options ->
            qrCodeScanLauncher.launch(options)
        }
        resourceFilePicker.registerLauncher { mimeTypes ->
            resourceFilePickerLauncher.launch(mimeTypes)
        }
        logFileCreator.registerLauncher { fileName ->
            logFileCreatorLauncher.launch(fileName)
        }
        showAppContent()
        handleWidgetErrorIntent(intent)
        requestStartupPermissions()
        if (savedInstanceState == null) {
            readAutoConnectRequest(intent)
            handleExternalIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!pendingAutoConnect) return
        pendingAutoConnect = false
        lifecycleScope.launch {
            val notifier = AndroidToastTipNotifier(application)
            BootAutoConnect.connect(applicationContext, vpnPermissionRequester::request)
                .onSuccess { running ->
                    if (running) notifier.show(appString(R.string.proxy_server_list_service_started))
                }
                .onFailure { error ->
                    notifier.showStartFailure(error, RunModeVpnService)
                }
        }
    }

    /**
     * The auto connect notification lands here when the VPN consent is missing: the activity is
     * the only place that may show the system consent dialog, so the request is completed after
     * the user answers it. A launch from recents or a restored activity replays the original
     * intent, so only a fresh delivery counts as a request.
     */
    private fun readAutoConnectRequest(intent: Intent?) {
        if (intent?.action != BootAutoConnect.ActionConnectAfterConsent) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.action = null
        pendingAutoConnect = true
    }

    private fun observeRecentTasksVisibility() {
        applyAppStateWhileStarted(AppState::hideRecentTasks) { value -> setRecentTasksHidden(value) }
    }

    private fun observeLauncherIconVisibility() {
        applyAppStateWhileStarted(AppState::hideLauncherIcon) { hidden ->
            AndroidLauncherIcon.setHidden(applicationContext, hidden)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetErrorIntent(intent)
        handleExternalIntent(intent)
        readAutoConnectRequest(intent)
    }

    override fun onDestroy() {
        vpnPermissionRequester.complete(false)
        vpnPermissionRequester.registerLauncher(null)
        qrCodeScanRequester.completeCameraPermission(false)
        qrCodeScanRequester.completeScan(null)
        qrCodeScanRequester.registerPermissionLauncher(null)
        qrCodeScanRequester.registerScanLauncher(null)
        resourceFilePicker.registerLauncher(null)
        logFileCreator.registerLauncher(null)
        super.onDestroy()
    }

    private fun requestStartupPermissions() {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
                add(Manifest.permission.ACCESS_LOCAL_NETWORK)
            }
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (permissions.isNotEmpty()) {
            startupPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun showAppContent() {
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars =
            !applicationContext.currentSystemUiSnapshot().isDark
        setContent {
            val composeView = LocalView.current
            SideEffect {
                // Compose handles IME insets; let Android resize instead of panning native editors.
                composeView.isScrollContainer = true
            }
            App(
                padding = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues(),
                qrCodeScanner = qrCodeScanRequester::scan,
                resourceFilePicker = { resourceFilePicker.request(arrayOf("*/*")) },
                logFileCreator = logFileCreator::request,
                requestVpnPermission = vpnPermissionRequester::request,
            )
        }
    }

    /**
     * The widget error badge opens the app with the last failure. [ProxyErrorBus] is in-memory,
     * so the explanation persisted by the widget is loaded back into it and the regular technical
     * details dialog takes over.
     */
    private fun handleWidgetErrorIntent(intent: Intent?) {
        if (intent?.action != ProxyWidgetContract.ActionShowWidgetError) return
        intent.action = null
        ProxyWidgetErrorStore.load(applicationContext)?.let(ProxyErrorBus::publish)
    }

    private fun handleExternalIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.isSubscriptionInstallConfigUri()) return
        val config = intent.toSubscriptionInstallConfigOrNull()
        if (config == null) {
            (application as AsteriskApplication).appScope.launch {
                tipNotifier.show(appString(R.string.subscription_install_config_invalid))
            }
            return
        }
        (application as AsteriskApplication).appScope.launch {
            runCatching {
                subscriptionInstallConfigUseCase.install(config)
            }.onSuccess { result ->
                tipNotifier.show(
                    subscriptionInstallMessage(
                        result = result,
                        existingUrlTemplate = appString(R.string.subscription_install_existing_url),
                        successTemplate = appString(R.string.proxy_server_list_subscription_update_result),
                        failedTemplate = appString(R.string.proxy_server_list_subscription_update_result_with_failed),
                        skippedInsecureTemplate = appString(R.string.proxy_server_list_skipped_insecure),
                    ),
                )
            }.onFailure { error ->
                tipNotifier.showError(error, appString(R.string.subscription_install_config_failed))
            }
        }
    }
}
