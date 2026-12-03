// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.nio.channels.SocketChannel
import javax.net.SocketFactory

/**
 * Creates connected [UnixDomainSocket] instances for the loopback gRPC channel.
 *
 * gRPC's OkHttp transport calls [SocketFactory.createSocket] and expects the returned socket to
 * be connected already: it never calls [Socket.connect] itself.
 */
internal class UnixDomainSocketFactory(private val socketPath: String) : SocketFactory() {
    override fun createSocket(): Socket = createConnectedSocket()

    override fun createSocket(host: String, port: Int): Socket = createConnectedSocket()

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = createConnectedSocket()

    override fun createSocket(host: InetAddress, port: Int): Socket = createConnectedSocket()

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = createConnectedSocket()

    private fun createConnectedSocket(): Socket =
        UnixDomainSocket(socketPath).apply {
            connect(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        }
}

/**
 * A [java.net.Socket] over an Android Unix domain socket, so OkHttp can speak HTTP/2 to Xray's
 * stats API without a TCP listener. The endpoint given to [connect] is ignored: the socket
 * always connects to [socketPath].
 */
internal class UnixDomainSocket(private val socketPath: String) : Socket() {
    private val localSocket = LocalSocket()
    private var connected = false
    private var closed = false
    private var inputShutdown = false
    private var outputShutdown = false
    private var timeoutMillis = 0

    override fun connect(endpoint: SocketAddress?, timeout: Int) {
        require(timeout >= 0) { "timeout < 0" }
        // LocalSocket's timeout overload is not implemented and throws on Android; a local
        // socket connect is immediate, so use the blocking overload.
        val abstract = socketPath.startsWith("@")
        val name = if (abstract) socketPath.substring(1) else socketPath
        val namespace = if (abstract) {
            LocalSocketAddress.Namespace.ABSTRACT
        } else {
            LocalSocketAddress.Namespace.FILESYSTEM
        }
        localSocket.connect(LocalSocketAddress(name, namespace))
        connected = true
    }

    override fun connect(endpoint: SocketAddress?) {
        connect(endpoint, 0)
    }

    override fun getInputStream(): InputStream {
        checkOpen()
        return checkNotNull(localSocket.inputStream) { "Unix domain socket has no input stream" }
    }

    override fun getOutputStream(): OutputStream {
        checkOpen()
        return checkNotNull(localSocket.outputStream) { "Unix domain socket has no output stream" }
    }

    override fun setSoTimeout(timeout: Int) {
        require(timeout >= 0) { "timeout < 0" }
        timeoutMillis = timeout
        localSocket.soTimeout = timeout
    }

    override fun getSoTimeout(): Int = timeoutMillis

    override fun shutdownInput() {
        localSocket.shutdownInput()
        inputShutdown = true
    }

    override fun shutdownOutput() {
        localSocket.shutdownOutput()
        outputShutdown = true
    }

    override fun close() {
        if (closed) return
        closed = true
        localSocket.close()
    }

    override fun isConnected(): Boolean = connected

    override fun isClosed(): Boolean = closed

    override fun isInputShutdown(): Boolean = inputShutdown

    override fun isOutputShutdown(): Boolean = outputShutdown

    override fun getInetAddress(): InetAddress = InetAddress.getLoopbackAddress()

    override fun getLocalAddress(): InetAddress = InetAddress.getLoopbackAddress()

    override fun getPort(): Int = 0

    override fun getLocalPort(): Int = 0

    override fun getRemoteSocketAddress(): SocketAddress = InetSocketAddress(getInetAddress(), 0)

    override fun getLocalSocketAddress(): SocketAddress = InetSocketAddress(getLocalAddress(), 0)

    override fun getChannel(): SocketChannel? = null

    override fun setTcpNoDelay(on: Boolean) = Unit

    override fun getTcpNoDelay(): Boolean = true

    override fun setKeepAlive(on: Boolean) = Unit

    override fun getKeepAlive(): Boolean = false

    override fun setSoLinger(on: Boolean, linger: Int) = Unit

    override fun getSoLinger(): Int = -1

    override fun setReuseAddress(on: Boolean) = Unit

    override fun getReuseAddress(): Boolean = true

    override fun setReceiveBufferSize(size: Int) = Unit

    override fun getReceiveBufferSize(): Int = 0

    override fun setSendBufferSize(size: Int) = Unit

    override fun getSendBufferSize(): Int = 0

    override fun setTrafficClass(tc: Int) = Unit

    override fun getTrafficClass(): Int = 0

    override fun setPerformancePreferences(connectionTime: Int, latency: Int, bandwidth: Int) = Unit

    override fun toString(): String = "UnixDomainSocket($socketPath)"

    private fun checkOpen() {
        check(!closed) { "Socket is closed" }
        check(connected) { "Socket is not connected" }
    }
}
