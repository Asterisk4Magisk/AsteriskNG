// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.vpn.hevtun

internal class HevTunRuntime {
    private var running = false

    fun start(configPath: String, tunFd: Int) {
        check(HevTunNative.TProxyStartService(configPath, tunFd)) {
            "Failed to start Hev TUN native service"
        }
        running = true
    }

    fun stop() {
        if (!running) return
        try {
            check(HevTunNative.TProxyStopService()) {
                "Failed to stop Hev TUN native service"
            }
        } finally {
            running = false
        }
    }
}
