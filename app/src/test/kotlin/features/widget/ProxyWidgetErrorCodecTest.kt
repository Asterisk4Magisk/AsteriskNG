// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

import engine.root.runtime.ProxyErrorExplanation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyWidgetErrorCodecTest {
    @Test
    fun `round trips every field`() {
        val explanation = explanation()

        val decoded = ProxyWidgetErrorCodec.decode(ProxyWidgetErrorCodec.encode(explanation))

        assertEquals(explanation, decoded)
    }

    @Test
    fun `keeps only the tail of a long service log`() {
        val log = "x".repeat(ProxyWidgetErrorCodec.MaxServiceLogLength) + "tail"

        val decoded = ProxyWidgetErrorCodec.decode(
            ProxyWidgetErrorCodec.encode(explanation().copy(serviceLog = log)),
        )

        assertEquals(ProxyWidgetErrorCodec.MaxServiceLogLength, decoded?.serviceLog?.length)
        assertTrue(decoded?.serviceLog.orEmpty().endsWith("tail"))
    }

    @Test
    fun `ignores unknown fields from a newer writer`() {
        val raw = """
            {
              "mode": "bpf2socks",
              "occurredAtEpochMillis": 42,
              "rawMessage": "start failed",
              "diagnostics": [10, 20],
              "deviceInfo": "Android 17",
              "serviceLog": "log",
              "futureField": true
            }
        """.trimIndent()

        val decoded = ProxyWidgetErrorCodec.decode(raw)

        assertEquals("bpf2socks", decoded?.mode)
        assertEquals(listOf(10, 20), decoded?.diagnostics)
    }

    @Test
    fun `missing optional fields fall back to empty values`() {
        val raw = """
            {
              "mode": "vpn",
              "occurredAtEpochMillis": 7,
              "rawMessage": "no permission"
            }
        """.trimIndent()

        val decoded = ProxyWidgetErrorCodec.decode(raw)

        assertEquals("vpn", decoded?.mode)
        assertEquals(emptyList<Int>(), decoded?.diagnostics)
        assertEquals("", decoded?.deviceInfo)
        assertEquals("", decoded?.serviceLog)
    }

    @Test
    fun `malformed payload decodes to null`() {
        assertNull(ProxyWidgetErrorCodec.decode("not json"))
        assertNull(ProxyWidgetErrorCodec.decode("""{"mode": "vpn"}"""))
    }

    private fun explanation(): ProxyErrorExplanation {
        return ProxyErrorExplanation(
            mode = "tun2socks",
            occurredAtEpochMillis = 1_234_567L,
            rawMessage = "matcher verification failed",
            diagnostics = listOf(1, 2, 3),
            deviceInfo = "OnePlus 11, Android 17",
            serviceLog = "root_start\nstart_matcher\nservice failed",
        )
    }
}
