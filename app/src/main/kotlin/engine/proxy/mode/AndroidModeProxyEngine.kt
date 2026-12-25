// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.proxy.mode

import engine.proxy.ProxyEngineStartRequest
import engine.proxy.ProxyEngineStatus

internal interface AndroidModeProxyEngine {
    val runMode: Int

    suspend fun resumeIfRunning(request: ProxyEngineStartRequest): ProxyEngineStatus? =
        status().takeIf { it.running }

    /** Ordinary starts follow a resume check. Explicit restarts always launch. */
    suspend fun start(request: ProxyEngineStartRequest, explicitRestart: Boolean): ProxyEngineStatus

    suspend fun stop(): ProxyEngineStatus

    suspend fun status(): ProxyEngineStatus
}
