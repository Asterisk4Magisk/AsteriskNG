// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers which proxy server the launcher widget currently represents.
 *
 * The app process knows the selected server and writes it here on every refresh. The `:service`
 * process must not read the app state store, but it still has to keep the label when it reports a
 * tunnel start or stop, so it reads this small presentation value instead.
 */
internal object ProxyWidgetLabelStore {
    private const val PreferencesName = "proxy_widget_label"
    private const val KeyNodeName = "node_name"

    fun save(context: Context, nodeName: String?) {
        preferences(context).edit {
            if (nodeName.isNullOrBlank()) remove(KeyNodeName) else putString(KeyNodeName, nodeName)
        }
    }

    fun load(context: Context): String? =
        preferences(context).getString(KeyNodeName, null)?.takeIf(String::isNotBlank)

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
}
