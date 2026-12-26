// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import engine.network.NetworkDefaults
import engine.network.ProxyCredentials
import engine.network.toSocksProxy
import engine.network.withProxyAuthenticator
import features.resources.ResourceFileUpdateOptions
import features.resources.resolveResourceProxy
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import features.resources.runtime.writeResourceAtomically as writeAtomically

internal class AndroidResourceFileDownloader {
    suspend fun download(
        url: String,
        target: File,
        options: ResourceFileUpdateOptions,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ) {
        var viaProxy = options.useRunningProxy
        var attempt = 0
        while (true) {
            AndroidResourceFileDownloadCancellation.throwIfCancelled()
            val proxy = if (viaProxy) options.resolveResourceProxy() else null
            if (viaProxy && proxy == null) {
                viaProxy = false
                attempt = 0
            }
            try {
                if (proxy != null) {
                    AndroidResourceFileLogger.debug("Downloading resource via local proxy")
                }
                proxy.withProxyAuthenticator {
                    downloadWithRedirects(url, target, proxy, onProgress)
                }
                return
            } catch (error: Throwable) {
                AndroidResourceFileDownloadCancellation.throwIfCancelled()
                if (error !is IOException) throw error
                if (++attempt < MaxRetries) {
                    delay((RetryBackoffMs * (1L shl (attempt - 1))).milliseconds)
                } else {
                    if (!viaProxy) throw error
                    AndroidResourceFileLogger.debug("Retrying resource download directly")
                    viaProxy = false
                    attempt = 0
                }
            }
        }
    }

    private fun downloadWithRedirects(
        url: String,
        target: File,
        proxy: ProxyCredentials?,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) {
        var currentUrl = url
        repeat(MaxRedirects) {
            val connection = URI.create(currentUrl).toUrlConnection(proxy)
            try {
                AndroidResourceFileDownloadCancellation.track(connection)
                AndroidResourceFileDownloadCancellation.throwIfCancelled()
                val code = connection.responseCode
                AndroidResourceFileDownloadCancellation.throwIfCancelled()
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: error("Redirect location missing")
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    return@repeat
                }
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val totalBytes = connection.contentLengthLong
                connection.inputStream.use { input ->
                    writeAtomically(target) { output ->
                        input.copyToWithProgress(output, totalBytes, onProgress)
                    }
                }
                return
            } finally {
                AndroidResourceFileDownloadCancellation.untrack(connection)
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }
}

private fun URI.toUrlConnection(proxy: ProxyCredentials?): HttpURLConnection {
    val url = toURL()
    val connection = if (proxy == null) {
        url.openConnection()
    } else {
        url.openConnection(proxy.toSocksProxy())
    }
    return (connection as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 60_000
        instanceFollowRedirects = false
        requestMethod = "GET"
        setRequestProperty("User-Agent", NetworkDefaults.PROJECT_HTTP_USER_AGENT)
    }
}


private const val MaxRedirects = 5
private const val MaxRetries = 3
private const val RetryBackoffMs = 1000L

internal fun overallProgress(
    fileIndex: Int,
    fileCount: Int,
    downloadedBytes: Long,
    totalBytes: Long,
): Int? {
    if (totalBytes <= 0L || fileCount <= 0) return null
    val completedFiles = fileIndex.coerceAtLeast(0).toDouble()
    val currentFileProgress = (downloadedBytes.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0)
    return (((completedFiles + currentFileProgress) / fileCount.toDouble()) * 100).toInt().coerceIn(0, 100)
}

private fun java.io.InputStream.copyToWithProgress(
    output: java.io.OutputStream,
    totalBytes: Long,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var downloadedBytes = 0L
    onProgress(downloadedBytes, totalBytes)
    while (true) {
        AndroidResourceFileDownloadCancellation.throwIfCancelled()
        val bytesRead = read(buffer)
        if (bytesRead < 0) break
        AndroidResourceFileDownloadCancellation.throwIfCancelled()
        output.write(buffer, 0, bytesRead)
        downloadedBytes += bytesRead
        onProgress(downloadedBytes, totalBytes)
    }
}
