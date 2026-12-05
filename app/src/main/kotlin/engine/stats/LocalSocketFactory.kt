// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.SocketFactory

/** gRPC's OkHttp transport expects the socket returned by the factory to be connected. */
internal class LocalSocketFactory(private val socketPath: String) : SocketFactory() {
    override fun createSocket(): Socket {
        val socket = LocalSocket()
        try {
            socket.connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
        } catch (error: IOException) {
            val _ = runCatching { socket.close() }
            throw error
        }
        return ConnectedLocalSocket(socket)
    }

    override fun createSocket(host: String, port: Int): Socket = createSocket()

    override fun createSocket(host: InetAddress, port: Int): Socket = createSocket()

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        createSocket()

    override fun createSocket(host: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        createSocket()
}

private class ConnectedLocalSocket(private val socket: LocalSocket) : Socket() {
    override fun getInputStream(): InputStream = socket.inputStream

    override fun getOutputStream(): OutputStream = socket.outputStream

    override fun setSoTimeout(timeout: Int) {
        socket.soTimeout = timeout
    }

    override fun setTcpNoDelay(on: Boolean) = Unit

    override fun getLocalSocketAddress(): InetSocketAddress = LoopbackAddress

    override fun getRemoteSocketAddress(): InetSocketAddress = LoopbackAddress

    override fun shutdownOutput() = socket.shutdownOutput()

    override fun close() = socket.close()
}

private val LoopbackAddress = InetSocketAddress(InetAddress.getLoopbackAddress(), 0)
