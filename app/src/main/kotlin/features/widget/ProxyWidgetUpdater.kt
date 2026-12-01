// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.util.TypedValue
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.AsteriskApplication
import app.MainActivity
import app.R
import app.activeProxyServerName
import data.AndroidAppStateStore
import engine.root.runtime.ProxyErrorExplanation
import features.logs.AndroidAppLogger
import features.proxy.toggle.readLiveProxyRunning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

internal enum class ProxyWidgetProcessing {
    Connecting,
    Disconnecting,
}

/**
 * Renders the launcher toggle. The app process refreshes it whenever the relevant state changes
 * and the `:service` process reports a tunnel start or stop directly, so the widget is correct
 * even when no activity is open.
 *
 * A widget tap is applied by [ProxyWidgetToggleActivity], which marks the widget as connecting or
 * disconnecting before the (possibly slow) start or stop. While that mark is set, state-driven
 * refreshes keep rendering the busy state instead of momentarily falling back to `stopped`.
 */
internal object ProxyWidgetUpdater {
    private const val LogTag = "ProxyWidgetUpdater"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    @Volatile
    private var processing: ProxyWidgetProcessing? = null

    fun refresh(context: Context, appWidgetIds: IntArray? = null, onFinished: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                mutex.withLock {
                    val ids = appWidgetIds ?: allWidgetIds(appContext)
                    if (ids.isEmpty()) return@withLock
                    val busy = processing
                    if (busy != null) {
                        renderViews(appContext, ids, snapshot = null, processing = busy)
                    } else {
                        renderViews(appContext, ids, snapshot = readSnapshot(appContext), processing = null)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to refresh the launcher widget", error)
            } finally {
                onFinished?.invoke()
            }
        }
    }

    /** Shows the toggle as busy before a possibly slow start or stop. */
    fun renderProcessing(context: Context, processing: ProxyWidgetProcessing) {
        val appContext = context.applicationContext
        this.processing = processing
        runCatching {
            val ids = allWidgetIds(appContext)
            if (ids.isNotEmpty()) {
                renderViews(appContext, ids, snapshot = null, processing = processing)
            }
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to show the launcher widget as processing", error)
        }
    }

    /** Clears the busy mark and renders the live state again. */
    fun finishProcessing(context: Context) {
        processing = null
        refresh(context)
    }

    /**
     * Called from the VPN service process, which must not read the app state store. The label is
     * taken from [ProxyWidgetLabelStore], which the app process keeps up to date.
     */
    fun updateFromService(context: Context, running: Boolean) {
        val appContext = context.applicationContext
        runCatching {
            val ids = allWidgetIds(appContext)
            if (ids.isNotEmpty()) {
                renderViews(
                    appContext,
                    ids,
                    snapshot = Snapshot(running, ProxyWidgetLabelStore.load(appContext), null),
                    processing = null,
                )
            }
        }.onFailure { error ->
            AndroidAppLogger.warn(LogTag, "Failed to update the launcher widget from the service", error)
        }
    }

    private suspend fun readSnapshot(context: Context): Snapshot {
        val state = AndroidAppStateStore.get(context).state.value
        val app = context.applicationContext as AsteriskApplication
        val running = readLiveProxyRunning(context, state.runMode, app.proxyEngine)
        if (running == true) {
            ProxyWidgetErrorStore.clear(context)
        }
        val nodeName = state.activeProxyServerName()
        ProxyWidgetLabelStore.save(context, nodeName)
        return Snapshot(
            running = running,
            nodeName = nodeName,
            error = if (running == true) null else ProxyWidgetErrorStore.load(context),
        )
    }

    private fun renderViews(
        context: Context,
        ids: IntArray,
        snapshot: Snapshot?,
        processing: ProxyWidgetProcessing?,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_proxy_toggle)
        val running = snapshot?.running
        val error = snapshot?.error
        views.setInt(
            R.id.widget_background,
            "setBackgroundResource",
            when {
                processing != null -> R.drawable.widget_toggle_background_processing
                error != null -> R.drawable.widget_toggle_background_error
                running == true -> R.drawable.widget_toggle_background_on
                else -> R.drawable.widget_toggle_background_off
            },
        )
        val busy = processing != null
        views.setViewVisibility(R.id.widget_icon, if (busy) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_progress, if (busy) View.VISIBLE else View.GONE)
        val nodeName = snapshot?.nodeName
        val label = when {
            processing == ProxyWidgetProcessing.Connecting -> context.getString(R.string.widget_toggle_connecting)
            processing == ProxyWidgetProcessing.Disconnecting -> context.getString(R.string.widget_toggle_disconnecting)
            error != null -> context.getString(R.string.widget_toggle_error)
            nodeName != null -> nodeName
            else -> context.getString(R.string.widget_toggle_no_server)
        }
        views.setTextViewText(R.id.widget_label, label)
        views.setTextViewTextSize(
            R.id.widget_label,
            TypedValue.COMPLEX_UNIT_SP,
            if (processing != null || (nodeName?.length ?: 0) > 9) 9f else 11f,
        )
        val description = when {
            processing == ProxyWidgetProcessing.Connecting -> context.getString(R.string.widget_toggle_connecting)
            processing == ProxyWidgetProcessing.Disconnecting -> context.getString(R.string.widget_toggle_disconnecting)
            error != null -> context.getString(R.string.widget_toggle_error_description)
            running == true -> snapshot?.nodeName?.let { node ->
                context.getString(R.string.widget_toggle_running_with_node, node)
            } ?: context.getString(R.string.widget_toggle_running)
            running == false -> context.getString(R.string.widget_toggle_stopped)
            else -> context.getString(R.string.widget_toggle_unknown)
        }
        views.setContentDescription(R.id.widget_root, description)
        views.setOnClickPendingIntent(R.id.widget_root, togglePendingIntent(context))
        views.setViewVisibility(
            R.id.widget_error_badge,
            if (error != null && processing == null) View.VISIBLE else View.GONE,
        )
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

    private fun allWidgetIds(context: Context): IntArray {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
            ComponentName(context, ProxyWidgetProvider::class.java),
        )
    }

    private data class Snapshot(
        val running: Boolean?,
        val nodeName: String?,
        val error: ProxyErrorExplanation?,
    )
}
