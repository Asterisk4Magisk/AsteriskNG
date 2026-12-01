// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.TypedValue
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
import features.settings.locale.localizedFromSavedLanguage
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
    private const val LabelTextSizeSp = 9f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    @Volatile
    private var processing: ProxyWidgetProcessing? = null

    fun refresh(context: Context, appWidgetIds: IntArray? = null) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                val ids = appWidgetIds ?: allWidgetIds(appContext)
                if (ids.isEmpty()) return@launch
                val busy = processing
                if (busy != null) {
                    renderBusy(appContext, ids, busy)
                    return@launch
                }
                // The live read may block while a ROOT cycle is in flight, so keep it outside the
                // render mutex. A busy mark set meanwhile wins when the read comes back.
                val snapshot = readSnapshot(appContext)
                mutex.withLock {
                    val current = processing
                    if (current != null) {
                        renderViews(appContext, ids, snapshot = null, processing = current)
                    } else {
                        renderViews(appContext, ids, snapshot = snapshot, processing = null)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to refresh the launcher widget", error)
            }
        }
    }

    /** Shows the toggle as busy before a possibly slow start or stop. */
    fun renderProcessing(context: Context, processing: ProxyWidgetProcessing) {
        val appContext = context.applicationContext
        this.processing = processing
        scope.launch {
            try {
                renderBusy(appContext, allWidgetIds(appContext), processing)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to show the launcher widget as processing", error)
            }
        }
    }

    /** Clears the busy mark and renders the live state again. */
    fun finishProcessing(context: Context) {
        processing = null
        refresh(context)
    }

    /**
     * Called from the VPN service process, which must not read the app state store. The node name
     * rides the start configuration, an existing app-to-service contract, and the service keeps it
     * for the stop render.
     */
    fun updateFromService(context: Context, running: Boolean, nodeName: String?) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                mutex.withLock {
                    if (processing != null) return@withLock
                    val ids = allWidgetIds(appContext)
                    if (ids.isEmpty()) return@withLock
                    renderViews(
                        appContext,
                        ids,
                        snapshot = Snapshot(running, nodeName, null),
                        processing = null,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AndroidAppLogger.warn(LogTag, "Failed to update the launcher widget from the service", error)
            }
        }
    }

    private suspend fun renderBusy(
        context: Context,
        ids: IntArray,
        processing: ProxyWidgetProcessing,
    ) {
        if (ids.isEmpty()) return
        mutex.withLock {
            if (this.processing != processing) return@withLock
            renderViews(context, ids, snapshot = null, processing = processing)
        }
    }

    private suspend fun readSnapshot(context: Context): Snapshot {
        val state = AndroidAppStateStore.get(context).state.value
        val app = context.applicationContext as AsteriskApplication
        val running = readLiveProxyRunning(context, state.runMode, app.proxyEngine)
        if (running == true) {
            ProxyWidgetErrorStore.clear(context)
        }
        return Snapshot(
            running = running,
            nodeName = state.activeProxyServerName(),
            error = if (running == true) null else ProxyWidgetErrorStore.load(context),
        )
    }

    private fun renderViews(
        context: Context,
        ids: IntArray,
        snapshot: Snapshot?,
        processing: ProxyWidgetProcessing?,
    ) {
        val localized = context.localizedFromSavedLanguage()
        val views = RemoteViews(localized.packageName, R.layout.widget_proxy_toggle)
        val running = snapshot?.running
        val error = snapshot?.error
        val nodeName = snapshot?.nodeName
        val content = proxyWidgetContent(
            running = running,
            nodeName = nodeName,
            hasError = error != null,
            processing = processing,
        )
        views.setInt(
            R.id.widget_background,
            "setBackgroundResource",
            when (content.background) {
                ProxyWidgetBackground.On -> R.drawable.widget_toggle_background_on
                ProxyWidgetBackground.Off -> R.drawable.widget_toggle_background_off
                ProxyWidgetBackground.Error -> R.drawable.widget_toggle_background_error
                ProxyWidgetBackground.Processing -> R.drawable.widget_toggle_background_processing
            },
        )
        views.setViewVisibility(R.id.widget_icon, if (content.showProgress) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_progress, if (content.showProgress) View.VISIBLE else View.GONE)
        val label = when (content.label) {
            ProxyWidgetLabel.Connecting -> localized.getString(R.string.widget_toggle_connecting)
            ProxyWidgetLabel.Disconnecting -> localized.getString(R.string.widget_toggle_disconnecting)
            ProxyWidgetLabel.Error -> localized.getString(R.string.widget_toggle_error)
            ProxyWidgetLabel.Node -> nodeName ?: localized.getString(R.string.widget_toggle_no_server)
            ProxyWidgetLabel.NoServer -> localized.getString(R.string.widget_toggle_no_server)
        }
        views.setTextViewText(R.id.widget_label, label)
        views.setTextViewTextSize(R.id.widget_label, TypedValue.COMPLEX_UNIT_SP, LabelTextSizeSp)
        val description = when (content.description) {
            ProxyWidgetDescription.Connecting -> localized.getString(R.string.widget_toggle_connecting)
            ProxyWidgetDescription.Disconnecting -> localized.getString(R.string.widget_toggle_disconnecting)
            ProxyWidgetDescription.Error -> localized.getString(R.string.widget_toggle_error_description)
            ProxyWidgetDescription.RunningWithNode -> nodeName?.let { node ->
                localized.getString(R.string.widget_toggle_running_with_node, node)
            } ?: localized.getString(R.string.widget_toggle_running)
            ProxyWidgetDescription.Running -> localized.getString(R.string.widget_toggle_running)
            ProxyWidgetDescription.Stopped -> localized.getString(R.string.widget_toggle_stopped)
            ProxyWidgetDescription.Unknown -> localized.getString(R.string.widget_toggle_unknown)
        }
        views.setContentDescription(R.id.widget_root, description)
        views.setOnClickPendingIntent(R.id.widget_root, togglePendingIntent(context))
        views.setViewVisibility(
            R.id.widget_error_badge,
            if (content.showErrorBadge) View.VISIBLE else View.GONE,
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
