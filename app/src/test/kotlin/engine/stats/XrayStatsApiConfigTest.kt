// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import engine.xray.XrayStatsApiConfig
import engine.xray.withXrayStatsApiConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class XrayStatsApiConfigTest {
    @Test
    fun `filesystem socket carries private permission`() {
        val config = XrayStatsApiConfig(socketPath = "/data/user/0/app/no_backup/xray/stats.sock")

        val listen = emptyConfig().withXrayStatsApiConfig(config).apiListen()

        assertEquals("/data/user/0/app/no_backup/xray/stats.sock,0600", listen)
    }

    @Test
    fun `tcp listener uses loopback address and port`() {
        val listen = emptyConfig().withXrayStatsApiConfig(XrayStatsApiConfig(port = 28512)).apiListen()

        assertEquals("127.0.0.1:28512", listen)
    }

    @Test
    fun `abstract socket is passed through unchanged`() {
        val listen = emptyConfig().withXrayStatsApiConfig(XrayStatsApiConfig(socketPath = "@stats")).apiListen()

        assertEquals("@stats", listen)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `exactly one transport is required`() {
        XrayStatsApiConfig()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `socket and port are mutually exclusive`() {
        XrayStatsApiConfig(socketPath = "/tmp/stats.sock", port = 28512)
    }

    @Test
    fun `resolve keeps a valid preferred port`() {
        assertEquals(28512, resolveXrayStatsApiPort(preferredPort = 28512, excludedPorts = emptySet()))
    }

    @Test
    fun `resolve replaces a conflicting or invalid port`() {
        val conflicting = resolveXrayStatsApiPort(preferredPort = 28512, excludedPorts = setOf(28512))
        val invalid = resolveXrayStatsApiPort(preferredPort = 70_000, excludedPorts = emptySet())

        assertNotEquals(28512, conflicting)
        assertNotEquals(70_000, invalid)
    }

    private fun emptyConfig(): JsonObject = JsonObject(emptyMap())

    private fun JsonObject.apiListen(): String =
        getValue("api").jsonObject.getValue("listen").jsonPrimitive.content
}
