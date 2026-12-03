// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.content.Context
import java.io.File

/**
 * ROOT mode keeps the statistics endpoint on loopback and hides it behind an owner-based
 * firewall rule. The VPN core runs under this app's UID, so it can use a filesystem socket
 * instead: a local TCP listener is discoverable through /proc/net/tcp by other apps.
 *
 * The socket lives outside Auto Backup: restoring an empty file at this path would make Xray
 * refuse to bind the next VPN start. Its 0600 permission is enough because only this app connects.
 */
internal const val XrayStatsApiSocketPermission = "0600"

private const val XrayStatsApiSocketName = "stats-api.sock"

internal fun Context.xrayStatsApiSocketFile(): File =
    File(File(noBackupFilesDir, "xray"), XrayStatsApiSocketName)

internal fun Context.xrayStatsApiSocketPath(): String = xrayStatsApiSocketFile().absolutePath

internal fun Context.prepareXrayStatsApiSocketDirectory() {
    xrayStatsApiSocketFile().parentFile?.mkdirs()
}

/**
 * A core killed with SIGKILL can leave the socket path behind, and Xray refuses to bind an
 * existing path. Remove it and any lock file before a new core starts; deleting a missing file is
 * harmless, and a running core keeps its own socket.
 */
internal fun Context.removeXrayStatsApiSocket() {
    val socket = xrayStatsApiSocketFile()
    socket.delete()
    File(socket.path + ".lock").delete()
}
