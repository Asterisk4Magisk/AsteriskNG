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
 * A core killed with SIGKILL leaves the socket and its lock file behind, and Xray refuses to bind
 * an existing path. Both are removed before a new core is started; a running core keeps them.
 */
internal fun Context.removeXrayStatsApiSocket() {
    val socket = xrayStatsApiSocketFile()
    socket.delete()
    File(socket.path + ".lock").delete()
}
