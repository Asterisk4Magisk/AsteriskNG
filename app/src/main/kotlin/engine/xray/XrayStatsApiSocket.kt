// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import android.content.Context
import java.io.File

internal fun Context.xrayStatsApiSocketFile(): File = File(noBackupFilesDir, "xray/stats-api.sock")

internal fun Context.prepareXrayStatsApiSocket() {
    val socket = xrayStatsApiSocketFile()
    val _ = socket.parentFile?.mkdirs()
    // Xray can reuse the lock file, but a socket left by a killed process prevents bind().
    val _ = socket.delete()
}
