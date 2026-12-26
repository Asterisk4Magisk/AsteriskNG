// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.hevtun

import engine.network.NetworkDefaults
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyOptions
import engine.xray.XrayCoreLogPaths
import engine.xray.logDirectoryPath
import utils.writeAtomically
import java.io.File

internal const val HevSocks5TunnelConfigFileName = "tun2socks.yml"
internal const val HevSocks5TunnelLogFileName = "tun2socks.log"

private const val DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis = 300_000
private const val DefaultHevSocks5TunnelUdpReadWriteTimeoutMillis = 60_000
private const val DefaultHevSocks5TunnelLogLevel = "warn"

internal data class HevSocks5TunnelConfig(
    val configPath: String,
    val logPath: String,
    val socksAddress: String,
    val socksPort: Int,
    val socksUsername: String = "",
    val socksPassword: String = "",
)

internal fun HevSocks5TunnelConfig.writeConfigFile(mtu: Int, ipv4Address: String, ipv6Address: String?) {
    val yaml = buildString {
        appendLine("tunnel:")
        appendLine("  mtu: $mtu")
        appendLine("  ipv4: ${ipv4Address.toYamlSingleQuotedString()}")
        ipv6Address?.let { address ->
            appendLine("  ipv6: ${address.toYamlSingleQuotedString()}")
        }
        appendLine("socks5:")
        appendLine("  port: $socksPort")
        appendLine("  address: ${socksAddress.toYamlSingleQuotedString()}")
        appendLine("  udp: 'udp'")
        if (socksUsername.isNotBlank()) {
            appendLine("  username: ${socksUsername.toYamlSingleQuotedString()}")
            appendLine("  password: ${socksPassword.toYamlSingleQuotedString()}")
        }
        appendLine("  tcp-fastopen: true")
        appendLine("misc:")
        appendLine("  tcp-read-write-timeout: $DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis")
        appendLine("  udp-read-write-timeout: $DefaultHevSocks5TunnelUdpReadWriteTimeoutMillis")
        appendLine("  log-file: ${logPath.toYamlSingleQuotedString()}")
        appendLine("  log-level: $DefaultHevSocks5TunnelLogLevel")
    }
    writeAtomically(File(configPath)) { output -> output.write(yaml.toByteArray(Charsets.UTF_8)) }
}

internal fun hevSocks5TunnelSocksTargetAddress(localProxyOptions: LocalProxyOptions): String {
    return if (localProxyOptions.listenAddress == NetworkDefaults.IPV4_ANY_ADDRESS) {
        LocalProxyLoopbackAddress
    } else {
        localProxyOptions.listenAddress
    }
}

internal fun XrayCoreLogPaths.hevSocks5TunnelLogFile(fileName: String): File {
    return File(logDirectoryPath(), fileName)
}

private fun String.toYamlSingleQuotedString(): String {
    return "'${replace("'", "''")}'"
}
