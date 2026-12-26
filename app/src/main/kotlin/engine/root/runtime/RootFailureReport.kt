// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.root.runtime

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import android.system.Os
import android.system.OsConstants
import androidx.core.content.pm.PackageInfoCompat
import engine.proxy.DiagnosticRedaction
import engine.root.publication.RootRuntimeLayout
import features.logs.decodeLogcatLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import system.RootShellGateway
import system.ShellExecOptions
import system.getPackageInfoCompat
import utils.shellQuote
import java.io.File
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Builds the diagnostic payload attached to a failure dialog: a device/system summary and the
 * service logs written by the failed start attempt.
 *
 * Everything here is best-effort. A field that cannot be read is omitted rather than failing
 * the report, because the report is only useful if it is produced at all.
 *
 * Scope note: the service log directory is cleaned by the ROOT publication step on every start,
 * so `error.log` and `asteriskd.log` describe the attempt that just failed. `logcat.log` is
 * cumulative, so only its tail is included.
 */
internal data class RootFailureReport(
    val deviceInfo: String,
    val serviceLog: String,
) {
    companion object {
        private const val LogcatTailLines = 80
        private const val PerFileLineCap = 200
        private const val ServiceLogCharCap = 8_000

        /**
         * How far back the app log is kept, relative to the failure. The service log directory is
         * per-attempt, but `logcat.log` is cumulative and the app logs sparsely, so an unfiltered
         * tail reaches back tens of minutes and buries the lines that matter.
         */
        private const val AppLogWindowMillis = 10 * 60 * 1_000L
        private const val AppLogTimestampPattern = "yyyy-MM-dd HH:mm:ss"

        suspend fun build(
            context: Context,
            shell: RootShellGateway,
            layout: RootRuntimeLayout,
            occurredAtEpochMillis: Long,
        ): RootFailureReport {
            val info = runCatching { context.packageManager.getPackageInfoCompat(context.packageName) }.getOrNull()
            // Older builds may have logged profile details. Never copy their records into a report.
            val appLogWindow = info?.let {
                maxOf(it.lastUpdateTime, occurredAtEpochMillis - AppLogWindowMillis)..occurredAtEpochMillis
            } ?: LongRange.EMPTY
            return RootFailureReport(
                deviceInfo = buildDeviceInfo(info, shell),
                serviceLog = DiagnosticRedaction.redact(buildServiceLog(shell, layout, appLogWindow)),
            )
        }

        // --- device / system ---------------------------------------------------------

        private suspend fun buildDeviceInfo(info: PackageInfo?, shell: RootShellGateway): String {
            val lines = mutableListOf<String>()

            if (info != null) lines += "app: ${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
            lines += "model: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"
            lines += "android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            Build.DISPLAY.takeIf { it.isNotBlank() }?.let { lines += "build: $it" }
            if (Build.SUPPORTED_ABIS.isNotEmpty()) {
                lines += "abi: ${Build.SUPPORTED_ABIS.joinToString(", ")}"
            }
            kernelVersion()?.let { lines += "kernel: $it" }
            pageSizeKb()?.let { lines += "page size: $it KB" }
            selinuxMode(shell)?.let { lines += "selinux: $it" }
            rootSolution(shell)?.let { lines += "root: $it" }

            return lines.joinToString("\n")
        }

        private fun kernelVersion(): String? =
            System.getProperty("os.version")?.takeIf { it.isNotBlank() }

        private fun pageSizeKb(): Long? = runCatching {
            Os.sysconf(OsConstants._SC_PAGESIZE) / 1024L
        }.getOrNull()?.takeIf { it > 0L }

        /**
         * SELinux mode from sysfs, which stays readable without root on the platforms this app
         * targets; falls back to a root read when it is not.
         */
        private suspend fun selinuxMode(shell: RootShellGateway): String? {
            readText(shell, "/sys/fs/selinux/enforce")?.let { value ->
                return when (value.trim()) {
                    "1" -> "enforcing"
                    "0" -> "permissive"
                    else -> null
                }
            }
            return null
        }

        /** KernelSU / Magisk version, best-effort; omitted when neither is discoverable. */
        private suspend fun rootSolution(shell: RootShellGateway): String? {
            // Try each candidate directly. Chaining these with `&&` / `||` is a trap: shell
            // operator precedence is left-associative, so a mixed chain silently runs the wrong
            // branch and the version ends up unreported.
            val candidates = listOf(
                "ksud",
                "/data/adb/ksu/bin/ksud",
                "/data/adb/ksud",
                "magisk",
                "/data/adb/magisk/magisk",
            )
            for (candidate in candidates) {
                val value = diagnosticOrNull {
                    shell.exec("$candidate -V 2>/dev/null", ShellExecOptions(logFailure = false))
                        .stdout
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?.trim()
                }
                if (!value.isNullOrBlank()) return value
            }
            return null
        }

        // --- service logs ------------------------------------------------------------

        private suspend fun buildServiceLog(
            shell: RootShellGateway,
            layout: RootRuntimeLayout,
            appLogWindow: LongRange,
        ): String {
            // error.log and asteriskd.log describe the attempt that just failed and are cleared on
            // every start, so they are the most valuable part of the report. They are collected
            // first and never truncated away; the cumulative app log fills whatever budget is
            // left, and only its newest lines survive because those sit nearest the failure.
            val attemptLogs = buildList {
                readText(shell, "${layout.logDirectoryPath}/error.log", PerFileLineCap)
                    ?.let { add("[error.log]\n" + it.takeLast(3_000)) }
                readText(shell, "${layout.logDirectoryPath}/asteriskd.log", PerFileLineCap)
                    ?.let { add("[asteriskd.log]\n" + it.takeLast(3_000)) }
            }.filter { it.isNotBlank() }.joinToString("\n")

            val appLogBudget = (ServiceLogCharCap - attemptLogs.length).coerceAtLeast(0)
            val timestampFormat = SimpleDateFormat(AppLogTimestampPattern, Locale.getDefault()).apply {
                isLenient = false
            }
            val appLog = readText(
                shell,
                "${layout.logDirectoryPath}/logcat.log",
                tailLines = LogcatTailLines
            )?.lineSequence()
                ?.mapNotNull(::decodeLogcatLine)
                ?.mapNotNull { entry ->
                    val position = ParsePosition(0)
                    val timestamp = timestampFormat.parse(entry.time, position)?.time ?: return@mapNotNull null
                    if (position.index != entry.time.length || timestamp !in appLogWindow) return@mapNotNull null
                    "${entry.time} ${entry.level} ${entry.message}"
                }
                ?.joinToString("\n")
                ?.takeLast(appLogBudget)
                ?.takeIf { it.isNotBlank() }
                .orEmpty()

            return listOf(attemptLogs, appLog)
                .filter { it.isNotBlank() }
                .joinToString("\n")
        }

        // --- io ----------------------------------------------------------------------

        /**
         * The supervisor writes its files as root and the app uid cannot open them, so reads go
         * through the ROOT shell gateway. A direct read is attempted as a fallback.
         */
        internal suspend fun readText(shell: RootShellGateway, path: String, tailLines: Int? = null): String? {
            currentCoroutineContext().ensureActive()
            // `logcat.log` grows without bound, so when only the tail is wanted ask the shell for
            // it rather than piping the whole file through the shell and discarding the head.
            val command = if (tailLines != null) {
                "tail -n $tailLines ${path.shellQuote()}"
            } else {
                "cat ${path.shellQuote()}"
            }
            val viaShell = diagnosticOrNull {
                val result = shell.exec(command, ShellExecOptions(logFailure = false))
                result.stdout.takeIf { result.errno == 0 && it.isNotBlank() }
            }
            if (viaShell != null) return viaShell

            currentCoroutineContext().ensureActive()
            return diagnosticOrNull {
                File(path).takeIf { it.isFile && it.canRead() }?.useLines { lines ->
                    if (tailLines == null) lines.joinToString("\n") else {
                        val tail = ArrayDeque<String>()
                        lines.forEach { line ->
                            tail.addLast(line)
                            if (tail.size > tailLines) tail.removeFirst()
                        }
                        tail.joinToString("\n")
                    }
                }
            }?.takeIf { it.isNotBlank() }
        }
    }
}

/** Diagnostics may fail, but cancellation must still stop ROOT work. */
internal inline fun <T> diagnosticOrNull(block: () -> T): T? = try {
    block()
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}
