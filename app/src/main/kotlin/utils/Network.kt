// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package utils

import io.ktor.http.decodeURLQueryComponent
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun String.decodeUrlComponentPreservingPlus(): String {
    return runCatching {
        decodeURLQueryComponent(plusIsSpace = false)
    }.getOrElse { this }
}

private val HttpHeaderName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")

internal fun String.isHttpHeaderName(): Boolean = HttpHeaderName.matches(this)

internal fun String.isHttpHeaderValue(): Boolean = none { it == '\r' || it == '\n' || it == '\u0000' }

private val HttpStatus = Regex("""(?i)\bHTTP\s+(\d{3})\b""")

internal fun Throwable.isTransientDownloadFailure(): Boolean =
    isTransientConnectionFailure() ||
        HttpStatus.find(message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()?.let(::isRetryableHttpStatus) == true

internal fun Throwable.isTransientConnectionFailure(): Boolean =
    this is SocketException || this is SocketTimeoutException || this is UnknownHostException

internal fun isRetryableHttpStatus(code: Int): Boolean =
    code == 408 || code == 429 || code in 500..599

/** Disconnect blocking HTTP I/O when its owning coroutine is cancelled. */
internal suspend fun <T> runCancellableHttpRequest(
    block: (track: (HttpURLConnection) -> Unit) -> T,
): T = withContext(Dispatchers.IO) {
    coroutineScope {
        val connection = AtomicReference<HttpURLConnection?>()
        val owner = coroutineContext
        val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                connection.getAndSet(null)?.disconnect()
            }
        }
        try {
            owner.ensureActive()
            block { active ->
                connection.set(active)
                if (!owner.isActive) {
                    connection.getAndSet(null)?.disconnect()
                    owner.ensureActive()
                }
            }
        } finally {
            cancellation.cancel()
        }
    }
}
