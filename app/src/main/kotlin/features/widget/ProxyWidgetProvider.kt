// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Launcher toggle: one tap starts or stops the proxy without opening the app. */
class ProxyWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        ProxyWidgetUpdater.refresh(context, goAsync())
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // A package update replaces the APK under an existing launcher widget; refresh the
        // retained RemoteViews instead of leaving the launcher's placeholder until a resize.
        if (shouldRefreshWidgetAfterBroadcast(intent.action)) {
            ProxyWidgetUpdater.refresh(context, goAsync())
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        ProxyWidgetUpdater.refresh(context, goAsync())
    }
}

/** A package update must repaint retained launcher views; other broadcasts have their own paths. */
internal fun shouldRefreshWidgetAfterBroadcast(action: String?): Boolean =
    action == Intent.ACTION_MY_PACKAGE_REPLACED
