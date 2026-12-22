// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.app

import android.os.Process
import features.proxy.app.model.AppPackageEntry
import features.proxy.app.model.selectionKey
import features.proxy.app.model.toProxyAppSelectionKeyOrNull
import system.toAndroidAppId
import system.toAndroidUserId

internal fun List<AppPackageEntry>.chinaAppScanCandidates(): List<AppPackageEntry> = filter { app ->
    app.uid != null && app.uid.toAndroidAppId() >= Process.FIRST_APPLICATION_UID
}

/**
 * Blacklist mode: append matched entries so the corresponding apps bypass the proxy.
 * Existing selection order is preserved; new matches are appended in scan order.
 */
internal fun mergeSelectedAppsForScan(
    current: List<String>,
    matched: Collection<String>,
): List<String> {
    if (matched.isEmpty()) return current
    val existing = LinkedHashSet(current)
    matched.forEach(existing::add)
    return existing.toList()
}

/** Replace only scanned entries, preserving manual selections for system UIDs and hidden apps. */
internal fun whitelistSelectionForScan(
    current: List<String>,
    scanned: List<AppPackageEntry>,
    matched: Collection<String>,
): List<String> {
    val scannedKeys = scanned.mapTo(linkedSetOf()) { it.selectionKey() }
    val currentUserId = Process.myUid().toAndroidUserId()
    val preserved = current.filterNot { key ->
        val app = key.toProxyAppSelectionKeyOrNull() ?: return@filterNot false
        "${app.userIdOr(currentUserId)}:${app.packageName}" in scannedKeys
    }
    return preserved + invertSelectionForScan(matched, scannedKeys)
}

internal fun invertSelectionForScan(
    matched: Collection<String>,
    allKeys: Collection<String>,
): List<String> {
    val matchedSet = matched.toSet()
    return allKeys.filterNot { it in matchedSet }.distinct()
}


/** Packages sharing a UID must be selected together because routing is UID-based. */
internal fun expandSelectionToSharedUids(
    selected: Collection<String>,
    keyGroups: Collection<Collection<String>>,
): List<String> {
    val selectedSet = selected.toSet()
    return keyGroups.filter { group -> group.any { it in selectedSet } }.flatten().distinct()
}
