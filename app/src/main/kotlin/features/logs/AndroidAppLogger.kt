// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.logs

import android.util.Log
import app.BuildConfig
import engine.proxy.DiagnosticRedaction

internal object AndroidAppLogger {
    // File errors must never recurse into the shared log.
    fun platformWarn(tag: String, message: String, error: Throwable? = null) {
        Log.w(tag, diagnostic(message, error))
    }

    inline fun debug(tag: String, message: () -> String) {
        if (BuildConfig.DEBUG) write(Log.DEBUG, "debug", tag, message(), null)
    }

    fun debug(tag: String, message: String, error: Throwable? = null) {
        if (BuildConfig.DEBUG) write(Log.DEBUG, "debug", tag, message, error)
    }

    fun info(tag: String, message: String, error: Throwable? = null) {
        write(Log.INFO, "info", tag, message, error)
    }

    fun warn(tag: String, message: String, error: Throwable? = null) {
        write(Log.WARN, "warning", tag, message, error)
    }

    fun error(tag: String, message: String, error: Throwable? = null) {
        write(Log.ERROR, "error", tag, message, error)
    }

    private fun write(priority: Int, level: String, tag: String, message: String, error: Throwable?) {
        val text = diagnostic(message, error)
        Log.println(priority, tag, text)
        AndroidLogcatRepository.append(level, "$tag: $text")
    }

    // Exception messages can contain entire profiles. Keep the cause and debug
    // frames without passing the raw throwable to either output.
    private fun diagnostic(message: String, error: Throwable?): String {
        val text = DiagnosticRedaction.redact(message)
        if (error == null) return text
        return buildString {
            append(text)
            append(" | type=").append(error.javaClass.simpleName)
            error.cause?.let { append(" | cause=").append(it.javaClass.simpleName) }
            if (BuildConfig.DEBUG) {
                error.stackTrace.take(12).forEach { frame -> append("\n    at ").append(frame) }
            }
        }
    }
}
