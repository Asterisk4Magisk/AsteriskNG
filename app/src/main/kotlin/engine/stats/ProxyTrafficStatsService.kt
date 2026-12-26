// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.R
import engine.xray.XrayStatsApiConfig
import features.logs.AndroidAppLogger
import features.proxy.server.list.ProxySelectionActivity
import features.quicksettings.RootQuickSettingsOperationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.milliseconds
import utils.toReadableBytes

class ProxyTrafficStatsService : Service() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private val speedIcon by lazy { TrafficSpeedNotificationIcon(resources.displayMetrics.density) }
    private val stopProxyIntent by lazy { RootQuickSettingsOperationService.stopFromNotificationIntent(this) }
    private val contentIntent by lazy {
        PendingIntent.getActivity(
            this,
            0,
            ProxySelectionActivity.launchIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val monitor = TrafficStatsMonitor(serviceScope)
    private var activeRuntime: ProxyTrafficStatsRuntime? = null
    private var accumulator = XrayTrafficSessionAccumulator()
    private var foregroundStarted = false
    private var latestStartId = 0
    private val screenObserver = ScreenInteractiveObserver(this, ::onScreenInteractiveChanged)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        latestStartId = startId
        if (intent?.action == ActionStop) {
            stopStats()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val runtime = if (intent?.action == ActionStart) {
            // Every startForegroundService() request must reach startForeground() before the
            // service may stop, including requests superseded by a later stop request.
            val requested = intent.readRuntime()
            if (!foregroundStarted && !startForegroundNotification(requested?.serverName.orEmpty(), startId)) {
                intent.acknowledgeTrafficStatsStart()
                return START_NOT_STICKY
            }
            // The app process waits for this before it may stop the service.
            intent.acknowledgeTrafficStatsStart()
            requested
        } else {
            // The runtime comes from the app process only: a sticky restart in the `:service`
            // process cannot rebuild it, so the app process starts the service again instead.
            intent?.readRuntime()
        }
        if (runtime == null) {
            stopStats()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (runtime == activeRuntime && (monitor.isActive || !screenObserver.isInteractive)) {
            return START_NOT_STICKY
        }
        if (runtime != activeRuntime) {
            accumulator = XrayTrafficSessionAccumulator()
        }
        activeRuntime = runtime
        startStats(runtime, startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopStats()
        serviceJob.cancel()
        super.onDestroy()
    }

    private fun startStats(runtime: ProxyTrafficStatsRuntime, startId: Int): Boolean {
        monitor.cancel()
        if (!startForegroundNotification(runtime.serverName, startId)) return false
        screenObserver.register()
        if (screenObserver.isInteractive) startSampling(runtime)
        return true
    }

    // Sampling pauses while the screen is off; Xray keeps counting, so totals stay exact.
    private fun onScreenInteractiveChanged(interactive: Boolean) {
        val runtime = activeRuntime ?: return
        if (!interactive) {
            monitor.cancel()
            notificationManager.notify(
                NotificationId,
                buildNotification(runtime.serverName, accumulator.recordWithoutSpeed()),
            )
        } else if (!monitor.isActive) {
            startSampling(runtime)
        }
    }

    private fun startSampling(runtime: ProxyTrafficStatsRuntime) {
        val sessionAccumulator = accumulator
        monitor.start {
            var lastPollAt = SystemClock.elapsedRealtime()
            var failures = 0
            var failureLogged = false
            // The first query returns bytes counted before sampling (re)started, e.g. while the
            // screen was off; they belong to the total, not to the current speed.
            var catchUp = true
            XrayStatsClient(runtime.apiConfig).use { client ->
                while (currentCoroutineContext().isActive) {
                    delay(PollIntervalMillis.milliseconds)
                    val now = SystemClock.elapsedRealtime()
                    val elapsedMillis = now - lastPollAt
                    lastPollAt = now
                    try {
                        val delta = client.queryInboundTraffic(reset = true)
                        currentCoroutineContext().ensureActive()
                        failures = 0
                        val sampleCatchUp = catchUp
                        catchUp = false
                        publish {
                            notificationManager.notify(
                                NotificationId,
                                buildNotification(
                                    serverName = runtime.serverName,
                                    sample = if (sampleCatchUp) {
                                        sessionAccumulator.recordWithoutSpeed(delta)
                                    } else {
                                        sessionAccumulator.record(delta, elapsedMillis)
                                    },
                                ),
                            )
                        }
                        failureLogged = false
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        currentCoroutineContext().ensureActive()
                        failures += 1
                        if (!failureLogged) {
                            failureLogged = true
                            AndroidAppLogger.warn(LogTag, "Traffic stats update failed", error)
                        }
                        if (failures >= MaxConsecutiveFailures) {
                            AndroidAppLogger.warn(LogTag, "Traffic stats notification stopped | failures=$failures")
                            publish {
                                stopStats()
                                // A newer start request keeps the service alive and is still
                                // required to reach startForeground().
                                stopSelf(latestStartId)
                            }
                            return@start
                        }
                    }
                }
            }
        }
    }

    private fun stopStats() {
        screenObserver.unregister()
        monitor.cancel()
        activeRuntime = null
        accumulator = XrayTrafficSessionAccumulator()
        val _ = runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        foregroundStarted = false
        notificationManager.cancel(NotificationId)
    }

    private fun startForegroundNotification(serverName: String, startId: Int): Boolean {
        return tryStartTrafficStatsService(
            start = {
                startForegroundCompat(buildNotification(serverName, EmptyTrafficSample))
                foregroundStarted = true
            },
            onFailure = { error ->
                AndroidAppLogger.warn(LogTag, "Failed to start traffic stats foreground service", error)
                stopStats()
                stopSelf(startId)
            },
        )
    }

    private fun buildNotification(
        serverName: String,
        sample: XrayTrafficSessionSample,
    ): Notification {
        val speedText = getString(
            R.string.proxy_traffic_stats_notification_speed,
            "${sample.speedBytesPerSecond.uplink.toReadableBytes(keepTrailingZero = true)}/s",
            "${sample.speedBytesPerSecond.downlink.toReadableBytes(keepTrailingZero = true)}/s",
        )
        val totalText = getString(
            R.string.proxy_traffic_stats_notification_total,
            sample.totalBytes.uplink.toReadableBytes(keepTrailingZero = true),
            sample.totalBytes.downlink.toReadableBytes(keepTrailingZero = true),
        )
        return notificationBuilder()
            .setSmallIcon(speedIcon.create(sample.speedBytesPerSecond.let { it.uplink + it.downlink }))
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .setContentTitle(serverName.ifBlank { getString(R.string.app_name) })
            .setContentText(speedText)
            .setStyle(Notification.BigTextStyle().bigText("$speedText\n$totalText"))
            .setContentIntent(contentIntent)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_qs_proxy),
                    getString(R.string.proxy_server_list_stop_proxy),
                    stopProxyIntent,
                ).build(),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
    }

    private fun notificationBuilder(): Notification.Builder {
        return Notification.Builder(this, ChannelId)
    }

    private fun createNotificationChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                ChannelId,
                getString(R.string.proxy_traffic_stats_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationId, notification)
        }
    }

    private fun Intent.readRuntime(): ProxyTrafficStatsRuntime? {
        val apiConfig = XrayStatsApiConfig.fromEndpoint(
            socketPath = getStringExtra(ExtraSocketPath),
            port = getIntExtra(ExtraPort, 0),
            apiTag = getStringExtra(ExtraApiTag),
        ) ?: return null
        return ProxyTrafficStatsRuntime(
            apiConfig = apiConfig,
            serverName = getStringExtra(ExtraServerName).orEmpty(),
        )
    }

    companion object {
        private val requests = TrafficStatsServiceRequests()

        internal fun reconcile(context: Context, runtime: ProxyTrafficStatsRuntime?) {
            if (runtime == null) {
                stop(context)
            } else {
                start(context, runtime)
            }
        }

        internal fun start(
            context: Context,
            runtime: ProxyTrafficStatsRuntime,
        ) {
            val appContext = context.applicationContext
            ProxyTrafficStatsRuntimeStore.write(appContext, runtime)
            requests.start { acknowledgement ->
                tryStartTrafficStatsService(
                    start = {
                        ContextCompat.startForegroundService(
                            appContext,
                            Intent(appContext, ProxyTrafficStatsService::class.java)
                                .setAction(ActionStart)
                                .apply {
                                     runtime.apiConfig.socketPath?.let { putExtra(ExtraSocketPath, it) }
                                     runtime.apiConfig.port?.let { putExtra(ExtraPort, it) }
                                }
                                .putExtra(ExtraServerName, runtime.serverName)
                                 .putExtra(ExtraApiTag, runtime.apiConfig.apiTag)
                                .putTrafficStatsStartAcknowledgement(acknowledgement),
                        )
                    },
                    onFailure = { error ->
                        AndroidAppLogger.warn(LogTag, "Failed to request traffic stats foreground service start", error)
                    },
                )
            }
        }

        internal fun stop(context: Context) {
            val appContext = context.applicationContext
            requests.stop {
                appContext.stopService(Intent(appContext, ProxyTrafficStatsService::class.java))
            }
        }
    }
}

private const val LogTag = "ProxyTrafficStats"
private const val ActionStart = "app.action.START_PROXY_TRAFFIC_STATS"
private const val ActionStop = "app.action.STOP_PROXY_TRAFFIC_STATS"
private const val ExtraSocketPath = "socket_path"
private const val ExtraPort = "port"
private const val ExtraServerName = "server_name"
private const val ExtraApiTag = "api_tag"
private const val ChannelId = "proxy_traffic_stats"
private const val NotificationId = 3001
private const val PollIntervalMillis = 1_000L
private const val MaxConsecutiveFailures = 5
private val EmptyTrafficSample = XrayTrafficSessionSample(
    speedBytesPerSecond = XrayTrafficBytes(),
    totalBytes = XrayTrafficBytes(),
)
