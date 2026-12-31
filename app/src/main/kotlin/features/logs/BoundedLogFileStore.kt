// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.logs

import java.io.File

const val CoreLogMaxEntries = 8_000
const val LogFileTrimExtraLines = 500

internal class BoundedLogFileStore(
    private val file: () -> File?,
    private val logTag: String,
    private val maxLines: Int = CoreLogMaxEntries,
    private val onFailure: (message: String, error: Throwable) -> Unit,
) {
    private val lock = Any()

    fun clear() {
        val logFile = file() ?: return
        synchronized(lock) {
            runCatching {
                logFile.parentFile?.mkdirs()
                logFile.writeText("")
            }.onFailure { error ->
                onFailure("Failed to clear $logTag file: ${logFile.absolutePath}", error)
            }
        }
    }

    fun readLastLines(): List<String> = synchronized(lock) {
        val logFile = file() ?: return emptyList()
        if (!logFile.exists() || !logFile.isFile || maxLines <= 0) {
            return emptyList()
        }

        runCatching {
            val lines = ArrayDeque<String>(maxLines)
            logFile.forEachLine(Charsets.UTF_8) { line ->
                if (lines.size == maxLines) {
                    lines.removeFirst()
                }
                lines.addLast(line)
            }
            lines.toList()
        }.onFailure { error ->
            onFailure("Failed to read $logTag file: ${logFile.absolutePath}", error)
        }.getOrDefault(emptyList())
    }
}
