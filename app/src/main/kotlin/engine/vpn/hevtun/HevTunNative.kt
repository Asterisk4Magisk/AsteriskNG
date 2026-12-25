// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.vpn.hevtun

import androidx.annotation.Keep

@Keep
internal object HevTunNative {
    init {
        System.loadLibrary("hev-socks5-tunnel")
    }

    @JvmStatic
    @Suppress("FunctionName")
    external fun TProxyStartService(configPath: String, fd: Int): Boolean

    @JvmStatic
    @Suppress("FunctionName")
    external fun TProxyStopService(): Boolean

    // Upstream registers both methods in JNI_OnLoad even though the app never calls them.
    @JvmStatic
    @Keep
    @Suppress("FunctionName")
    private external fun TProxyIsRunning(): Boolean

    @JvmStatic
    @Keep
    @Suppress("FunctionName")
    private external fun TProxyGetStats(): LongArray
}
