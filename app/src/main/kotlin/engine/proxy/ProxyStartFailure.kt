// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import android.content.Context
import androidx.annotation.StringRes
import app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A user-actionable prerequisite. Resolve it again in the UI's selected language. */
internal class ProxyStartRequirementException(
    context: Context,
    @StringRes val messageId: Int,
    vararg val arguments: String,
) : IllegalStateException(context.getString(messageId, *arguments))

/** The ROOT controller and its watcher already own the diagnostic for this attempt. */
internal class ReportedProxyStartException(message: String, cause: Throwable) : IllegalStateException(message, cause)

/**
 * Startup details shown by [features.proxy.ProxyErrorDialog]. [rawMessage] is redacted.
 * [diagnostics] contains string resources for remedies verified on real hardware.
 */
internal data class ProxyErrorExplanation(
    val mode: String,
    val occurredAtEpochMillis: Long,
    val rawMessage: String,
    @StringRes val diagnostics: List<Int>,
    /** Device/system summary from the ROOT runtime; empty when unavailable. */
    val deviceInfo: String = "",
    /** Logs written by the failed start attempt; empty when unavailable. */
    val serviceLog: String = "",
    @StringRes val titleRes: Int = R.string.proxy_error_dialog_title,
) {
    val hasDeviceInfo: Boolean get() = deviceInfo.isNotBlank()
    val hasServiceLog: Boolean get() = serviceLog.isNotBlank()
}

/** Holds the latest unacknowledged startup failure for the lifetime of this process. */
internal object ProxyErrorBus {
    private val state = MutableStateFlow<ProxyErrorExplanation?>(null)

    fun observe(): StateFlow<ProxyErrorExplanation?> = state.asStateFlow()

    /** Skip exact duplicates. The ROOT watcher handles deduplication per start attempt. */
    fun publish(explanation: ProxyErrorExplanation) {
        if (state.value == explanation) return
        state.value = explanation
    }

    /** Dismissing an old dialog must leave any newer failure pending. */
    fun acknowledge(displayed: ProxyErrorExplanation) {
        state.compareAndSet(displayed, null)
    }
}

/** Filters diagnostic text before display, logging, or copying it into a bug report. */
internal object DiagnosticRedaction {
    private const val Placeholder = "<path>"

    // Limit masking to private roots so section names like inbound/ebpf[inbound_root] survive.
    private val privatePath = Regex("""(?:/data|/storage|/sdcard|/mnt)(?:/[^\s"',;)\]}>]*)+""")
    private val url = Regex("""(?i)\b[a-z][a-z0-9+.-]*://[^\s"'<>]+""")
    // Some core errors quote a complete rule between the index and the parser's reason.
    private val rule = Regex("""(?i)(\brules\[\d+\])\s+\[.*?\]\s+(?=error:)""")
    private val secret = Regex(
        """(?i)(\b(?:password|passwd|pass|token|secret|private[-_]?key|pre[-_]?shared[-_]?key|api[-_]?key|auth|uuid|authorization|age[-_]?secret[-_]?key)["']?\s*[:=]\s*)(?:"[^"]*"|'[^']*'|(?:Bearer\s+|Basic\s+)?[^\s,;}]+)""",
    )
    private val ageKey = Regex("""AGE-SECRET-KEY-[A-Z0-9]+""")

    // Parsers can append a complete profile or a stack trace after the first error line.
    fun startFailureMessage(error: Throwable): String {
        val fallback = error.javaClass.simpleName.ifBlank { error.javaClass.name }
        val messages = generateSequence(error) { it.cause }.take(6).mapNotNull { cause ->
            cause.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
        }.map { line ->
            val detail = line.substringBefore('{').trimEnd().ifEmpty { fallback }
            redact(detail).take(1024)
        }.distinct().toList()
        return messages.joinToString("\n").ifBlank { fallback }
    }

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        val summary = rule.replace(text) { it.groupValues[1] + " " }
        val sanitized = ageKey.replace(secret.replace(url.replace(summary, "<url>")) {
            it.groupValues[1] + "<redacted>"
        }, "<redacted>")
        return privatePath.replace(sanitized) { match ->
            val name = match.value.trimEnd('/').substringAfterLast('/')
            if (name.isEmpty()) Placeholder else "$Placeholder/$name"
        }
    }
}
