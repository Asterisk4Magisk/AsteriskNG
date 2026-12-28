// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import android.content.Context
import app.AppState
import app.modes.RunModeVpnService
import app.modes.usesRootSocksBridge
import engine.network.toPortOrNull
import features.resources.runtime.xrayResourceFilesDir
import java.io.File
import java.util.UUID
import utils.writeAtomically

internal const val FlowMetadataInboundTag = "asterisk-bridge"
internal const val DefaultRootSocks5Port = 65534
private const val VpnFlowMetadataPort = 65530
internal const val FlowMetadataUsername = "__asterisk_flow_v1"

internal fun AppState.flowMetadataPort(runMode: Int = this.runMode): Int? = when {
    runMode.usesRootSocksBridge() -> socks5ProxyPort.toPortOrNull() ?: DefaultRootSocks5Port
    runMode == RunModeVpnService && enableVpnHevTun -> VpnFlowMetadataPort
    else -> null
}

/** Compiled in the app process; the service only receives the resulting config. */
@Synchronized
internal fun Context.flowMetadataOptions(port: Int): LocalProxyOptions {
    val file = File(applicationContext.xrayResourceFilesDir(), "flow-metadata.token")
    val token = if (file.isFile) {
        file.readText().trim()
    } else {
        UUID.randomUUID().toString().replace("-", "").also { value ->
            writeAtomically(file) { it.write(value.toByteArray(Charsets.US_ASCII)) }
        }
    }
    require(token.matches(Regex("[0-9a-f]{32}"))) { "Invalid bridge credential" }
    return LocalProxyOptions(
        listenAddress = LocalProxyLoopbackAddress,
        port = port,
        username = FlowMetadataUsername,
        password = token,
    )
}
