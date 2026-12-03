// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyWidgetProviderTest {
    @Test
    fun `package replacement repaints the retained widget`() {
        assertTrue(shouldRefreshWidgetAfterBroadcast(Intent.ACTION_MY_PACKAGE_REPLACED))
    }

    @Test
    fun `framework widget update is left to onUpdate`() {
        assertFalse(shouldRefreshWidgetAfterBroadcast(AppWidgetManager.ACTION_APPWIDGET_UPDATE))
    }

    @Test
    fun `unrelated broadcasts are ignored`() {
        assertFalse(shouldRefreshWidgetAfterBroadcast(null))
        assertFalse(shouldRefreshWidgetAfterBroadcast(Intent.ACTION_BOOT_COMPLETED))
    }
}
