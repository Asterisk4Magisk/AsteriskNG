// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyWidgetContentTest {
    @Test
    fun `connecting wins over error and a running snapshot`() {
        val content = proxyWidgetContent(
            running = true,
            nodeName = "hy2-udp8443",
            hasError = true,
            processing = ProxyWidgetProcessing.Connecting,
        )

        assertEquals(ProxyWidgetBackground.Processing, content.background)
        assertEquals(ProxyWidgetLabel.Connecting, content.label)
        assertEquals(ProxyWidgetDescription.Connecting, content.description)
        assertTrue(content.showProgress)
        assertFalse(content.showErrorBadge)
    }

    @Test
    fun `disconnecting wins over a stale error`() {
        val content = proxyWidgetContent(
            running = false,
            nodeName = "hy2-udp8443",
            hasError = true,
            processing = ProxyWidgetProcessing.Disconnecting,
        )

        assertEquals(ProxyWidgetBackground.Processing, content.background)
        assertEquals(ProxyWidgetLabel.Disconnecting, content.label)
        assertEquals(ProxyWidgetDescription.Disconnecting, content.description)
        assertTrue(content.showProgress)
        assertFalse(content.showErrorBadge)
    }

    @Test
    fun `error state keeps the badge and hides progress`() {
        val content = proxyWidgetContent(
            running = false,
            nodeName = "hy2-udp8443",
            hasError = true,
            processing = null,
        )

        assertEquals(ProxyWidgetBackground.Error, content.background)
        assertEquals(ProxyWidgetLabel.Error, content.label)
        assertEquals(ProxyWidgetDescription.Error, content.description)
        assertFalse(content.showProgress)
        assertTrue(content.showErrorBadge)
    }

    @Test
    fun `running state uses the selected node in label and description`() {
        val content = proxyWidgetContent(
            running = true,
            nodeName = "hy2-udp8443",
            hasError = false,
            processing = null,
        )

        assertEquals(ProxyWidgetBackground.On, content.background)
        assertEquals(ProxyWidgetLabel.Node, content.label)
        assertEquals(ProxyWidgetDescription.RunningWithNode, content.description)
        assertFalse(content.showProgress)
        assertFalse(content.showErrorBadge)
    }

    @Test
    fun `running without a selected node still describes a running proxy`() {
        val content = proxyWidgetContent(
            running = true,
            nodeName = null,
            hasError = false,
            processing = null,
        )

        assertEquals(ProxyWidgetBackground.On, content.background)
        assertEquals(ProxyWidgetLabel.NoServer, content.label)
        assertEquals(ProxyWidgetDescription.Running, content.description)
    }

    @Test
    fun `stopped state keeps the node name`() {
        val content = proxyWidgetContent(
            running = false,
            nodeName = "hy2-udp8443",
            hasError = false,
            processing = null,
        )

        assertEquals(ProxyWidgetBackground.Off, content.background)
        assertEquals(ProxyWidgetLabel.Node, content.label)
        assertEquals(ProxyWidgetDescription.Stopped, content.description)
    }

    @Test
    fun `unknown state is off with no server`() {
        val content = proxyWidgetContent(
            running = null,
            nodeName = null,
            hasError = false,
            processing = null,
        )

        assertEquals(ProxyWidgetBackground.Off, content.background)
        assertEquals(ProxyWidgetLabel.NoServer, content.label)
        assertEquals(ProxyWidgetDescription.Unknown, content.description)
    }
}
