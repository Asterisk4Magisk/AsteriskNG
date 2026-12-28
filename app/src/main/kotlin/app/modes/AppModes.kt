// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app.modes

import android.os.Build

const val RunModeVpnService = 0
const val RunModeTproxy = 1
const val RunModeTun2Socks = 2
const val RunModeBpf2Socks = 3

fun Int.isRootRunMode(): Boolean {
    return supportsRootEbpfMatcher() || this == RunModeBpf2Socks
}

internal fun Int.usesRootSocksBridge(): Boolean = this == RunModeTun2Socks || this == RunModeBpf2Socks

fun Int.supportsRootEbpfMatcher(): Boolean {
    return this == RunModeTproxy || this == RunModeTun2Socks
}

fun Int.isRootSleepSupportAvailable(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRootRunMode()

// AEN1 mode bits are independent of the application's run-mode identifiers.
internal fun Int.enhancementModeBit(): Int = when (this) {
    RunModeTproxy -> 1
    RunModeTun2Socks -> 2
    RunModeBpf2Socks -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 4 else 0
    else -> 0
}

fun Int.supportsAppListEnhancement(): Boolean = enhancementModeBit() != 0


const val ProxyAppListModeBlacklist = 0
const val ProxyAppListModeWhitelist = 1
const val ProxyAppListModeGlobal = 2

const val ProxyServerListLayoutAuto = 0
const val ProxyServerListLayoutSingle = 1
const val ProxyServerListLayoutDouble = 2
const val ProxyServerListLayoutMultiple = 3

const val ProxyServerListSortDefault = 0
const val ProxyServerListSortName = 1
const val ProxyServerListSortLatency = 2
