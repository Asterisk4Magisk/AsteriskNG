// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.ui.platform.Clipboard
import app.ProxyServerState
import features.proxy.server.model.getUrlOrNull
import features.proxy.server.model.usesXdrive
import ui.clipboard.setPlainText
import ui.feedback.AndroidToastTipNotifier
import ui.text.formatTemplate

/** Share URLs of a set of servers, one per line, and how many servers could not produce one. */
internal data class ProxyServerShareUrls(
    val text: String,
    val invalidCount: Int,
    val count: Int,
    val skipped: Int,
    val hasXdrive: Boolean,
) {
    fun message(status: String, template: String, xdriveNotice: String): String {
        if (count + skipped == 0) return status
        val summary = template.formatTemplate("status" to status, "count" to count, "skipped" to skipped)
        return if (hasXdrive) "$summary\n$xdriveNotice" else summary
    }
}

internal fun proxyServerShareUrls(servers: List<ProxyServerState>): ProxyServerShareUrls {
    var invalidCount = 0
    var hasXdrive = false
    val links = servers.mapNotNull { server ->
        if (server.server.validateBasic().isNotEmpty()) {
            invalidCount++
            return@mapNotNull null
        }
        runCatching { server.server.getUrlOrNull() }.fold(
            onSuccess = { url ->
                if (url != null && server.server.usesXdrive) hasXdrive = true
                url?.takeIf(String::isNotBlank)
            },
            onFailure = {
                invalidCount++
                null
            },
        )
    }
    return ProxyServerShareUrls(links.joinToString("\n"), invalidCount, links.size, servers.size - links.size, hasXdrive)
}

/** The tip shown instead of sharing when [ProxyServerShareUrls.text] is blank. */
internal fun ProxyServerShareUrls.emptyMessage(
    unsupportedMessage: String,
    configInvalidMessage: String,
): String = if (invalidCount > 0) configInvalidMessage else unsupportedMessage

/**
 * Copies the share URLs of [servers]. The proxy server list's "copy all" tool and the
 * subscription group card's share menu both copy through here.
 */
internal suspend fun copyProxyServerShareUrls(
    servers: List<ProxyServerState>,
    clipboard: Clipboard,
    tipNotifier: AndroidToastTipNotifier,
    copiedMessage: String,
    summaryTemplate: String,
    xdriveNotice: String,
    unsupportedMessage: String,
    configInvalidMessage: String,
) {
    val urls = proxyServerShareUrls(servers)
    val status = if (urls.text.isBlank()) {
        urls.emptyMessage(unsupportedMessage, configInvalidMessage)
    } else {
        clipboard.setPlainText(urls.text)
        copiedMessage
    }
    tipNotifier.show(urls.message(status, summaryTemplate, xdriveNotice))
}
