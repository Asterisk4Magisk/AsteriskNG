// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.modes.isRootRunMode
import engine.network.isPort
import engine.xray.XrayStatsApiConfig
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver

/**
 * Owns one traffic sampling session. Lifecycle methods are called on the service
 * main thread; workers can publish notification changes only through their session.
 */
internal class TrafficStatsMonitor(
    private val scope: CoroutineScope,
    private val lifecycleDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private var session: Session? = null
    private var job: Job? = null

    val isActive: Boolean
        get() = job?.isActive == true

    fun start(block: suspend Session.() -> Unit) {
        cancel()
        val next = Session()
        session = next
        job = scope.launch { next.block() }
    }

    fun cancel() {
        session = null
        job?.cancel()
        job = null
    }

    inner class Session internal constructor() {
        suspend fun publish(action: () -> Unit) {
            withContext(lifecycleDispatcher) {
                currentCoroutineContext().ensureActive()
                if (session === this@Session) action()
            }
        }
    }
}

/**
 * Reports screen on/off changes so traffic stats services can pause sampling while the
 * screen is off. Registration and callbacks run on the service main thread.
 */
internal class ScreenInteractiveObserver(
    private val context: Context,
    private val onChange: (interactive: Boolean) -> Unit,
) {
    private var registered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> onChange(true)
                Intent.ACTION_SCREEN_OFF -> onChange(false)
            }
        }
    }

    val isInteractive: Boolean
        get() = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true

    fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
    }

    fun unregister() {
        if (!registered) return
        context.unregisterReceiver(receiver)
        registered = false
    }
}

internal fun tryStartTrafficStatsService(
    start: () -> Unit,
    onFailure: (Exception) -> Unit,
): Boolean {
    return try {
        start()
        true
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        onFailure(error)
        false
    }
}

/**
 * Serializes start and stop requests for a traffic stats foreground service, which runs in the
 * `:service` process.
 *
 * After startForegroundService(), the service must call startForeground() before it is stopped;
 * a stopService() issued earlier makes the system crash the service process with
 * ForegroundServiceDidNotStartInTimeException. Each start request therefore carries an
 * acknowledgement that the service sends once it is in the foreground, and a stop requested
 * while a start is unacknowledged waits for it. A start whose acknowledgement never comes,
 * because the service process died, stops counting after [StartAcknowledgementTimeoutMillis].
 */
internal class TrafficStatsServiceRequests {
    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingStarts = mutableSetOf<Any>()
    private var deferredStop: (() -> Unit)? = null
    private var stopped = false

    fun start(requestStart: (acknowledgement: ResultReceiver) -> Boolean) {
        synchronized(lock) {
            deferredStop = null
            stopped = false
            val token = Any()
            val acknowledgement = object : ResultReceiver(null) {
                override fun onReceiveResult(resultCode: Int, resultData: Bundle?) = acknowledge(token)
            }
            if (!requestStart(acknowledgement)) return
            pendingStarts += token
            mainHandler.postDelayed({ acknowledge(token) }, StartAcknowledgementTimeoutMillis)
        }
    }

    /**
     * Returns false, without stopping, when this process requested no start since its last stop:
     * status reads stop the service on every stopped result. The first stop in a process always
     * runs, since the service outlives the process that started it.
     */
    fun stop(stopService: () -> Unit): Boolean {
        synchronized(lock) {
            if (stopped) return false
            stopped = true
            if (pendingStarts.isEmpty()) stopService() else deferredStop = stopService
        }
        return true
    }

    private fun acknowledge(token: Any) {
        val stop = synchronized(lock) {
            if (!pendingStarts.remove(token) || pendingStarts.isNotEmpty()) return
            deferredStop.also { deferredStop = null }
        }
        stop?.invoke()
    }
}

internal fun Intent.putTrafficStatsStartAcknowledgement(acknowledgement: ResultReceiver): Intent {
    return putExtra(ExtraStartAcknowledgement, acknowledgement)
}

/** Sent by the service for each start request once it reached startForeground(). */
internal fun Intent.acknowledgeTrafficStatsStart() {
    @Suppress("DEPRECATION")
    getParcelableExtra<ResultReceiver>(ExtraStartAcknowledgement)?.send(0, null)
}

private const val ExtraStartAcknowledgement = "start_acknowledgement"
private const val StartAcknowledgementTimeoutMillis = 15_000L

internal data class ProxyTrafficStatsRuntime(
    val apiConfig: XrayStatsApiConfig,
    val serverName: String,
)

internal object ProxyTrafficStatsRuntimeStore {
    fun read(context: Context, runMode: Int): ProxyTrafficStatsRuntime? {
        val preferences = context.preferences(root = runMode.isRootRunMode())
        val apiConfig = XrayStatsApiConfig.fromEndpoint(
            socketPath = preferences.getString(KeySocketPath, null),
            port = preferences.getInt(KeyPort, 0),
            apiTag = preferences.getString(KeyApiTag, null),
        ) ?: return null
        return ProxyTrafficStatsRuntime(
            apiConfig = apiConfig,
            serverName = preferences.getString(KeyServerName, "").orEmpty(),
        )
    }

    fun readRootPort(context: Context): Int? =
        context.preferences(root = true).getInt(KeyPort, 0).takeIf(Int::isPort)

    fun writeRootPort(context: Context, port: Int) {
        context.preferences(root = true).edit {
            putInt(KeyPort, port)
        }
    }

    /** Emits the stored stats API port now and whenever it changes. */
    fun observeRootPort(context: Context): Flow<Int?> = callbackFlow {
        val preferences = context.preferences(root = true)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KeyPort) trySend(readRootPort(context))
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(readRootPort(context))
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun write(
        context: Context,
        runtime: ProxyTrafficStatsRuntime,
    ) {
        val apiConfig = runtime.apiConfig
        context.preferences(root = apiConfig.port != null).edit {
            apiConfig.socketPath?.let { putString(KeySocketPath, it) }
            apiConfig.port?.let { putInt(KeyPort, it) }
            putString(KeyServerName, runtime.serverName)
            putString(KeyApiTag, apiConfig.apiTag)
        }
    }

    private fun Context.preferences(root: Boolean) = applicationContext.getSharedPreferences(
        if (root) RootPreferencesName else VpnPreferencesName,
        Context.MODE_PRIVATE,
    )
}

private const val RootPreferencesName = "proxy_traffic_stats"
private const val VpnPreferencesName = "vpn_proxy_traffic_stats"
private const val KeySocketPath = "socket_path"
private const val KeyPort = "port"
private const val KeyServerName = "server_name"
private const val KeyApiTag = "api_tag"
