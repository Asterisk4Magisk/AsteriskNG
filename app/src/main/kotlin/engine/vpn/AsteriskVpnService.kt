// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import app.R
import app.modes.ProxyAppListModeBlacklist
import app.modes.ProxyAppListModeGlobal
import app.modes.ProxyAppListModeWhitelist
import androidx.core.app.NotificationCompat
import features.boot.VpnResumeReceiver
import features.quicksettings.QuickSettingsTileRefreshReceiver
import engine.proxy.LocalProxyLoopbackAddress
import engine.hevtun.writeConfigFile
import engine.vpn.hevtun.HevTunRuntime
import features.logs.AndroidAppLogger
import features.proxy.server.list.ProxySelectionActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import system.getInstalledApplicationsCompat
import utils.toTrimmedNonEmptyDistinctList
import java.io.Closeable
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("VpnServicePolicy")
class AsteriskVpnService : VpnService() {
    private var tunFileDescriptor: ParcelFileDescriptor? = null
    @Volatile
    private var hevTunRuntime: HevTunRuntime? = null
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private val operationMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var foregroundStarted = false

    private var resumeWatchdog: Runnable? = null

    @Volatile
    private var running = false
    @Volatile
    private var session: Closeable? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reply = intent?.serviceReply()
        when (intent?.action) {
            AsteriskVpnServiceIntents.ACTION_STOP -> {
                if (!intent.acceptServiceCall()) {
                    stopSelfIfIdle(startId)
                    return START_NOT_STICKY
                }
                cancelResumeWatchdog()
                serviceScope.launch {
                    val result = runCatching {
                        operationMutex.withLock {
                            stopVpn()
                        }
                    }.onFailure { error ->
                        AndroidAppLogger.warn(LogTag, "Failed to stop VPN Service", error)
                    }
                    reply?.sendServiceResult(result)
                    stopSelfOnMain(startId)
                }
            }

            AsteriskVpnServiceIntents.ACTION_START -> {
                val config = intent.readVpnServiceStartConfig()
                if (config == null) {
                    reply?.sendServiceResult(
                        Result.failure(IllegalStateException(getString(R.string.error_vpn_start_config_missing))),
                    )
                    stopSelfIfIdle(startId)
                    return START_NOT_STICKY
                }
                if (!intent.acceptServiceCall()) {
                    stopSelfIfIdle(startId)
                    return START_NOT_STICKY
                }
                cancelResumeWatchdog()
                serviceScope.launch {
                    operationMutex.withLock {
                        val result = runCatching {
                            startVpn(config)
                            // A resumed start kept the service in the foreground until now;
                            // the system's VPN binding keeps the process alive from here on.
                            stopForegroundNotification()
                        }.onFailure { error ->
                            AndroidAppLogger.error(
                                LogTag,
                                "VPN start failed",
                                error,
                            )
                            stopVpn()
                            stopSelfOnMain(startId)
                        }
                        reply?.sendServiceResult(result)
                    }
                }
            }

            // The boot receiver and the system's always-on VPN start carry no configuration.
            AsteriskVpnServiceIntents.ACTION_RESUME,
            VpnService.SERVICE_INTERFACE,
            -> resumeVpn(startId)
        }
        return START_NOT_STICKY
    }

    /**
     * Handles a start that only names the service: the boot receiver's resume request and the
     * system's always-on VPN start.
     *
     * The service must already be a foreground service before the start continues: a
     * `startForegroundService()` caller has five seconds to reach `startForeground()`, and the
     * app process may only start this service while it runs in the foreground. The app state
     * and the configuration compiler belong to the app process, so the start is handed back to
     * [VpnResumeReceiver], which starts the tunnel exactly like a manual start; the
     * [ACTION_START][AsteriskVpnServiceIntents.ACTION_START] that follows removes the start-up
     * notification again. A start that never arrives is released by the watchdog.
     */
    private fun resumeVpn(startId: Int) {
        // Without consent the foreground-service type is not allowed and the tunnel would fail.
        if (VpnService.prepare(this) != null) {
            AndroidAppLogger.warn(LogTag, "Refused to resume VPN Service without VPN permission")
            stopSelfOnMain(startId)
            return
        }
        promoteToForeground()
        if (!foregroundStarted) {
            // The foreground-service type is not allowed for this app right now; a background
            // start would be killed by the system anyway, so fail cleanly.
            stopSelfOnMain(startId)
            return
        }
        if (running) {
            stopForegroundNotification()
            return
        }
        sendBroadcast(Intent(this, VpnResumeReceiver::class.java))
        cancelResumeWatchdog()
        val watchdog = Runnable {
            resumeWatchdog = null
            serviceScope.launch {
                operationMutex.withLock {
                    if (running) return@withLock
                    AndroidAppLogger.warn(LogTag, "Released the VPN Service because the resume was never completed")
                    stopVpn()
                    // stopSelf(id) leaves the service alone when a newer start arrived meanwhile.
                    stopSelfOnMain(startId)
                }
            }
        }
        resumeWatchdog = watchdog
        mainHandler.postDelayed(watchdog, ResumeWatchdogMillis)
    }

    private fun cancelResumeWatchdog() {
        resumeWatchdog?.let(mainHandler::removeCallbacks)
        resumeWatchdog = null
    }

    private fun promoteToForeground(): Boolean {
        if (foregroundStarted) return true
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(
                ForegroundChannelId,
                getString(R.string.settings_run_mode_vpn_service),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val notification = NotificationCompat.Builder(this, ForegroundChannelId)
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.quick_settings_tile_running))
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    ProxySelectionActivity.launchIntent(this),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    ForegroundNotificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
                )
            } else {
                startForeground(ForegroundNotificationId, notification)
            }
        }.onFailure { error ->
            AndroidAppLogger.error(LogTag, "Failed to promote VPN Service to the foreground", error)
        }.isSuccess
        if (promoted) foregroundStarted = true
        return promoted
    }

    private fun stopForegroundNotification() {
        if (!foregroundStarted) return
        foregroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        cancelResumeWatchdog()
        runCatching {
            stopVpn()
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to stop VPN Service while destroying service", error)
        }
        serviceJob.cancel()
        super.onDestroy()
    }

    override fun onRevoke() {
        runCatching {
            stopVpn()
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to stop VPN Service while revoking", error)
        }
        super.onRevoke()
    }

    /**
     * Stops a service that has nothing to keep it, after a request it refused. A running or
     * starting tunnel is left alone, and the resume watchdog keeps watching a resumed start.
     */
    private fun stopSelfIfIdle(startId: Int) {
        if (!running && !operationMutex.isLocked && resumeWatchdog == null) stopSelf(startId)
    }

    private fun stopSelfOnMain(startId: Int) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopSelf(startId)
        } else {
            mainHandler.post { stopSelf(startId) }
        }
    }

    private fun startVpn(config: VpnServiceStartConfig) {
        // Keep the foreground promotion from resumeVpn() while clearing a previous session.
        stopVpn(removeForeground = false)
        session = runCatching {
            VpnSession.open(this, config.localProxyOptions)
        }.getOrElse { error ->
            throw IllegalStateException(getString(R.string.error_vpn_session_unavailable), error)
        }
        tunFileDescriptor = establishTun(config)
        val tunFd = tunFileDescriptor?.fd ?: error(getString(R.string.error_vpn_tun_fd_unavailable))
        AndroidLibXrayLiteRuntime.start(
            context = this,
            config = config,
            tunFd = config.xrayTunFd(tunFd),
        )
        config.hevSocks5TunnelConfig?.let { hevConfig ->
            hevConfig.writeConfigFile(config.mtu, config.ipv4Address, config.ipv6Address)
            hevTunRuntime = HevTunRuntime().apply { start(hevConfig.configPath, tunFd) }
        }
        running = true
        val tun = if (config.hevSocks5TunnelConfig == null) "native" else "hev"
        AndroidAppLogger.info(LogTag, "VPN started | core=xray | tun=$tun")
    }

    private fun establishTun(config: VpnServiceStartConfig): ParcelFileDescriptor {
        val builder = Builder()
            .setSession(config.sessionName)
            .setMtu(config.mtu)
            .addAddress(config.ipv4Address, config.ipv4PrefixLength)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        if (config.enableIpv6 && config.ipv6Address != null) {
            builder
                .addAddress(config.ipv6Address, config.ipv6PrefixLength)
        }

        builder.addVpnDefaultRoutes(config)

        if (config.enableLocalDns) {
            config.dnsServers.forEach { dnsServer ->
                builder.addDnsServer(dnsServer)
            }
        }

        builder.applyApplicationPolicy(config)
        builder.applyAppendHttpProxy(config)
        if (config.allowBypass) builder.allowBypass()

        return builder.establish() ?: error(getString(R.string.error_vpn_tunnel_establish_failed))
    }

    private fun Builder.applyApplicationPolicy(config: VpnServiceStartConfig): Builder {
        val policy = config.applicationPolicy
        val selfPackageName = packageName
        when (policy.mode) {
            ProxyAppListModeWhitelist -> {
                val allowedCount = addAllowedApplications(policy.packageNames.filterNot { it.trim() == selfPackageName })
                if (allowedCount == 0) {
                    // An empty allowed list means "all apps" to Android, so use a full deny list instead.
                    addDisallowedApplications(installedPackageNames())
                }
            }

            ProxyAppListModeBlacklist -> {
                addDisallowedApplications(policy.packageNames + selfPackageName)
            }

            ProxyAppListModeGlobal -> {
                addDisallowedApplications(listOf(selfPackageName))
            }

            else -> Unit
        }
        return this
    }

    private fun Builder.applyAppendHttpProxy(config: VpnServiceStartConfig): Builder {
        if (config.appendHttpProxyOptions.enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setHttpProxy(ProxyInfo.buildDirectProxy(LocalProxyLoopbackAddress, config.appendHttpProxyOptions.port))
        }
        return this
    }

    private fun Builder.addAllowedApplications(packageNames: List<String>): Int {
        return packageNames.toTrimmedNonEmptyDistinctList().count { packageName ->
            addApplicationIfInstalled(packageName) {
                addAllowedApplication(packageName)
            }
        }
    }

    private fun Builder.addDisallowedApplications(packageNames: List<String>): Int {
        return packageNames.toTrimmedNonEmptyDistinctList().count { packageName ->
            addApplicationIfInstalled(packageName) {
                addDisallowedApplication(packageName)
            }
        }
    }

    private fun addApplicationIfInstalled(packageName: String, addApplication: () -> Unit): Boolean {
        return runCatching {
            addApplication()
        }.fold(
            onSuccess = { true },
            onFailure = { error ->
                if (error is PackageManager.NameNotFoundException) {
                    false
                } else {
                    throw error
                }
            },
        )
    }

    private fun installedPackageNames(): List<String> {
        return packageManager.getInstalledApplicationsCompat()
            .map { applicationInfo -> applicationInfo.packageName }
            .distinct()
    }

    private fun stopVpn(removeForeground: Boolean = true) {
        // The session is acquired before native startup, including starts that fail partway.
        val runtimesStopped = session == null || stopNativeRuntimesBounded()
        hevTunRuntime = null
        val tunClosed = runCatching {
            tunFileDescriptor?.close()
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to close VPN TUN file descriptor", error)
        }.isSuccess
        tunFileDescriptor = null
        val wasRunning = running
        running = false
        val sessionClosed = runCatching {
            session?.close()
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to close the VPN session", error)
        }.isSuccess
        session = null
        if (wasRunning) QuickSettingsTileRefreshReceiver.notifyVpnSessionEnded(this)
        if (removeForeground) stopForegroundNotification()
        if (wasRunning && runtimesStopped && tunClosed && sessionClosed) {
            AndroidAppLogger.info(LogTag, "VPN stopped")
        }
    }

    private fun stopNativeRuntimesBounded(): Boolean {
        val failed = AtomicBoolean()
        val tasks = buildList {
            hevTunRuntime?.let { runtime -> add("Hev TUN" to { runtime.stop() }) }
            add("AndroidLibXrayLite" to { if (!AndroidLibXrayLiteRuntime.stop()) failed.set(true) })
        }
        val completion = CountDownLatch(tasks.size)
        val threads = tasks.map { [name, action] ->
            Thread({
                runCatching {
                    action()
                }.onFailure { error ->
                    failed.set(true)
                    AndroidAppLogger.warn(LogTag, "VPN runtime stop failed | runtime=$name", error)
                }.also {
                    completion.countDown()
                }
            }, "$LogTag-$name").apply {
                isDaemon = true
            }.also { thread ->
                thread.start()
            }
        }

        if (!completion.await(RuntimeShutdownTimeoutMillis, TimeUnit.MILLISECONDS)) {
            threads.filter(Thread::isAlive).forEach { thread ->
                thread.interrupt()
                AndroidAppLogger.warn(
                    LogTag,
                    "Timed out stopping VPN runtime after ${RuntimeShutdownTimeoutMillis}ms: ${thread.name}",
                )
            }
            return false
        }
        return !failed.get()
    }

    companion object {
        private const val LogTag = "AsteriskVpnService"
        private const val RuntimeShutdownTimeoutMillis = 1_000L
        private const val ForegroundChannelId = "vpn-service"
        private const val ForegroundNotificationId = 4

        /** Covers launching the service process; the request itself may then run as long as it needs. */
        private const val AcceptTimeoutMillis = 10_000L
        private const val ResumeWatchdogMillis = 60_000L

        internal suspend fun start(context: Context, config: VpnServiceStartConfig) {
            awaitServiceCall(context, AsteriskVpnServiceIntents.startIntent(context, config), AcceptTimeoutMillis) {
                Result.failure(IllegalStateException("VPN Service process exited while starting the tunnel"))
            }
        }

        // The tunnel cannot outlive the process that holds it, so its death completes a stop.
        internal suspend fun stop(context: Context) {
            try {
                awaitServiceCall(context, AsteriskVpnServiceIntents.stopIntent(context), AcceptTimeoutMillis) {
                    Result.success(Unit)
                }
            } catch (error: Throwable) {
                // A service that died before it could answer took the tunnel with it.
                if (error is CancellationException || isRunning(context)) throw error
            }
        }

        internal fun isRunning(context: Context): Boolean = VpnSession.isRunning(context)

        /** Must match `android:process` of this service in the manifest. */
        internal const val ServiceProcessSuffix = ":service"

        /**
         * Whether [application] runs in the `:service` process, which hosts the VPN Service with its
         * core and the traffic statistics service, and nothing that decides.
         */
        internal fun isServiceProcess(application: Application): Boolean {
            return currentProcessName(application) == application.packageName + ServiceProcessSuffix
        }

        private fun currentProcessName(application: Application): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()?.takeIf(String::isNotEmpty)?.let { return it }
            }
            // argv is NUL separated; its first entry is the process name.
            runCatching { File("/proc/self/cmdline").readBytes() }.getOrNull()
                ?.toString(Charsets.UTF_8)
                ?.substringBefore('\u0000')
                ?.takeIf(String::isNotEmpty)
                ?.let { return it }
            AndroidAppLogger.platformWarn(LogTag, "Unable to resolve the process name; assuming the app process")
            return application.packageName
        }
    }
}
