// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.AsteriskApplication
import app.MainActivity
import app.R
import app.activeProxyServerName
import data.AndroidAppStateStore
import features.logs.AndroidAppLogger
import features.proxy.toggle.readLiveProxyRunning
import features.settings.locale.localizedAppContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

/** Crossing between the launcher widget and the app UI. */
internal object ProxyWidgetContract {
    const val ActionShowWidgetError = "features.widget.action.SHOW_WIDGET_ERROR"
}

private enum class ProxyWidgetState {
    Connecting,
    Disconnecting,
    Error,
    Running,
    Stopped,
    Unknown,
}

/** Renders the launcher toggle from the app process. */
internal object ProxyWidgetUpdater {
    private const val LogTag = "ProxyWidgetUpdater"
    private const val BroadcastRefreshTimeoutMillis = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val renderMutex = Mutex()
    private val refreshVersion = AtomicLong()
    private val toggleInProgress = AtomicBoolean()

    @Volatile
    private var processing: ProxyWidgetState? = null

    fun refresh(
        context: Context,
        pendingResult: BroadcastReceiver.PendingResult? = null,
        additionalWork: Job? = null,
    ) {
        val appContext = context.applicationContext
        val version = refreshVersion.incrementAndGet()
        val refreshJob = scope.launch {
            try {
                val ids = allWidgetIds(appContext)
                if (ids.isEmpty()) return@launch
                val app = appContext as AsteriskApplication
                val state = AndroidAppStateStore.get(appContext).state.value
                val widgetState = processing ?: readWidgetState(app, state.runMode)
                // A live read can outlast a widget operation or a newer runtime event.
                renderMutex.withLock {
                    if (version != refreshVersion.get()) return@withLock
                    renderViews(appContext, ids, widgetState, state.activeProxyServerName(), state.languageMode)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to refresh the launcher widget", error)
            }
        }
        if (pendingResult != null) {
            scope.launch {
                try {
                    // A ROOT status read may wait on a toggle beyond the broadcast deadline.
                    withTimeoutOrNull(BroadcastRefreshTimeoutMillis.milliseconds) { refreshJob.join() }
                    additionalWork?.join()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    fun tryBeginToggle(): Boolean = toggleInProgress.compareAndSet(false, true)

    fun showProcessing(context: Context, shouldRun: Boolean) {
        processing = if (shouldRun) ProxyWidgetState.Connecting else ProxyWidgetState.Disconnecting
        refresh(context)
    }

    fun finishToggle(context: Context) {
        processing = null
        toggleInProgress.set(false)
        refresh(context)
    }

    private suspend fun readWidgetState(app: AsteriskApplication, runMode: Int): ProxyWidgetState {
        if (ProxyWidgetErrorStore.load(app) != null) return ProxyWidgetState.Error
        return when (readLiveProxyRunning(app, runMode, app.proxyEngine)) {
            true -> ProxyWidgetState.Running
            false -> ProxyWidgetState.Stopped
            null -> ProxyWidgetState.Unknown
        }
    }

    private fun renderViews(
        context: Context,
        ids: IntArray,
        state: ProxyWidgetState,
        nodeName: String?,
        languageMode: Int,
    ) {
        val localized = context.localizedAppContext(languageMode)
        val views = RemoteViews(localized.packageName, R.layout.widget_proxy_toggle)
        val busy = state == ProxyWidgetState.Connecting || state == ProxyWidgetState.Disconnecting
        val failed = state == ProxyWidgetState.Error
        views.setInt(
            R.id.widget_background,
            "setBackgroundResource",
            when (state) {
                ProxyWidgetState.Connecting, ProxyWidgetState.Disconnecting -> R.drawable.widget_toggle_background_processing
                ProxyWidgetState.Error -> R.drawable.widget_toggle_background_error
                ProxyWidgetState.Running -> R.drawable.widget_toggle_background_on
                ProxyWidgetState.Stopped, ProxyWidgetState.Unknown -> R.drawable.widget_toggle_background_off
            },
        )
        views.setViewVisibility(R.id.widget_icon, if (busy) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_progress, if (busy) View.VISIBLE else View.GONE)
        val label = when (state) {
            ProxyWidgetState.Connecting -> localized.getString(R.string.widget_toggle_connecting)
            ProxyWidgetState.Disconnecting -> localized.getString(R.string.widget_toggle_disconnecting)
            ProxyWidgetState.Error -> localized.getString(R.string.widget_toggle_error)
            else -> nodeName ?: localized.getString(R.string.widget_toggle_no_server)
        }
        views.setTextViewText(R.id.widget_label, label)
        val description = when (state) {
            ProxyWidgetState.Connecting, ProxyWidgetState.Disconnecting -> label
            ProxyWidgetState.Error -> localized.getString(R.string.widget_toggle_error_description)
            ProxyWidgetState.Running -> nodeName?.let { node ->
                localized.getString(R.string.widget_toggle_running_with_node, node)
            } ?: localized.getString(R.string.widget_toggle_running)
            ProxyWidgetState.Stopped -> localized.getString(R.string.widget_toggle_stopped)
            ProxyWidgetState.Unknown -> localized.getString(R.string.widget_toggle_unknown)
        }
        views.setContentDescription(R.id.widget_root, description)
        views.setOnClickPendingIntent(R.id.widget_root, togglePendingIntent(context))
        views.setViewVisibility(
            R.id.widget_error_badge,
            if (failed) View.VISIBLE else View.GONE,
        )
        views.setContentDescription(R.id.widget_error_badge, localized.getString(R.string.widget_toggle_error_details))
        views.setOnClickPendingIntent(R.id.widget_error_badge, errorDetailsPendingIntent(context))
        AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
    }

    private fun togglePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ProxyWidgetToggleActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun errorDetailsPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ProxyWidgetContract.ActionShowWidgetError)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun hasWidgets(context: Context): Boolean = allWidgetIds(context).isNotEmpty()

    private fun allWidgetIds(context: Context): IntArray {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, ProxyWidgetProvider::class.java),
        )
    }
}
