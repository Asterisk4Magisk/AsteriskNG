// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.root.daemon.config

import features.settings.servicecontrol.ServiceControlKeyguard
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AsteriskdStatsApiConfigTest {
    @Test
    fun `encoder emits the stats guard`() {
        val config = baseConfig(AsteriskdStatsApi(port = 28512, uid = 10214))

        val stats = Json.parseToJsonElement(AsteriskdConfigEncoder.encode(config))
            .jsonObject.getValue("statsApi").jsonObject

        assertEquals(28512, stats.getValue("port").jsonPrimitive.content.toInt())
        assertEquals(10214, stats.getValue("uid").jsonPrimitive.content.toInt())
    }

    @Test
    fun `encoder emits null when the guard is disabled`() {
        val encoded = AsteriskdConfigEncoder.encode(baseConfig(statsApi = null))

        assertTrue(encoded.contains("\"statsApi\": null"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validator rejects a port outside the tcp range`() {
        AsteriskdConfigValidator.validate(baseConfig(AsteriskdStatsApi(port = 0, uid = 10214)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validator rejects a uid outside the bypass list`() {
        AsteriskdConfigValidator.validate(baseConfig(AsteriskdStatsApi(port = 28512, uid = 10317)))
    }
}

private fun baseConfig(statsApi: AsteriskdStatsApi?): AsteriskdConfig {
    val rule = AsteriskdWifiRule(enabled = false, ssids = emptyList(), bssids = emptyList())
    return AsteriskdConfig(
        owner = AsteriskdOwner.AsteriskNg,
        coreType = AsteriskdCoreType.Xray,
        coreExecutablePath = "/data/local/tmp/xray",
        coreConfigPath = "/data/local/tmp/config.json",
        statePath = "/data/local/tmp/asteriskd.state",
        logPath = "/data/local/tmp/asteriskd.log",
        mode = AsteriskdMode.Tproxy,
        core = AsteriskdCoreConfig(
            workingDirectory = "/data/local/tmp",
            readinessTimeoutMilliseconds = 5000,
            ageSecretKey = null,
        ),
        network = AsteriskdNetworkConfig(
            enableIpv6 = false,
            disableSystemIpv6 = false,
            enableLocalDns = false,
            enableFakeDns = false,
            fakeDnsIpv4Pool = null,
            ignoredInterfaces = emptyList(),
            virtualInterfaces = emptyList(),
            hotspotInterfaces = emptyList(),
            proxyPrivateCidrs = emptyList(),
            bypassPrivateCidrs = emptyList(),
            appPolicy = AsteriskdAppPolicy(
                mode = AsteriskdAppPolicyMode.Global,
                uids = emptyList(),
                bypassUids = listOf(10214),
                directCidrPathV4 = null,
                directCidrPathV6 = null,
            ),
        ),
        modeOptions = AsteriskdModeOptions(transparentPort = 65535, tunnelName = null),
        matcher = null,
        helper = null,
        serviceControl = AsteriskdServiceControlConfig(
            enabled = false,
            schedule = AsteriskdScheduleControl(enabled = false, startCron = "", stopCron = ""),
            wifi = AsteriskdWifiControl(
                enabled = false,
                connectStart = rule,
                connectStop = rule,
                disconnectStart = rule,
                disconnectStop = rule,
            ),
            keyguard = ServiceControlKeyguard(),
        ),
        statsApi = statsApi,
        runtimeEventReceiver = null,
    )
}
