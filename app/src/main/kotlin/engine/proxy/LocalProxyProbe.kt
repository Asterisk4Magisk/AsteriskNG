// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import engine.network.ProxyCredentials
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Probe the running listener first. Only load the configured fallback if it is needed. */
internal suspend fun availableLocalProxy(
    fallback: () -> LocalProxyOptions?,
): ProxyCredentials? = withContext(Dispatchers.IO) {
    val runtime = LocalProxyRuntime.current()?.asLoopbackProxy()
    if (runtime != null && runtime.acceptsSocksAuthentication()) return@withContext runtime

    ensureActive()
    val configured = fallback()?.asLoopbackProxy()
    configured?.takeIf { it != runtime && it.acceptsSocksAuthentication() }
}

private fun LocalProxyOptions.asLoopbackProxy() = LoopbackProxy(port, username, password)

private data class LoopbackProxy(
    override val port: Int,
    override val username: String,
    override val password: String,
) : ProxyCredentials {
    override val host = LocalProxyLoopbackAddress
}

private fun LoopbackProxy.acceptsSocksAuthentication(): Boolean {
    if (port !in 1..65535) return false
    val requiresAuthentication = username.isNotBlank()
    val userBytes = username.toByteArray(Charsets.UTF_8)
    val passwordBytes = password.toByteArray(Charsets.UTF_8)
    if (requiresAuthentication && (userBytes.size > 255 || passwordBytes.size > 255)) return false

    return try {
        Socket().use { socket ->
            socket.soTimeout = ProxyProbeTimeoutMillis
            socket.connect(
                InetSocketAddress(host, port),
                ProxyProbeTimeoutMillis,
            )
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            val method = if (requiresAuthentication) 2 else 0
            output.write(byteArrayOf(5, 1, method.toByte()))
            output.flush()
            if (input.read() != 5 || input.read() != method) return@use false
            if (!requiresAuthentication) return@use true

            output.write(byteArrayOf(1, userBytes.size.toByte()))
            output.write(userBytes)
            output.write(passwordBytes.size)
            output.write(passwordBytes)
            output.flush()
            input.read() == 1 && input.read() == 0
        }
    } catch (_: IOException) {
        false
    }
}

private const val ProxyProbeTimeoutMillis = 500
